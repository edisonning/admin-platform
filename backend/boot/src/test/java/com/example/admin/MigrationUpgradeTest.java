package com.example.admin;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationUpgradeTest extends IntegrationTest {
    @Test
    void upgradesPopulatedV1WithoutLosingUsersOrGrants() {
        var database = upgradeDatabase();
        var jdbc = new JdbcTemplate(database);
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("admin_platform_upgrade");
        assertThat(jdbc.queryForList("SHOW TABLES", String.class)).isEmpty();

        var v1 = Flyway.configure().dataSource(database).target("1").load();
        assertThat(v1.migrate().migrationsExecuted).isEqualTo(1);
        jdbc.update("""
                INSERT INTO sys_user(id,username,password_hash,nickname,created_at,updated_at)
                VALUES (42,'existing','fixture','原账号',UTC_TIMESTAMP(),UTC_TIMESTAMP())
                """);
        jdbc.update("INSERT INTO sys_user_role(user_id,role_id) VALUES (42,1)");

        var latest = Flyway.configure().dataSource(database).load();
        assertThat(latest.migrate().migrationsExecuted).isGreaterThanOrEqualTo(2);
        latest.validate();
        assertThat(jdbc.queryForObject("""
                SELECT u.nickname FROM sys_user u JOIN sys_user_role ur ON ur.user_id=u.id
                JOIN sys_role r ON r.id=ur.role_id
                WHERE u.id=42 AND u.username='existing' AND u.deleted=FALSE AND r.code='admin'
                """, String.class)).isEqualTo("原账号");
        assertThat(jdbc.queryForList("SHOW TABLES", String.class)).contains("sys_operation_log");
        assertThat(latest.migrate().migrationsExecuted).isZero();
    }
}
