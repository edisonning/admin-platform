package com.example.admin;

import com.example.admin.framework.web.filter.TraceIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("dev")
@AutoConfigureMockMvc
class UserManagementTest extends IntegrationTest {
    private static final String USERS = "/api/v1/system/users";
    private static final String AUTH = "/api/v1/auth";
    private static final String PASSWORD = "dev-fixture-only";
    private final String prefix = "mgmt-" + UUID.randomUUID();
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired StringRedisTemplate redis;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean(name = "auditExecutor") ThreadPoolTaskExecutor audit;
    private final ConcurrentLinkedQueue<String> auditSubmissions = new ConcurrentLinkedQueue<>();
    private String admin;
    private String adminId;

    @BeforeEach
    void setup() throws Exception {
        // The audit aspect calls execute synchronously before returning the HTTP response.
        doAnswer(call -> {
            auditSubmissions.add(TraceIdFilter.current());
            return call.callRealMethod();
        }).when(audit).execute(org.mockito.ArgumentMatchers.any(Runnable.class));
        jdbc.update("""
                INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                SELECT ?, nickname, password_hash, UTC_TIMESTAMP(), UTC_TIMESTAMP() FROM sys_user WHERE username='admin'
                """, prefix);
        adminId = jdbc.queryForObject("SELECT id FROM sys_user WHERE username=?", String.class, prefix);
        jdbc.update("INSERT INTO sys_user_role VALUES (?,1)", adminId);
        admin = login(prefix);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (admin != null) mvc.perform(post(AUTH + "/logout").header("Authorization", admin));
        jdbc.update("DELETE FROM sys_user WHERE username LIKE ?", prefix + "%");
        jdbc.update("DELETE FROM sys_role WHERE code=?", prefix);
    }

