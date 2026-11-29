package com.sahildas.workflow.executionservice.api;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Upgrades a database holding executions recorded by the pre-engine (V2) schema. */
class MigrationUpgradeIT {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
    private static DriverManagerDataSource dataSource;
    private static JdbcTemplate jdbc;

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
    void upgradesLegacyExecutions() {
        flyway("2").migrate();
        jdbc.update("INSERT INTO workflow_executions (id, workflow_id, status, started_at, input_payload) VALUES "
                + "('00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-0000000000aa', 'PENDING', "
                + "'2025-03-01 09:00', '{\"a\": 1}')");
        jdbc.update("INSERT INTO step_executions (id, workflow_execution_id, step_name, step_type, sequence, status, retry_count) "
                + "VALUES ('00000000-0000-0000-0000-0000000000b1', '00000000-0000-0000-0000-000000000001', 'Old', 'TASK', 1, 'PENDING', 2)");

        flyway(null).migrate();

        Map<String, Object> execution = jdbc.queryForMap(
                "SELECT status, created_at, definition_snapshot, trigger_type FROM workflow_executions");
        assertThat(execution.get("status")).isEqualTo("PENDING");
        assertThat(execution.get("created_at")).isNotNull();
        assertThat(execution.get("definition_snapshot")).isNull();
        assertThat(execution.get("trigger_type")).isEqualTo("API");

        Map<String, Object> step = jdbc.queryForMap("SELECT status, attempt, next_run_at FROM step_executions");
        assertThat(step.get("status")).isEqualTo("SCHEDULED");
        assertThat(step.get("attempt")).isEqualTo(3);
        assertThat(step.get("next_run_at")).as("legacy steps must never be picked up").isNull();
    }

    private static Flyway flyway(String target) {
        var config = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .table("execution_flyway_schema_history").baselineOnMigrate(true).baselineVersion("1");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }
}
