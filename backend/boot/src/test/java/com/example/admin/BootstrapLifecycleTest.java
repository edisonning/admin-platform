package com.example.admin;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BootstrapLifecycleTest extends IntegrationTest {
    private static final String FIRST = "bootstrap-fixture-one";
    private static final String SECOND = "bootstrap-fixture-two";

    private ConfigurableApplicationContext start(String profiles, String password) {
        String url = SERVICES.jdbcUrl().replace("/admin_platform_test", "/admin_platform_bootstrap");
        assertThat(url).contains("/admin_platform_bootstrap");
        return new SpringApplicationBuilder(AdminApplication.class)
                .initializers(context -> context.getEnvironment().getPropertySources().addFirst(
                        new MapPropertySource("isolated-bootstrap", Map.of(
                                "spring.datasource.url", url,
                                "spring.datasource.username", "admin_test",
                                "spring.datasource.password", SERVICES.password(),
                                "spring.data.redis.host", SERVICES.redisHost(),
                                "spring.data.redis.port", SERVICES.redisPort(),
                                "spring.data.redis.password", SERVICES.password(),
                                "admin.bootstrap.password", password))))
                .run("--spring.profiles.active=" + profiles, "--server.address=127.0.0.1", "--server.port=0");
    }

    @Test
    void startsFromEmptyDatabaseAndNeverOverwritesTheFirstAdmin() {
        for (String profile : new String[]{"prod", "prod,dev", "dev,prod", "dev"}) {
            try (var app = start(profile, profile.equals("dev") ? "" : FIRST)) {
                var jdbc = app.getBean(JdbcTemplate.class);
                assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("admin_platform_bootstrap");
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class)).as(profile).isZero();
            }
        }
        String hash;
        try (var app = start("dev", FIRST)) {
            var jdbc = app.getBean(JdbcTemplate.class);
            hash = jdbc.queryForObject("SELECT password_hash FROM sys_user WHERE username='admin'", String.class);
            assertThat(new BCryptPasswordEncoder().matches(FIRST, hash)).isTrue();
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM sys_user WHERE created_at = updated_at
                    AND ABS(TIMESTAMPDIFF(SECOND, created_at, UTC_TIMESTAMP())) < 60
                    """, Integer.class)).isOne();
        }
        try (var app = start("dev", SECOND)) {
            var jdbc = app.getBean(JdbcTemplate.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", Integer.class)).isOne();
            assertThat(hash.equals(jdbc.queryForObject("SELECT password_hash FROM sys_user", String.class))).isTrue();
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM sys_user_role ur JOIN sys_role r ON r.id=ur.role_id WHERE r.code='admin'
                    """, Integer.class)).isOne();
        }
    }
}