    @Test
    void createsHashedCredentialsAndQueriesPublicFieldsOnly() throws Exception {
        String id = create("reader", List.of("1"));
        String hash = jdbc.queryForObject("SELECT password_hash FROM sys_user WHERE id=?", String.class, id);
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, hash)).isTrue();
        request(get(USERS + "/" + id), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.username").value(prefix + "reader"))
                .andExpect(jsonPath("$.data.nickname").value("测试"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.roleIds", contains("1")))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(content().string(not(containsString(hash))));
        request(get(USERS + "/role-options"), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value("1"))
                .andExpect(jsonPath("$.data[0].code").value("admin"))
                .andExpect(jsonPath("$.data[0].name").value("管理员"));
        request(post(AUTH + "/logout"), login(prefix + "reader")).andExpect(status().isOk());
    }

    @Test
    void pagesByLiteralUsernameAndEnabledInDescendingIdOrder() throws Exception {
        String first = create("page_1", List.of());
        create("page_2", List.of());
        String disabled = create("page_3", List.of());
        create("pageX", List.of());
        setEnabled(admin, disabled, false).andExpect(status().isOk());
        request(get(USERS).param("username", prefix + "page_").param("enabled", "true")
                .param("pageNum", "2").param("pageSize", "1"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value("2"))
                .andExpect(jsonPath("$.data.pageNum").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(1))
                .andExpect(jsonPath("$.data.records", hasSize(1)))
                .andExpect(jsonPath("$.data.records[0].id").value(first))
                .andExpect(jsonPath("$.data.records[0].passwordHash").doesNotExist());
        request(get(USERS).param("username", prefix).param("enabled", "false"), admin)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value("1"))
                .andExpect(jsonPath("$.data.records[0].id").value(disabled))
                .andExpect(jsonPath("$.data.pageNum").value(1)).andExpect(jsonPath("$.data.pageSize").value(20));
    }

    @Test
    void validatesPaginationCredentialsAndWriteBodies() throws Exception {
        request(get(USERS).param("pageNum", "0"), admin).andExpect(status().isBadRequest());
        request(get(USERS).param("pageSize", "201"), admin).andExpect(status().isBadRequest());
        request(get(USERS + "/invalid"), admin).andExpect(status().isBadRequest());
        request(get(USERS + "/0"), admin).andExpect(status().isBadRequest());
        request(get(USERS + "/9223372036854775807"), admin).andExpect(status().isNotFound());
        send(put(USERS + "/" + adminId), admin, Map.of("nickname", "  ")).andExpect(status().isBadRequest());
        send(patch(USERS + "/" + adminId + "/status"), admin, Map.of()).andExpect(status().isBadRequest());
        for (String password : List.of("12345678901", "密".repeat(25), " ".repeat(12))) {
            send(post(USERS), admin, Map.of("username", prefix + "bad", "password", password, "nickname", "测试"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
        }
        send(post(USERS), admin, Map.of("username", prefix + "ok", "password", "密".repeat(4), "nickname", "测试"))
                .andExpect(status().isOk());
        add(admin, "invalid-role", List.of("0")).andExpect(status().isBadRequest());
        add(admin, "duplicate-role", List.of("1", "1")).andExpect(status().isBadRequest());
        add(admin, "unknown-role", List.of("9223372036854775807")).andExpect(status().isBadRequest());
        add(admin, "unknown-role", List.of()).andExpect(status().isOk());
    }

    @Test
    void replacesRolesAtomicallyAndRechecksPermissionsWithSameToken() throws Exception {
        String id = create("roles", List.of());
        String token = login(prefix + "roles");
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized());
        request(get(USERS), token).andExpect(status().isForbidden());
        request(get(USERS + "/" + id), token).andExpect(status().isForbidden());
        add(token, "unauthorized", List.of()).andExpect(status().isForbidden());
        send(put(USERS + "/" + id), token, Map.of("nickname", "更名")).andExpect(status().isForbidden());
        setEnabled(token, id, true).andExpect(status().isForbidden());
        request(delete(USERS + "/" + adminId), token).andExpect(status().isForbidden());
        edit(admin, id, "授权", List.of("1")).andExpect(status().isOk());
        request(get(USERS), token).andExpect(status().isOk());
        send(put(USERS + "/" + id), admin, Map.of("nickname", "保留角色")).andExpect(status().isOk());
        edit(admin, id, "回滚", List.of("1", "9223372036854775807")).andExpect(status().isBadRequest());
        request(get(USERS + "/" + id), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roleIds", contains("1")))
                .andExpect(jsonPath("$.data.nickname").value("保留角色"));
        edit(admin, id, "清空", List.of()).andExpect(status().isOk());
        request(get(USERS), token).andExpect(status().isForbidden());
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    private record Writer(String id, String role) {}

    private Writer delegatedWriter() throws Exception {
        jdbc.update("INSERT INTO sys_role(code,name) VALUES (?, '委托管理')", prefix);
        String role = jdbc.queryForObject("SELECT id FROM sys_role WHERE code=?", String.class, prefix);
        jdbc.update("INSERT INTO sys_role_permission SELECT ?,id FROM sys_permission", role);
        return new Writer(create("writer", List.of(role)), role);
    }

    @Test
    void delegatedWriterCannotGrantClearOrManageAdmins() throws Exception {
        var delegate = delegatedWriter();
        String writer = delegate.id();
        String role = delegate.role();
        String token = login(prefix + "writer");
        request(get(USERS + "/role-options"), token).andExpect(status().isForbidden());
        add(token, "privileged", List.of("1")).andExpect(status().isForbidden());
        add(token, "ordinary", List.of()).andExpect(status().isOk());
        send(put(USERS + "/" + writer), token, Map.of("nickname", "更名")).andExpect(status().isOk());
        edit(token, writer, "提权", List.of("1")).andExpect(status().isForbidden());
        edit(token, writer, "清空", List.of()).andExpect(status().isForbidden());
        send(put(USERS + "/" + adminId), token, Map.of("nickname", "改管理员")).andExpect(status().isForbidden());
        setEnabled(token, adminId, false).andExpect(status().isForbidden());
        request(delete(USERS + "/" + adminId), token).andExpect(status().isForbidden());
        request(get(USERS + "/" + writer), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("更名"))
                .andExpect(jsonPath("$.data.roleIds", contains(role)));
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "9223372036854775808", "abc"})
    void invalidPathsCannotReadOrWriteAnotherAccount(String invalid) throws Exception {
        String target = create("guard", List.of("1"));
        String token = login(prefix + "guard");
        String path = USERS + "/" + invalid;
        request(get(path), admin).andExpect(status().isBadRequest());
        invalidInput(edit(admin, invalid, "拒绝", List.of()));
        assertAccount(target, "guard", "测试", List.of("1"), token, true);
        invalidInput(setEnabled(admin, invalid, false));
        assertAccount(target, "guard", "测试", List.of("1"), token, true);
        invalidInput(request(delete(path), admin));
        assertAccount(target, "guard", "测试", List.of("1"), token, true);
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    @Test
    void rejectsInvalidRolesWithoutCreatingOrChangingAccounts() throws Exception {
        String id = create("target", List.of("1"));
        String token = login(prefix + "target");
        for (String roles : List.of("[\"0\"]", "[\"-1\"]", "[\"9223372036854775808\"]", "[9223372036854775808]",
                "[null]", "[\"\"]", "[\"1\",null]", "[\"1\",\"\"]", "[\"1\",\"bad\"]")) {
            invalidInput(writeRoles(admin, null, "rejected", roles));
            assertAbsent("rejected");
            invalidInput(writeRoles(admin, id, "拒绝", roles));
            assertAccount(id, "target", "测试", List.of("1"), token, true);
        }
        for (String roles : List.of("[\"1\",\"1\"]", "[\"1\",\"01\"]", "[1,\"1\"]", "[1.0,1]", "[1e0,\"01\"]",
                "[\"9223372036854775807\"]",
                "[\"1\",\"9223372036854775807\"]")) {
            rejected(writeRoles(admin, null, "rejected", roles), 400);
            assertAbsent("rejected");
            rejected(writeRoles(admin, id, "拒绝", roles), 400);
            assertAccount(id, "target", "测试", List.of("1"), token, true);
        }
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    @Test
    void rejectsLossyRoleNumbersBeforeEitherWrite() throws Exception {
        String role = delegatedWriter().role();
        String writer = login(prefix + "writer");
        String id = create("target", List.of());
        String token = login(prefix + "target");
        for (String roles : List.of("[1.9]", "[" + role + ",1.9]", "[\"1.9\"]", "[19e-1]",
                "[1.0000000000000000000001]", "[1.9999999999999999999999]", "[1e-9999]", "[1e9999]",
                "[9223372036854775807.1]", "[9223372036854775808.0]")) {
            invalidInput(writeRoles(admin, null, "lossy", roles));
            assertAbsent("lossy");
            invalidInput(writeRoles(admin, id, "拒绝", roles));
            assertAccount(id, "target", "测试", List.of(), token, false);
        }
        invalidInput(writeRoles(writer, null, "lossy", "[1.9]"));
        assertAbsent("lossy");
        invalidInput(writeRoles(writer, id, "拒绝", "[1.9]"));
        assertAccount(id, "target", "测试", List.of(), token, false);
        rejected(writeRoles(writer, null, "lossy", "[1.0]"), 403);
        assertAbsent("lossy");
        rejected(writeRoles(writer, id, "拒绝", "[1.0]"), 403);
        assertAccount(id, "target", "测试", List.of(), token, false);
        request(post(AUTH + "/logout"), writer).andExpect(status().isOk());
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    @Test
    void preservesExactIntegralDecimalAndExponentRoles() throws Exception {
        String role = delegatedWriter().role();
        String id = createdId(writeRoles(admin, null, "exact", "[1.0," + role + "e0]"));
        String token = login(prefix + "exact");
        assertAccount(id, "exact", "exact", List.of("1", role), token, true);
        writeRoles(admin, id, "替换", "[10e-1]").andExpect(status().isOk());
        assertAccount(id, "exact", "替换", List.of("1"), token, true);
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
    }

    @Test
    void distinguishesOmissionClearingReplacementAndCurrentNullCompatibility() throws Exception {
        String role = delegatedWriter().role();
        String writer = login(prefix + "writer");
        String pair = "[\"1\",\"" + role + "\"]";
        for (String actor : List.of(admin, writer)) {
            for (String roles : new String[]{null, "[]", "null"}) {
                String suffix = "plain" + UUID.randomUUID().toString().substring(0, 8);
                String plain = createdId(writeRoles(actor, null, suffix, roles));
                String session = login(prefix + suffix);
                assertAccount(plain, suffix, suffix, List.of(), session, false);
                request(post(AUTH + "/logout"), session).andExpect(status().isOk());
            }
        }
        rejected(writeRoles(writer, null, "denied", pair), 403);
        assertAbsent("denied");
        String id = createdId(writeRoles(admin, null, "target", pair));
        String token = login(prefix + "target");
        assertAccount(id, "target", "target", List.of("1", role), token, true);
        for (String roles : new String[]{null, "null"}) {
            writeRoles(admin, id, "保留", roles).andExpect(status().isOk());
            assertAccount(id, "target", "保留", List.of("1", role), token, true);
        }
        writeRoles(admin, id, "清空", "[]").andExpect(status().isOk());
        assertAccount(id, "target", "清空", List.of(), token, false);
        writeRoles(admin, id, "委托", "[\"" + role + "\"]").andExpect(status().isOk());
        for (String roles : new String[]{null, "null"}) {
            writeRoles(writer, id, "保留", roles).andExpect(status().isOk());
            assertAccount(id, "target", "保留", List.of(role), token, true);
        }
        for (String roles : List.of("[]", pair, "[\"" + role + "\"]")) {
            rejected(writeRoles(writer, id, "越权", roles), 403);
            assertAccount(id, "target", "保留", List.of(role), token, true);
        }
        for (String roles : List.of("[]", "[\"" + role + "\"]")) {
            rejected(writeRoles(admin, adminId, "降权", roles), 403);
            assertAccount(adminId, "", "管理员", List.of("1"), admin, true);
        }
        for (String roles : List.of(pair, "[1," + role + "]", "[\"01\",\"" + role + "\"]")) {
            writeRoles(admin, id, "替换", roles).andExpect(status().isOk());
            assertAccount(id, "target", "替换", List.of("1", role), token, true);
        }
        request(post(AUTH + "/logout"), token).andExpect(status().isOk());
        request(post(AUTH + "/logout"), writer).andExpect(status().isOk());
    }

    private ResultActions writeRoles(String actor, String id, String name, String rawRoles) throws Exception {
        var body = json.createObjectNode().put("nickname", name);
        if (id == null) body.put("username", prefix + name).put("password", PASSWORD);
        // Keep integer tokens verbatim: do not pass boundary values through a floating point parser.
        String text = json.writeValueAsString(body);
        if (rawRoles != null) text = text.substring(0, text.length() - 1) + ",\"roleIds\":" + rawRoles + "}";
        var builder = id == null ? post(USERS) : put(USERS + "/" + id);
        return request(builder.contentType(MediaType.APPLICATION_JSON).content(text), actor);
    }

    private String createdId(ResultActions result) throws Exception {
        var response = result.andExpect(status().isOk()).andExpect(jsonPath("$.data").isString()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).at("/data").asString();
    }

    private void assertAbsent(String suffix) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username=?", Integer.class, prefix + suffix)).isZero();
    }

    private void assertAccount(String id, String suffix, String nickname, List<String> roles, String token,
                               boolean hasPermissions) throws Exception {
        request(get(USERS + "/" + id), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id)).andExpect(jsonPath("$.data.username").value(prefix + suffix))
                .andExpect(jsonPath("$.data.nickname").value(nickname)).andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.roleIds", equalTo(roles)));
        var permissions = hasPermissions
                ? jdbc.queryForList("SELECT code FROM sys_permission ORDER BY code", String.class) : List.of();
        request(get(AUTH + "/me"), token).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.permissions", equalTo(permissions)));
    }

    private String rejectionTrace(ResultActions result, int expected) throws Exception {
        var response = result.andExpect(status().is(expected)).andExpect(jsonPath("$.traceId").isNotEmpty())
                .andReturn().getResponse();
        String trace = json.readTree(response.getContentAsByteArray()).get("traceId").asString();
        assertThat(response.getHeader("X-Trace-Id")).isEqualTo(trace);
        return trace;
    }

    private void invalidInput(ResultActions result) throws Exception {
        String trace = rejectionTrace(result, 400);
        assertThat(auditSubmissions).doesNotContain(trace);
    }

    private void rejected(ResultActions result, int expected) throws Exception {
        String trace = rejectionTrace(result, expected);
        // A business rejection must produce its own failure row, including duplicate/unknown role 400s.
        assertThat(auditSubmissions).containsOnlyOnce(trace);
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(jdbc.queryForList("SELECT succeeded FROM sys_operation_log WHERE trace_id=?", Boolean.class, trace))
                        .containsExactly(false));
    }

    @Test
    void preventsSelfLockout() throws Exception {
        request(delete(USERS + "/" + adminId), admin).andExpect(status().isForbidden());
        setEnabled(admin, adminId, false).andExpect(status().isForbidden());
        edit(admin, adminId, "降权", List.of()).andExpect(status().isForbidden());
        request(get(USERS + "/" + adminId), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.nickname").value("管理员"))
                .andExpect(jsonPath("$.data.roleIds", contains("1")));
    }

    @Test
    void reenableCannotRestoreASessionLeftBehindByAnInterruptedRevocation() throws Exception {
        String id = create("interrupted", List.of());
        String old = login(prefix + "interrupted");
        jdbc.update("UPDATE sys_user SET enabled=false WHERE id=?", id);
        setEnabled(admin, id, true).andExpect(status().isOk());
        request(get(AUTH + "/me"), old).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"login", "disable", "delete"})
    void failedCommitDoesNotReplaceOrRevokeTheExistingSession(String action) throws Exception {
        String id = create("commit", List.of());
        String old = login(prefix + "commit");
        assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void beforeCommit(boolean readOnly) {
                    throw new IllegalStateException("fixture: abort commit");
                }
            });
            try {
                var result = switch (action) {
                    case "login" -> credentials(prefix + "commit");
                    case "disable" -> setEnabled(admin, id, false);
                    case "delete" -> request(delete(USERS + "/" + id), admin);
                    default -> throw new AssertionError(action);
                };
                result.andExpect(status().isOk());
            } catch (Exception failure) {
                throw new AssertionError(failure);
            }
        })).isInstanceOf(IllegalStateException.class).hasMessage("fixture: abort commit");
        assertSessionLockReleased(id);
        request(get(USERS + "/" + id), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        request(get(AUTH + "/me"), old).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
    }

    private void assertSessionLockReleased(String id) {
        assertThat(jdbc.queryForObject("SELECT IS_FREE_LOCK(CONCAT('admin-platform:session:', ?))", Integer.class, id))
                .as("account lock released after transaction completion").isOne();
    }

    @Test
    void concurrentLoginAndDisableCannotLeaveAnActiveSessionAfterReenable() throws Exception {
        String id = create("concurrent", List.of());
        String original = login(prefix + "concurrent");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var login = pool.submit(() -> credentials(prefix + "concurrent").andReturn().getResponse());
            var disable = pool.submit(() -> setEnabled(admin, id, false).andReturn().getResponse().getStatus());
            assertThat(disable.get(10, TimeUnit.SECONDS)).isEqualTo(200);
            var response = login.get(10, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isIn(200, 401);
            assertSessionLockReleased(id);
            setEnabled(admin, id, true).andExpect(status().isOk());
            request(get(AUTH + "/me"), original).andExpect(status().isUnauthorized());
            if (response.getStatus() == 200) {
                String token = json.readTree(response.getContentAsByteArray()).at("/data/token").asString();
                request(get(AUTH + "/me"), "Bearer " + token).andExpect(status().isUnauthorized());
            }
            String fresh = login(prefix + "concurrent");
            setEnabled(admin, id, true).andExpect(status().isOk());
            request(get(AUTH + "/me"), fresh).andExpect(status().isOk());
            assertSessionLockReleased(id);
        }
    }

    @Test
    void revokesSessionsAndReservesDeletedUsername() throws Exception {
        String id = create("lifecycle", List.of("1"));
        String first = login(prefix + "lifecycle");
        setEnabled(admin, id, false).andExpect(status().isOk());
        assertThat(redis.hasKey("Authorization:login:token:" + first.substring(7))).isFalse();
        credentials(prefix + "lifecycle").andExpect(status().isUnauthorized());
        setEnabled(admin, id, true).andExpect(status().isOk());
        request(get(AUTH + "/me"), first).andExpect(status().isUnauthorized());
        String second = login(prefix + "lifecycle");
        request(delete(USERS + "/" + id), admin).andExpect(status().isOk());
        assertThat(redis.hasKey("Authorization:login:token:" + second.substring(7))).isFalse();
        assertThat(jdbc.queryForObject("SELECT deleted FROM sys_user WHERE id=?", Boolean.class, id)).isTrue();
        request(get(AUTH + "/me"), second).andExpect(status().isUnauthorized());
        credentials(prefix + "lifecycle").andExpect(status().isUnauthorized());
        request(get(USERS).param("username", prefix + "lifecycle"), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value("0")).andExpect(jsonPath("$.data.records").isEmpty());
        request(get(USERS + "/" + id), admin).andExpect(status().isNotFound());
        edit(admin, id, "修改", List.of()).andExpect(status().isNotFound());
        setEnabled(admin, id, true).andExpect(status().isNotFound());
        request(delete(USERS + "/" + id), admin).andExpect(status().isNotFound());
        add(admin, "lifecycle", List.of()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40901));
    }

    @Test
    void simultaneousDemotionsCannotRemoveBothAdministrators() throws Exception {
        String otherId = create("other", List.of("1"));
        String other = login(prefix + "other");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> edit(admin, otherId, "降权", List.of()).andReturn().getResponse().getStatus());
            var b = pool.submit(() -> edit(other, adminId, "降权", List.of()).andReturn().getResponse().getStatus());
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 403);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_role WHERE user_id IN (?,?) AND role_id=1",
                Integer.class, adminId, otherId)).isEqualTo(1);
        request(post(AUTH + "/logout"), other).andExpect(status().isOk());
    }

    @Test
    void duplicateWriteCannotChangeDataAndKeysAreIsolatedByActorAndOperation() throws Exception {
        String id = create("key", List.of());
        String otherId = create("other", List.of("1"));
        String other = login(prefix + "other");
        String key = UUID.randomUUID().toString();
        String path = USERS + "/" + id;
        send(put(path).header("Idempotency-Key", key), admin, Map.of("nickname", "第一次"))
                .andExpect(status().isOk());
        send(put(path).header("Idempotency-Key", key), admin, Map.of("nickname", "重复"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40902));
        request(get(path), admin).andExpect(jsonPath("$.data.nickname").value("第一次"));
        send(put(path).header("Idempotency-Key", key), other, Map.of("nickname", "另一人"))
                .andExpect(status().isOk());
        send(patch(path + "/status").header("Idempotency-Key", key), admin, Map.of("enabled", false))
                .andExpect(status().isOk());
        edit(admin, otherId, "降权", List.of()).andExpect(status().isOk());
        send(put(path).header("Idempotency-Key", key), other, Map.of("nickname", "越权"))
                .andExpect(status().isForbidden());
        request(post(AUTH + "/logout"), other).andExpect(status().isOk());
    }

    @Test
    void concurrentDuplicateCreatesYieldOneConflict() throws Exception {
        create("other", List.of("1"));
        String other = login(prefix + "other");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> add(admin, "race", List.of()).andReturn().getResponse().getStatus());
            var b = pool.submit(() -> add(other, "race", List.of()).andReturn().getResponse().getStatus());
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        request(post(AUTH + "/logout"), other).andExpect(status().isOk());
    }

    @Test
    void rejectsEachMissingNullOrBlankFieldBeforeWritingOrAuthenticating() throws Exception {
        String id = create("-edit", List.of("1"));
        String token = login(prefix + "-edit");
        var existing = jdbc.queryForList("SELECT id FROM sys_user ORDER BY id", Long.class);
        for (String field : List.of("username", "password", "nickname")) {
            var body = new HashMap<String, Object>(Map.of("username", prefix + "-create", "password", PASSWORD, "nickname", "新昵称"));
            body.remove(field);
            checkInvalidField(field, body, existing, id, token);
            for (String value : new String[]{null, "", " ", "\t", "\n", "\u3000", " ".repeat(12)}) {
                body.put(field, value);
                checkInvalidField(field, body, existing, id, token);
            }
        }
        request(get(USERS).param("username", ""), admin).andExpect(status().isOk());
    }

    private void checkInvalidField(String field, Map<String, Object> create, List<Long> existing,
                                   String id, String token) throws Exception {
        invalidInput(send(post(USERS), admin, create));
        assertThat(jdbc.queryForList("SELECT id FROM sys_user ORDER BY id", Long.class)).isEqualTo(existing);
        var body = new HashMap<String, Object>();
        if (create.containsKey(field)) body.put(field, create.get(field));
        if (field.equals("nickname")) {
            body.put("roleIds", List.of());
            invalidInput(send(put(USERS + "/" + id), admin, body));
            assertAccount(id, "-edit", "测试", List.of("1"), token, true);
        } else {
            if (field.equals("password")) body.put("username", prefix);
            else body.put("password", PASSWORD);
            failedLogin(body, 400, admin, adminId);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "汉😀"})
    void countsDecodedPasswordBytesWithoutTruncation(String stem) throws Exception {
        String previous = null;
        String id = null;
        String name = null;
        for (int size : List.of(11, 12, 13, 71, 72, 73)) {
            String value = stem + "a".repeat(size - stem.getBytes(StandardCharsets.UTF_8).length);
            assertThat(value.getBytes(StandardCharsets.UTF_8).length).isEqualTo(size);
            String suffix = "-" + size;
            var result = send(post(USERS), admin, Map.of("username", prefix + suffix, "nickname", "测试", "password", value));
            if (size == 11 || size == 73) {
                if (size == 11 || !stem.isEmpty()) rejected(result, 400);
                else invalidInput(result);
                assertAbsent(suffix);
            } else {
                id = createdId(result);
                name = prefix + suffix;
                previous = successfulLogin(name, value, id);
            }
            // The 73-byte probe extends the exact accepted 72-byte credential.
            if (size == 73) failedLogin(Map.of("username", name, "password", value), 400, previous, id);
            else failedLogin(Map.of("username", prefix, "password", value), 401, admin, adminId);
        }
    }

    @Test
    void preservesEdgeSpacesAndCharacterizesNonBreakingSpaces() throws Exception {
        for (String value : List.of(" " + UUID.randomUUID() + " ", "\u00a0".repeat(6))) {
            String name = value.startsWith(" ") ? " " + prefix + " " : "\u00a0";
            String id = createdId(send(post(USERS), admin, Map.of("username", name, "nickname", "\u00a0", "password", value)));
            try {
                String token = successfulLogin(name, value, id);
                if (!value.strip().equals(value)) failedLogin(Map.of("username", name, "password", value.strip()), 401, token, id);
                request(get(USERS + "/" + id), admin).andExpect(jsonPath("$.data.username").value(name))
                        .andExpect(jsonPath("$.data.nickname").value("\u00a0"));
                for (String nickname : List.of(" 昵称 ", "\u00a0")) {
                    edit(admin, id, nickname, List.of()).andExpect(status().isOk());
                    request(get(USERS + "/" + id), admin).andExpect(jsonPath("$.data.nickname").value(nickname));
                }
            } finally {
                jdbc.update("DELETE FROM sys_user WHERE id=?", id);
            }
        }
    }

    private ResultActions loginBody(Map<String, ?> body) throws Exception {
        return mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
    }

    private String successfulLogin(String name, String value, String id) throws Exception {
        var response = loginBody(Map.of("username", name, "password", value)).andExpect(status().isOk()).andReturn().getResponse();
        String token = "Bearer " + json.readTree(response.getContentAsByteArray()).at("/data/token").asString();
        request(get(AUTH + "/me"), token).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
        return token;
    }

    private void failedLogin(Map<String, ?> body, int expected, String token, String id) throws Exception {
        var result = loginBody(body);
        rejectionTrace(result, expected);
        result.andExpect(jsonPath("$.data").doesNotExist()).andExpect(header().doesNotExist("Set-Cookie"));
        if (expected == 401) result.andExpect(jsonPath("$.code").value(40102));
        request(get(AUTH + "/me"), token).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
    }

    private ResultActions setEnabled(String token, String id, boolean enabled) throws Exception {
        return send(patch(USERS + "/" + id + "/status"), token, Map.of("enabled", enabled));
    }

    private ResultActions edit(String token, String id, String nickname, List<String> roles) throws Exception {
        return send(put(USERS + "/" + id), token, Map.of("nickname", nickname, "roleIds", roles));
    }

    private String login(String username) throws Exception {
        var response = credentials(username).andExpect(status().isOk()).andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).at("/data/token").asString();
    }

    private ResultActions credentials(String username) throws Exception {
        return mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("username", username, "password", PASSWORD))));
    }

    private String create(String suffix, List<String> roles) throws Exception {
        return createdId(add(admin, suffix, roles));
    }

    private ResultActions add(String token, String suffix, List<String> roles) throws Exception {
        return send(post(USERS), token, Map.of("username", prefix + suffix, "nickname", "测试",
                "password", PASSWORD, "roleIds", roles));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String token, Object body) throws Exception {
        return request(request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)), token);
    }

    private ResultActions request(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mvc.perform(request.header("Authorization", token));
    }
}
