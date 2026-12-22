package com.example.admin;

import com.example.admin.framework.async.MdcTaskDecorator;
import com.example.fixture.AuditFixture;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(AuditFixture.class)
class OperationLogTest extends IntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;

    @Test
    void missingIdentityCannotBeTreatedAsAnAuditStorageFailure() throws Exception {
        mvc.perform(post("/probe/audit").param("fail", "false")
                        .contentType(MediaType.TEXT_PLAIN).content("unauthenticated"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void recordsOnlyWhitelistedMetadataForBothOutcomes() throws Exception {
        String username = "audit-" + UUID.randomUUID();
        String password = "fixture-secret";
        jdbc.update("""
                INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                VALUES (?, '审计测试', ?, UTC_TIMESTAMP(), UTC_TIMESTAMP())
                """, username, new BCryptPasswordEncoder().encode(password));
        long userId = jdbc.queryForObject("SELECT id FROM sys_user WHERE username=?", Long.class, username);
        try {
            var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(Map.of("username", username, "password", password))))
                    .andExpect(status().isOk()).andReturn().getResponse();
            String token = json.readTree(login.getContentAsByteArray()).at("/data/token").asString();
            for (boolean fail : new boolean[]{false, true}) {
                String traceId = UUID.randomUUID().toString();
                mvc.perform(post("/api/v1/probe/audit").param("fail", Boolean.toString(fail))
                                .header("Authorization", "Bearer " + token).header("X-Trace-Id", traceId)
                                .contentType(MediaType.TEXT_PLAIN).content("private-body-" + password))
                        .andExpect(fail ? status().isConflict() : status().isOk());
                await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
                    var rows = jdbc.queryForList("SELECT * FROM sys_operation_log WHERE trace_id=?", traceId);
                    assertThat(rows).singleElement().satisfies(row -> {
                        assertThat(row).containsOnlyKeys("id", "operator_id", "operation_name", "trace_id",
                                "succeeded", "occurred_at", "duration_ms");
                        assertThat(row).containsEntry("operator_id", userId).containsEntry("operation_name", "测试写入")
                                .containsEntry("succeeded", !fail).containsEntry("trace_id", traceId);
                        assertThat(row.get("occurred_at")).isNotNull();
                        assertThat((Long) row.get("duration_ms")).isNotNegative();
                        assertThat(row.toString()).doesNotContain(password, token, "private-body", "private-response");
                    });
                });
            }
            mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        } finally {
            jdbc.update("DELETE FROM sys_user WHERE id=?", userId);
            jdbc.update("DELETE FROM sys_operation_log WHERE operator_id=?", userId);
        }
    }

    @Test
    void propagatesSnapshotAndRestoresReusedWorkerEvenOnFailure() throws Exception {
        var decorator = new MdcTaskDecorator();
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(() -> MDC.put("worker", "original")).get(5, TimeUnit.SECONDS);
            Runnable first;
            try (var ignored = MDC.putCloseable("traceId", "request-1")) {
                first = decorator.decorate(() -> {
                    assertThat(MDC.getCopyOfContextMap()).containsExactlyEntriesOf(Map.of("traceId", "request-1"));
                    MDC.put("leak", "dirty");
                    throw new IllegalStateException();
                });
            }
            assertThat(worker.submit(first)).failsWithin(5, TimeUnit.SECONDS).withThrowableOfType(
                    java.util.concurrent.ExecutionException.class).withCauseInstanceOf(IllegalStateException.class);
            assertThat(worker.submit(MDC::getCopyOfContextMap).get(5, TimeUnit.SECONDS))
                    .containsExactlyEntriesOf(Map.of("worker", "original"));
            worker.submit(decorator.decorate(() -> assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty()))
                    .get(5, TimeUnit.SECONDS);
        }
    }
}
