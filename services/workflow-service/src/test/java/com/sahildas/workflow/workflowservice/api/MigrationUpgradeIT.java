package com.sahildas.workflow.workflowservice.api;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the migrations upgrade a database created by the original V1 schema (what is running
 * on Neon today), including legacy rows and duplicate names.
 */
class MigrationUpgradeIT {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static JdbcTemplate jdbc;
    private static DriverManagerDataSource dataSource;

    @BeforeAll
    static void start() {
        POSTGRES.start();
        dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @Test
    void upgradesLegacyData() {
        flyway("1").migrate();
        jdbc.update("INSERT INTO workflows (id, name, status, created_at, updated_at) VALUES "
                + "('00000000-0000-0000-0000-000000000001', 'Payroll', 'ACTIVE', '2025-01-01 10:00', '2025-01-01 10:00'),"
                + "('00000000-0000-0000-0000-000000000002', 'payroll', 'DRAFT', '2025-02-01 10:00', '2025-02-01 10:00')");
        jdbc.update("INSERT INTO workflow_versions (id, workflow_id, version_number, status) VALUES "
                + "('00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-000000000001', 1, 'ACTIVE')");
        jdbc.update("INSERT INTO workflow_steps (id, workflow_version_id, name, step_type, sequence) VALUES "
                + "('00000000-0000-0000-0000-0000000000b1', '00000000-0000-0000-0000-0000000000a1', 'Call', 'TASK', 1)");

        flyway(null).migrate();

        assertThat(jdbc.queryForList("SELECT name FROM workflows ORDER BY created_at", String.class))
                .containsExactly("Payroll", "payroll (00000000)");
        Map<String, Object> version = jdbc.queryForMap("SELECT status, published_at FROM workflow_versions");
        assertThat(version.get("status")).isEqualTo("PUBLISHED");
        assertThat(version.get("published_at")).isNotNull();
        Map<String, Object> step = jdbc.queryForMap("SELECT step_type, step_key FROM workflow_steps");
        assertThat(step.get("step_type")).isEqualTo("HTTP");
        assertThat((String) step.get("step_key")).startsWith("step_1_");
        assertThat(jdbc.queryForObject(
                "SELECT data_type FROM information_schema.columns WHERE table_name='workflows' AND column_name='created_at'",
                String.class)).isEqualTo("timestamp with time zone");
    }

    private static Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }
}
