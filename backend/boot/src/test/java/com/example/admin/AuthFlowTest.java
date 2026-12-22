package com.example.admin;

import com.example.admin.modules.system.service.AccountAccessService;
import com.example.fixture.ProtectedFixture;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "admin.write.max-per-minute=3")
@Import(ProtectedFixture.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthFlowTest extends IntegrationTest {
    private static final String AUTH = "/api/v1/auth";
    private static final String PASSWORD = "fixture-only-2026";
    private static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper json;
    @Autowired StringRedisTemplate redis;
    @Autowired AccountAccessService accounts;
    private long userId;

    @BeforeEach
    void account() {
        jdbc.update("""
                INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                VALUES ('tester','测试用户',?,UTC_TIMESTAMP(),UTC_TIMESTAMP())
                """, HASH);
        userId = jdbc.queryForObject("SELECT id FROM sys_user WHERE username='tester'", Long.class);
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES (?,1)", userId);
    }

    @AfterEach
    void removeAccount() {
        jdbc.update("DELETE FROM sys_user WHERE id=?", userId);
        jdbc.update("DELETE FROM sys_role WHERE code=?", "second-role-" + userId);
    }

    private byte[] credentials(String username, String password) {
        return json.writeValueAsBytes(Map.of("username", username, "password", password));
    }

    private String login() throws Exception {
        var response = mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("tester", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresIn").value("28800"))
                .andExpect(content().string(not(containsString(HASH))))
                .andReturn().getResponse();
        return "Bearer " + json.readTree(response.getContentAsByteArray()).at("/data/token").asString();
    }

    @Test
    void loginChecksUtf8BytesWithoutApplyingTheCreationMinimum() throws Exception {
        for (String invalid : new String[]{"密".repeat(25), "   "}) {
            mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("tester", invalid))).andExpect(status().isBadRequest());
        }
        for (String wrong : new String[]{"x", "密".repeat(24)}) {
            mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                    .content(credentials("tester", wrong))).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void badCredentialsDoNotReplaceTheSession() throws Exception {
        String first = login();
        for (String name : new String[]{"tester", "unknown"}) {
            mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                            .content(credentials(name, "incorrect")))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(40102))
                    .andExpect(jsonPath("$.message").value("账号或密码错误"));
        }
        mvc.perform(get(AUTH + "/me").header("Authorization", first)).andExpect(status().isOk());
    }

    @Test
    void concurrentSignInsLeaveOnlyOneUsableToken() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(this::login);
            var second = pool.submit(this::login);
            String a = first.get(10, TimeUnit.SECONDS);
            String b = second.get(10, TimeUnit.SECONDS);
            int aStatus = mvc.perform(get(AUTH + "/me").header("Authorization", a)).andReturn().getResponse().getStatus();
            int bStatus = mvc.perform(get(AUTH + "/me").header("Authorization", b)).andReturn().getResponse().getStatus();
            assertThat(new int[]{aStatus, bStatus}).containsExactlyInAnyOrder(200, 401);
        }
    }

    @Test
    void replacementLogoutAndRedisExpiryRevokeAccess() throws Exception {
        String first = login();
        String second = login();
        assertThat(second).isNotEqualTo(first);
        rejected(first);
        mvc.perform(get(AUTH + "/me").header("Authorization", second))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(String.valueOf(userId)))
                .andExpect(jsonPath("$.data.username").value("tester"))
                .andExpect(jsonPath("$.data.roles", contains("admin")))
                .andExpect(jsonPath("$.data.permissions", hasItem("system:user:list")))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mvc.perform(post(AUTH + "/logout").header("Authorization", second))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(true));
        rejected(second);
        String third = login();
        String key = "Authorization:login:token:" + third.substring(7);
        assertThat(redis.getExpire(key)).isBetween(28700L, 28800L);
        redis.delete(key);
        rejected(third);
    }

    @Test
    void disableRevokesImmediatelyEvenWithoutAnotherRequest() throws Exception {
        String token = login();
        accounts.disable(userId);
        assertThat(jdbc.queryForObject("SELECT enabled FROM sys_user WHERE id=?", Boolean.class, userId)).isFalse();
        jdbc.update("UPDATE sys_user SET enabled=true WHERE id=?", userId);
        rejected(token);
    }

    @Test
    void accountDisableInvalidatesEvenAfterReenable() throws Exception {
        String token = login();
        jdbc.update("UPDATE sys_user SET enabled=false WHERE id=?", userId);
        rejected(token);
        mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("tester", PASSWORD)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40102));
        jdbc.update("UPDATE sys_user SET enabled=true WHERE id=?", userId);
        rejected(token);
    }

    @Test
    void onlyBearerHeaderIsAcceptedAndPreflightRemainsPublic() throws Exception {
        String token = login();
        rejected(token.substring(7));
        mvc.perform(get(AUTH + "/me").cookie(new Cookie("Authorization", token.substring(7)))
                        .param("Authorization", token))
                .andExpect(status().isUnauthorized());
        mvc.perform(options(AUTH + "/me").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    @Test
    void permissionChangesApplyOnTheNextRequest() throws Exception {
        String token = login();
        mvc.perform(get("/api/v1/probe/list")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/probe/list").header("Authorization", token)).andExpect(status().isOk());
        jdbc.update("DELETE FROM sys_user_role WHERE user_id=?", userId);
        mvc.perform(get("/api/v1/probe/list").header("Authorization", token).header("X-Trace-Id", "trace403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301))
                .andExpect(jsonPath("$.traceId").value("trace403"));
        mvc.perform(get(AUTH + "/me").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.permissions").isEmpty());
    }

    @Test
    void menuAccessComesFromRoleGrants() throws Exception {
        String role = "second-role-" + userId;
        jdbc.update("INSERT INTO sys_role(code,name) VALUES (?, '测试角色')", role);
        jdbc.update("INSERT INTO sys_user_role SELECT ?,id FROM sys_role WHERE code=?", userId, role);
        jdbc.update("INSERT INTO sys_role_menu SELECT id,1 FROM sys_role WHERE code=?", role);
        jdbc.update("""
                INSERT INTO sys_role_permission SELECT r.id,p.id FROM sys_role r CROSS JOIN sys_permission p
                WHERE r.code=? AND p.code='system:user:list'
                """, role);
        String token = login();
        mvc.perform(get(AUTH + "/me").header("Authorization", token))
                .andExpect(jsonPath("$.data.permissions[?(@ == 'system:user:list')]", hasSize(1)));
        mvc.perform(get(AUTH + "/menus").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].routeName").value("SystemUser"))
                .andExpect(jsonPath("$.data[0].id").isString());
        jdbc.update("DELETE FROM sys_user_role WHERE user_id=?", userId);
        mvc.perform(get(AUTH + "/menus").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void duplicateKeysConflictAndTheRateWindowAlsoAppliesWithoutKeys() throws Exception {
        String token = login();
        String path = "/api/v1/probe/write";
        mvc.perform(options(path).header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,idempotency-key"))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("idempotency-key")));
        mvc.perform(post(path).header("Authorization", token).header("Idempotency-Key", "bad key"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(path).header("Authorization", token).header("Idempotency-Key", "request-1"))
                .andExpect(status().isOk());
        mvc.perform(post(path).header("Authorization", token).header("Idempotency-Key", "request-1"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value(40902));
        mvc.perform(post(path).header("Authorization", token)).andExpect(status().isOk());
        mvc.perform(post(path).header("Authorization", token).header("X-Trace-Id", "limit"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value(42901))
                .andExpect(jsonPath("$.traceId").value("limit"));
        mvc.perform(get("/api/v1/probe/list").header("Authorization", token)).andExpect(status().isOk());
    }

    private void rejected(String authorization) throws Exception {
        mvc.perform(get(AUTH + "/me").header("Authorization", authorization).header("X-Trace-Id", "test401"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101))
                .andExpect(jsonPath("$.traceId").value("test401"));
    }
}
