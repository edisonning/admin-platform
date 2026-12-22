package com.example.admin;

import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.mysql.MySQLContainer;

import java.util.UUID;

/** Share the isolated servers, not application contexts: Sa-Token holds its Redis DAO in JVM-wide state. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class IntegrationTest {
    static final Services SERVICES = Services.start();

    // Use a separate catalog so the upgrade test cannot affect fresh-install tests.
    static DriverManagerDataSource upgradeDatabase() {
        String url = SERVICES.jdbcUrl().replace("/admin_platform_test", "/admin_platform_upgrade");
        if (url.equals(SERVICES.jdbcUrl())) throw new IllegalStateException("Missing isolated test database");
        return new DriverManagerDataSource(url, "admin_test", SERVICES.password());
    }

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", SERVICES::jdbcUrl);
        registry.add("spring.datasource.username", () -> "admin_test");
        registry.add("spring.datasource.password", SERVICES::password);
        registry.add("spring.data.redis.host", SERVICES::redisHost);
        registry.add("spring.data.redis.port", SERVICES::redisPort);
        registry.add("spring.data.redis.password", SERVICES::password);
        // Never seed an isolated test database with a developer's real password.
        registry.add("admin.bootstrap.password", () -> "dev-fixture-only");
    }

    record Services(String jdbcUrl, String redisHost, int redisPort, String password) {
        @Override public String toString() { return "Isolated test services"; }
        static Services start() {
            if ("local".equals(System.getProperty("it.services"))) {
                String password = System.getenv("IT_PASSWORD");
                if (password == null || password.isBlank()) throw new IllegalStateException("IT_PASSWORD required");
                int mysqlPort = Integer.parseInt(System.getenv("IT_MYSQL_PORT"));
                int redisPort = Integer.parseInt(System.getenv("IT_REDIS_PORT"));
                return new Services("jdbc:mysql://127.0.0.1:" + mysqlPort
                        + "/admin_platform_test?allowPublicKeyRetrieval=true&sslMode=DISABLED&connectionTimeZone=UTC",
                        "127.0.0.1", redisPort, password);
            }
            String password = UUID.randomUUID().toString();
            var mysql = new MySQLContainer("mysql:8.4").withDatabaseName("admin_platform_test")
                    .withUsername("admin_test").withPassword(password)
                    .withCopyToContainer(Transferable.of("""
                            CREATE DATABASE admin_platform_upgrade CHARACTER SET utf8mb4;
                            GRANT ALL ON admin_platform_upgrade.* TO 'admin_test'@'%';
                            CREATE DATABASE admin_platform_bootstrap CHARACTER SET utf8mb4;
                            GRANT ALL ON admin_platform_bootstrap.* TO 'admin_test'@'%';
                            """), "/docker-entrypoint-initdb.d/upgrade.sql");
            var redis = new GenericContainer<>("redis:8.6-alpine").withExposedPorts(6379)
                    .withCommand("redis-server", "--requirepass", password);
            mysql.start();
            redis.start();
            return new Services(mysql.getJdbcUrl(), redis.getHost(), redis.getMappedPort(6379), password);
        }
    }
}
