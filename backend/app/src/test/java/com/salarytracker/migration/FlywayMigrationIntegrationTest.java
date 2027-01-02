package com.salarytracker.migration;

import com.salarytracker.integration.DockerAvailabilityExtension;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(DockerAvailabilityExtension.class)
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlywayMigrationIntegrationTest {
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.36")
            .withDatabaseName("salary_migration")
            .withUsername("salary")
            .withPassword("salary");

    @Test
    @Order(1)
    void replaysAllMigrationsOnAnEmptyMySqlDatabase() throws Exception {
        Flyway flyway = flyway(false);

        flyway.migrate();
        flyway.validate();

        assertEquals("79", flyway.info().current().getVersion().getVersion());
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             var statement = connection.createStatement()) {
            assertEquals("utf8mb4_0900_ai_ci", scalarString(statement,
                    "SELECT TABLE_COLLATION FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_name = 'agent_session'"));
            assertEquals(0L, scalar(statement,
                    "SELECT COUNT(*) FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' " +
                            "AND table_name <> 'flyway_schema_history' AND table_collation = 'utf8mb4_unicode_ci'"));
            assertTrue(tableExists(connection, "work_record"));
            assertEquals(39L, scalar(statement, "SELECT COUNT(*) FROM holiday WHERE year_key=2026"));
            assertTrue(tableExists(connection, "ledger_transaction"));
            assertTrue(tableExists(connection, "ledger_sync_oplog"));
            assertTrue(tableExists(connection, "ledger_scheduled_task"));
            assertTrue(tableExists(connection, "ai_model_connection"));
            assertTrue(tableExists(connection, "ai_usage"));
            assertTrue(tableExists(connection, "agent_tool_call"));
            assertTrue(tableExists(connection, "agent_approval"));
            assertTrue(tableExists(connection, "mcp_personal_token"));
            assertTrue(tableExists(connection, "mcp_tool_call"));
            assertTrue(tableExists(connection, "mcp_external_action"));
            assertTrue(tableExists(connection, "mcp_oauth_client"));
            assertTrue(tableExists(connection, "mcp_grant"));
            assertTrue(tableExists(connection, "mcp_oauth_code"));
            assertTrue(tableExists(connection, "mcp_protocol_event"));
            assertTrue(tableExists(connection, "task_list"));
            assertTrue(tableExists(connection, "task"));
            assertTrue(tableExists(connection, "task_setting"));
            assertTrue(tableExists(connection, "task_tag"));
            assertTrue(tableExists(connection, "task_tag_link"));
            assertTrue(tableExists(connection, "task_checklist_item"));
            assertTrue(columnExists(connection, "task", "deleted_root_public_id"));
            assertTrue(columnExists(connection, "task", "series_id"));
            assertTrue(tableExists(connection, "task_reminder"));
            assertTrue(tableExists(connection, "task_reminder_fire"));
            assertTrue(tableExists(connection, "task_inbox_message"));
            assertTrue(tableExists(connection, "task_sync_cursor"));
            assertTrue(tableExists(connection, "user_task_stats"));
            assertTrue(!tableExists(connection, "task_recurrence_instance"));
            assertTrue(tableExists(connection, "focus_session"));
            assertTrue(tableExists(connection, "habit"));
            assertTrue(tableExists(connection, "habit_checkin"));
            assertTrue(tableExists(connection, "countdown"));
            assertTrue(tableExists(connection, "task_filter"));
            assertTrue(tableExists(connection, "task_import_batch"));
            assertTrue(indexExists(connection, "task", "ft_task_title_description"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(*) FROM permission WHERE code IN ('task:read','task:write')"));
            assertTrue(tableExists(connection, "quit_smoking_setting"));
            assertTrue(tableExists(connection, "quit_smoking_day"));
            assertTrue(tableExists(connection, "quit_smoking_craving"));
            assertTrue(columnExists(connection, "quit_smoking_setting", "cigarette_type"));
            assertTrue(columnExists(connection, "quit_smoking_setting", "tar_per_cigarette"));
            assertTrue(columnExists(connection, "quit_smoking_setting", "co_per_cigarette"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(*) FROM permission WHERE code IN ('tools:read','tools:write')"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(DISTINCT p.code) FROM role_permission rp " +
                    "JOIN permission p ON p.id = rp.permission_id WHERE p.code IN ('tools:read','tools:write')"));
            assertTrue(tableExists(connection, "ai_usage_budget"));
            assertTrue(tableExists(connection, "ai_usage_alert"));
            assertTrue(columnExists(connection, "mcp_external_action", "commit_status"));
            assertTrue(columnExists(connection, "mcp_personal_token", "refresh_token_hash"));
            assertTrue(columnExists(connection, "mcp_oauth_client", "last_used_at"));
            assertTrue(columnExists(connection, "mcp_grant", "last_used_at"));
            assertTrue(columnExists(connection, "mcp_tool_call", "auth_type"));
            assertTrue(indexExists(connection, "ledger_transaction", "idx_ledger_transaction_book_date"));
            assertTrue(indexExists(connection, "agent_turn", "idx_agent_turn_status_created"));
            assertTrue(indexExists(connection, "ledger_transaction", "idx_ledger_tx_book_del_acct_cov"));
            assertTrue(indexExists(connection, "ledger_transaction", "idx_ledger_tx_book_del_kind_date_cat_amt"));
            assertTrue(indexExists(connection, "ledger_budget", "idx_ledger_budget_book_month_del"));
            assertTrue(indexExists(connection, "task", "idx_task_parent_user_del_status"));
            assertTrue(indexExists(connection, "holiday", "idx_holiday_year_date"));
            assertTrue(indexExists(connection, "work_record", "idx_work_record_user_del_date"));
            assertTrue(!indexExists(connection, "work_record", "idx_work_record_user_date"));
            assertTrue(columnExists(connection, "task_setting", "feed_include_ledger"));
            assertEquals(List.of("status", "queue_position", "created_at", "session_id", "user_id"),
                    indexColumns(connection, "agent_turn", "idx_agent_turn_status_created"));
            assertEquals(List.of("book_id", "deleted", "parent_id"),
                    indexColumns(connection, "ledger_category", "idx_ledger_category_book_parent"));
            assertTrue(!indexExists(connection, "ledger_transaction", "idx_ledger_transaction_user_date"));
            assertTrue(!indexExists(connection, "ledger_transaction", "idx_ledger_transaction_book_active_date"));
            assertTrue(!indexExists(connection, "task", "idx_task_user_updated"));
            assertTrue(!indexExists(connection, "task", "idx_task_user_order"));
            assertEquals(0L, scalar(statement, "SELECT COUNT(*) FROM work_record WHERE lunch_min IS NULL"));
        }
    }

    @Test
    @Order(2)
    void upgradesLegacyWorktimeFixtureWithoutLosingUsersRecordsOrBooks() throws Exception {
        Flyway cleanup = flyway(false);
        cleanup.clean();
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE settings (id INT NOT NULL PRIMARY KEY, data TEXT NOT NULL)");
            statement.execute("CREATE TABLE records (`date` VARCHAR(10) NOT NULL PRIMARY KEY, `start` VARCHAR(5) NOT NULL, `end` VARCHAR(5) NOT NULL DEFAULT '', rest INT NOT NULL DEFAULT 0)");
            statement.execute("CREATE TABLE kv (`key` VARCHAR(64) NOT NULL PRIMARY KEY, value TEXT NOT NULL)");
            statement.execute("INSERT INTO settings(id,data) VALUES (1,'{\"salaryPre\":18000,\"salaryPost\":14500,\"basis\":\"pre\",\"workStart\":\"08:30\",\"workEnd\":\"17:30\",\"lunchMin\":60,\"daysPerMonth\":21.75,\"autoDays\":false}')");
            statement.execute("INSERT INTO records(`date`,`start`,`end`,rest) VALUES ('2026-08-03','08:32','18:10',60),('2026-08-04','08:40','',45)");
        }

        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion(MigrationVersion.fromVersion("0"))
                .cleanDisabled(false)
                .load();
        flyway.migrate();
        flyway.validate();

        assertEquals("79", flyway.info().current().getVersion().getVersion());
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             var statement = connection.createStatement()) {
            assertEquals(1L, scalar(statement, "SELECT COUNT(*) FROM app_user"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(*) FROM work_record WHERE user_id=1 AND deleted=FALSE"));
            assertEquals(1L, scalar(statement, "SELECT COUNT(*) FROM ledger_book WHERE owner_user_id=1 AND deleted=FALSE"));
            assertEquals(18000L, scalar(statement, "SELECT salary_pre FROM work_setting WHERE user_id=1"));
            assertEquals(2L, scalar(statement, "SELECT source_count FROM migration_reconciliation WHERE migration_name='legacy-records-to-work-record'"));
            assertEquals(2L, scalar(statement, "SELECT target_count FROM migration_reconciliation WHERE migration_name='legacy-records-to-work-record'"));
            assertEquals(-22L, scalar(statement, "SELECT overtime_min FROM work_record WHERE date='2026-08-03'"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(*) FROM work_record WHERE calc_version='phase0-v2-day-type'"));
            assertEquals(2L, scalar(statement, "SELECT COUNT(*) FROM work_record WHERE lunch_min=60"));
        }
    }

    @Test
    @Order(3)
    void upgradesUtf8mb4UnicodeCiAiTablesWithForeignKeysTo0900AiCi() throws Exception {
        Flyway cleanup = flyway(false);
        cleanup.clean();

        Flyway toV76 = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .target("76")
                .cleanDisabled(false)
                .load();
        toV76.migrate();

        String[] aiTables = {
                "agent_approval", "agent_message", "agent_pending_action", "agent_prompt_version",
                "agent_session", "agent_session_group", "agent_tool_call", "agent_turn",
                "ai_environment_pricing", "ai_model_connection", "ai_model_pricing",
                "ai_usage", "ai_usage_alert", "ai_usage_budget", "mcp_external_action"
        };
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             var statement = connection.createStatement()) {
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            for (String table : aiTables) {
                statement.execute("ALTER TABLE " + table +
                        " CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            }
            statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            assertEquals(15L, scalar(statement,
                    "SELECT COUNT(*) FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' " +
                            "AND table_name <> 'flyway_schema_history' AND table_collation = 'utf8mb4_unicode_ci'"));
        }

        Flyway latest = flyway(false);
        latest.migrate();
        latest.validate();

        assertEquals("79", latest.info().current().getVersion().getVersion());
        try (Connection connection = DriverManager.getConnection(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             var statement = connection.createStatement()) {
            assertEquals(0L, scalar(statement,
                    "SELECT COUNT(*) FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' " +
                            "AND table_name <> 'flyway_schema_history' AND table_collation = 'utf8mb4_unicode_ci'"));
            assertEquals("utf8mb4_0900_ai_ci", scalarString(statement,
                    "SELECT TABLE_COLLATION FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_name = 'agent_approval'"));
            assertEquals("utf8mb4_0900_ai_ci", scalarString(statement,
                    "SELECT TABLE_COLLATION FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_name = 'agent_turn'"));
            assertEquals("utf8mb4_0900_ai_ci", scalarString(statement,
                    "SELECT TABLE_COLLATION FROM information_schema.tables " +
                            "WHERE table_schema = DATABASE() AND table_name = 'agent_session'"));
        }
    }

    private Flyway flyway(boolean baselineLegacy) {
        var configuration = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(false);
        if (baselineLegacy) {
            configuration.baselineOnMigrate(true).baselineVersion(MigrationVersion.fromVersion("0"));
        }
        return configuration.load();
    }

    private long scalar(java.sql.Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            assertTrue(result.next());
            return result.getLong(1);
        }
    }

    private String scalarString(java.sql.Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            assertTrue(result.next());
            return result.getString(1);
        }
    }

    private boolean tableExists(Connection connection, String table) throws Exception {
        try (ResultSet result = connection.getMetaData().getTables(
                connection.getCatalog(), null, table, new String[]{"TABLE"})) {
            return result.next();
        }
    }

    private boolean columnExists(Connection connection, String table, String column) throws Exception {
        try (ResultSet result = connection.getMetaData().getColumns(
                connection.getCatalog(), null, table, column)) {
            return result.next();
        }
    }

    private boolean indexExists(Connection connection, String table, String index) throws Exception {
        try (ResultSet result = connection.getMetaData().getIndexInfo(
                connection.getCatalog(), null, table, false, false)) {
            while (result.next()) {
                if (index.equalsIgnoreCase(result.getString("INDEX_NAME"))) return true;
            }
            return false;
        }
    }

    private List<String> indexColumns(Connection connection, String table, String index) throws Exception {
        List<String> columns = new ArrayList<>();
        try (var ps = connection.prepareStatement(
                "SELECT COLUMN_NAME FROM information_schema.STATISTICS " +
                        "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ? " +
                        "ORDER BY SEQ_IN_INDEX")) {
            ps.setString(1, table);
            ps.setString(2, index);
            try (ResultSet result = ps.executeQuery()) {
                while (result.next()) {
                    columns.add(result.getString(1));
                }
            }
        }
        return columns;
    }
}
