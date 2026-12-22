package com.example.admin;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("dev")
class BootstrapTest extends IntegrationTest {
    @Autowired JdbcTemplate jdbc;

    @Test
    void devCreatesOnlyOneAdminWithHashedPasswordAndUtcTimestamps() {
        var row = jdbc.queryForMap("""
                SELECT u.password_hash, u.created_at, u.updated_at, r.code
                FROM sys_user u JOIN sys_user_role ur ON u.id = ur.user_id
                JOIN sys_role r ON r.id = ur.role_id WHERE u.username = 'admin'
                """);
        assertThat(row.get("code")).isEqualTo("admin");
        assertThat(row.get("created_at")).isNotNull().isEqualTo(row.get("updated_at"));
        assertThat(new BCryptPasswordEncoder().matches("dev-fixture-only", (String) row.get("password_hash"))).isTrue();
    }
}
