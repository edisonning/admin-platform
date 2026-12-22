package com.example.admin;

import com.baomidou.mybatisplus.core.exceptions.MybatisPlusException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.admin.fixture.PluginProbeMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(PersistenceTest.ProbeConfig.class)
@ActiveProfiles("test")
class PersistenceTest extends IntegrationTest {
    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;
    @Autowired PluginProbeMapper probe;
    @Autowired CheckedWrite checkedWrite;

    @TestConfiguration(proxyBeanMethods = false)
    static class ProbeConfig {
        @Bean CheckedWrite checkedWrite() { return new CheckedWrite(); }
    }

    static class CheckedWrite {
        @Transactional
        public void write(JdbcTemplate jdbc) throws IOException {
            jdbc.update("INSERT INTO sys_role(code,name) VALUES ('rollback-probe','rollback-probe')");
            throw new IOException("checked failure");
        }
    }

    @Test
    void checkedFailuresRollBackRealWrites() {
        try {
            assertThatThrownBy(() -> checkedWrite.write(jdbc)).isInstanceOf(IOException.class);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE code='rollback-probe'", Integer.class))
                    .isZero();
        } finally {
            jdbc.update("DELETE FROM sys_role WHERE code='rollback-probe'");
        }
    }

    @Test
    void xmlPaginationCountsBeforeLimitingRecords() {
        var page = probe.pagePermissions(new Page<>(2, 2));
        assertThat(page.getTotal()).isGreaterThanOrEqualTo(6);
        assertThat(page.getRecords()).hasSize(2);
    }

    @Test
    void updateWithoutConditionIsRejected() {
        assertThatThrownBy(probe::updateWithoutWhere).hasRootCauseInstanceOf(MybatisPlusException.class);
    }

    @Test
    void userAndAuditColumnsMatchThePersistenceContract() {
        assertThat(columns("sys_user")).containsExactly(
                "id:bigint:NO:-:auto_increment", "username:varchar(64):NO:-:", "password_hash:varchar(100):NO:-:",
                "nickname:varchar(80):NO:-:", "enabled:tinyint(1):NO:1:", "created_at:datetime:NO:-:",
                "updated_at:datetime:NO:-:", "deleted:tinyint(1):NO:0:");
        assertThat(columns("sys_operation_log")).containsExactly(
                "id:bigint:NO:-:auto_increment", "operator_id:bigint:NO:-:", "operation_name:varchar(128):NO:-:",
                "trace_id:varchar(64):NO:-:", "succeeded:tinyint(1):NO:-:", "occurred_at:datetime(6):NO:-:",
                "duration_ms:bigint:NO:-:");
    }

    private List<String> columns(String table) {
        return jdbc.queryForList("""
                SELECT CONCAT_WS(':', column_name, column_type, is_nullable, COALESCE(column_default, '-'), extra)
                FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ?
                ORDER BY ordinal_position
                """, String.class, table);
    }

    @Test
    void migrationsAreRepeatableWithoutDuplicatingGrants() {
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForList("show tables", String.class)).contains("sys_user", "sys_role",
                "sys_permission", "sys_menu", "sys_user_role", "sys_role_menu", "sys_role_permission", "sys_operation_log");
        assertThat(jdbc.queryForObject("select count(*) from sys_role where code='admin'", Integer.class))
                .isEqualTo(1);
    }
}
