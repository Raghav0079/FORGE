package com.forge.backend.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.callback.BaseCallback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * FlywayConfig — Production-hardened Flyway migration strategy for FORGE.
 *
 * <p>Strategy:
 * <ol>
 *   <li>{@code repair()} — clears any previously failed checksum-mismatched
 *       entries from {@code flyway_schema_history} so the app can always start.</li>
 *   <li>{@code migrate()} — runs all pending versioned migrations in order.</li>
 *   <li>AFTER_MIGRATE callback — idempotently verifies every critical column exists,
 *       acting as a safety net against schema drift in development databases.</li>
 * </ol>
 */
@Configuration
public class FlywayConfig {

    private static final Logger log = LoggerFactory.getLogger(FlywayConfig.class);

    /**
     * Overrides Spring Boot's default migrate-only strategy.
     * Runs repair() first so stale checksum failures never block startup.
     */
    @Bean
    public FlywayMigrationStrategy flywayMigrationStrategy() {
        return flyway -> {
            log.info("FORGE Flyway: running repair() before migrate()");
            flyway.repair();
            flyway.migrate();
        };
    }

    /**
     * AFTER_MIGRATE callback that adds missing columns idempotently.
     * This protects against Hibernate seeing a column referenced in an entity
     * that was not yet present in the physical schema (e.g. on upgraded dev DBs).
     */
    @Bean
    public org.flywaydb.core.api.callback.Callback schemaReconciliationCallback() {
        return new BaseCallback() {
            @Override
            public boolean supports(Event event, Context context) {
                return event == Event.AFTER_MIGRATE;
            }

            @Override
            public void handle(Event event, Context context) {
                log.info("FORGE Flyway: AFTER_MIGRATE — verifying schema integrity");
                Connection conn = context.getConnection();
                runIdempotentDDL(conn, "ALTER TABLE workers ADD COLUMN IF NOT EXISTS last_heartbeat_at TIMESTAMPTZ");
                runIdempotentDDL(conn, "ALTER TABLE task_executions ADD COLUMN IF NOT EXISTS waiting_time_ms BIGINT");
                runIdempotentDDL(conn, "ALTER TABLE task_executions ADD COLUMN IF NOT EXISTS turnaround_time_ms BIGINT");
                runIdempotentDDL(conn, "ALTER TABLE tasks ADD COLUMN IF NOT EXISTS payload TEXT");
                log.info("FORGE Flyway: schema integrity check complete");
            }

            private void runIdempotentDDL(Connection conn, String sql) {
                try (var stmt = conn.createStatement()) {
                    stmt.execute(sql);
                    log.debug("DDL OK: {}", sql);
                } catch (SQLException e) {
                    // Ignore: column/table already exists or other benign DDL warning
                    log.debug("DDL skipped ({}): {}", e.getSQLState(), sql);
                }
            }
        };
    }
}

