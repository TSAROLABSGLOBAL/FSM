package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.testsupport.PostgresIntegrationTest;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExternalTestResultMigrationIntegrationTest extends PostgresIntegrationTest {

    private static final String MIGRATION_VERSION = "50";
    private static final String PREVIOUS_VERSION = "49";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.username}")
    private String username;

    @Value("${spring.datasource.password}")
    private String password;

    @Test
    void migration_isAppliedSuccessfullyOnStartup() {
        Boolean success = jdbcTemplate.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = ?", Boolean.class, MIGRATION_VERSION);
        String script = jdbcTemplate.queryForObject(
                "SELECT script FROM flyway_schema_history WHERE version = ?", String.class, MIGRATION_VERSION);

        assertThat(success).isTrue();
        assertThat(script).isEqualTo("V50__external_test_results.sql");
    }

    @Test
    void migration_createsConstraintsAndIndexes() {
        List<String> constraints = jdbcTemplate.queryForList(
                """
                SELECT conname FROM pg_constraint
                WHERE conrelid IN ('external_test_results'::regclass, 'external_test_result_events'::regclass)
                """,
                String.class);
        assertThat(constraints)
                .contains(
                        "uq_external_test_results_source_result",
                        "uq_external_test_results_idempotency_key",
                        "ck_external_test_results_status");

        List<String> foreignKeys = jdbcTemplate.queryForList(
                """
                SELECT confrelid::regclass::text || ':' || confdeltype::text FROM pg_constraint
                WHERE contype = 'f'
                  AND conrelid IN ('external_test_results'::regclass, 'external_test_result_events'::regclass)
                """,
                String.class);
        assertThat(foreignKeys)
                .containsExactlyInAnyOrder("orders:n", "task_instances:n", "external_test_results:c");

        List<String> indexes = jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE tablename IN ('external_test_results', 'external_test_result_events')",
                String.class);
        assertThat(indexes)
                .contains(
                        "idx_external_test_results_work_order",
                        "idx_external_test_results_task",
                        "idx_external_test_results_external_order",
                        "idx_external_test_results_link_status",
                        "idx_external_test_result_events_result",
                        "idx_external_test_result_events_correlation");
    }

    @Test
    void migration_upgradesExistingDatabaseWithoutTouchingExistingData() {
        String database = "wfm_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        jdbcTemplate.execute("CREATE DATABASE " + database);
        try {
            String url = datasourceUrl.replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
            DriverManagerDataSource upgradeDataSource = new DriverManagerDataSource(url, username, password);
            JdbcTemplate upgradeJdbc = new JdbcTemplate(upgradeDataSource);

            flyway(upgradeDataSource, PREVIOUS_VERSION).migrate();
            assertThat(tableExists(upgradeJdbc, "external_test_results")).isFalse();
            upgradeJdbc.update(
                    "INSERT INTO orders (id, tenant_id, external_id, created_at, updated_at) "
                            + "VALUES ('aaaaaaaaaaaaaaaaaaaaaaaa', 'default', 'OSM-1', now(), now())");
            upgradeJdbc.update(
                    "INSERT INTO task_instances (id, tenant_id, order_id, created_at, updated_at) "
                            + "VALUES ('bbbbbbbbbbbbbbbbbbbbbbbb', 'default', 'aaaaaaaaaaaaaaaaaaaaaaaa', now(), now())");

            flyway(upgradeDataSource, MIGRATION_VERSION).migrate();

            assertThat(tableExists(upgradeJdbc, "external_test_results")).isTrue();
            assertThat(tableExists(upgradeJdbc, "external_test_result_events")).isTrue();
            assertThat(upgradeJdbc.queryForObject(
                            "SELECT external_id FROM orders WHERE id = 'aaaaaaaaaaaaaaaaaaaaaaaa'", String.class))
                    .isEqualTo("OSM-1");
            assertThat(upgradeJdbc.queryForObject(
                            "SELECT order_id FROM task_instances WHERE id = 'bbbbbbbbbbbbbbbbbbbbbbbb'", String.class))
                    .isEqualTo("aaaaaaaaaaaaaaaaaaaaaaaa");
            upgradeJdbc.update(
                    """
                    INSERT INTO external_test_results
                        (id, external_result_id, source_system, work_order_id, task_id, test_type, status,
                         link_status, measured_at, received_at)
                    VALUES ('cccccccccccccccccccccccc', 'OTDR-1', 'EXFO-TestCloud', 'aaaaaaaaaaaaaaaaaaaaaaaa',
                            'bbbbbbbbbbbbbbbbbbbbbbbb', 'OTDR', 'passed', 'linked', now(), now())
                    """);
            assertThat(upgradeJdbc.queryForObject(
                            "SELECT result_payload::text FROM external_test_results WHERE id = 'cccccccccccccccccccccccc'",
                            String.class))
                    .isEqualTo("{}");
        } finally {
            jdbcTemplate.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }

    private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private static boolean tableExists(JdbcTemplate jdbc, String table) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table));
    }
}
