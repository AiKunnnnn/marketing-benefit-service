package com.example.marketingbenefit.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.marketingbenefit.MySqlTestSupport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;

@SpringBootTest
class CouponTemplateMigrationTests extends MySqlTestSupport {
    @org.springframework.beans.factory.annotation.Autowired
    javax.sql.DataSource actualBusinessDataSource;

    @BeforeEach
    void confirmActiveProbesAreIsolated() throws Exception {
        try (var connection = actualBusinessDataSource.getConnection()) {
            IsolatedDatabaseTestGuard.requireIsolated(connection);
        }
    }

    @TempDir
    Path temporaryScripts;

    @Test
    void allTenColumnsDefaultsConstraintsAndHistoryMatchDecisions() throws Exception {
        var columns = jdbcTemplate.queryForList("""
                SELECT COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE,COLUMN_DEFAULT,EXTRA,COLLATION_NAME,DATETIME_PRECISION
                FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='coupon_template'
                ORDER BY ORDINAL_POSITION
                """);
        assertThat(columns).extracting(row -> row.get("COLUMN_NAME")).containsExactly("id", "name", "status",
                "discount_amount", "threshold_amount", "valid_from", "valid_to", "created_at", "updated_at", "version");
        assertThat(columns.get(0)).containsEntry("COLUMN_TYPE", "bigint").containsEntry("EXTRA", "auto_increment");
        assertThat(columns.get(1)).containsEntry("COLUMN_TYPE", "varchar(100)")
                .containsEntry("COLLATION_NAME", "utf8mb4_0900_ai_ci");
        assertThat(columns.get(2)).containsEntry("COLUMN_TYPE", "varchar(20)").containsEntry("IS_NULLABLE", "NO")
                .containsEntry("COLUMN_DEFAULT", "DRAFT").containsEntry("COLLATION_NAME", "utf8mb4_0900_bin");
        for (int i : new int[]{3, 4}) {
            assertThat(columns.get(i)).containsEntry("COLUMN_TYPE", "bigint").containsEntry("IS_NULLABLE", "YES")
                    .containsEntry("COLUMN_DEFAULT", null);
        }
        for (int i : new int[]{5, 6, 7, 8}) {
            assertThat(columns.get(i)).containsEntry("COLUMN_TYPE", "datetime(6)")
                    .containsEntry("IS_NULLABLE", i < 7 ? "YES" : "NO");
            assertThat(((Number) columns.get(i).get("DATETIME_PRECISION")).intValue()).isEqualTo(6);
            assertThat(columns.get(i).get("COLUMN_DEFAULT")).isEqualTo(i < 7 ? null : "CURRENT_TIMESTAMP(6)");
            assertThat(columns.get(i).get("EXTRA").toString().toLowerCase()).doesNotContain("on update");
        }
        assertThat(columns.get(9)).containsEntry("COLUMN_TYPE", "bigint").containsEntry("IS_NULLABLE", "NO")
                .containsEntry("COLUMN_DEFAULT", "0");
        assertThat(jdbcTemplate.queryForList("""
                SELECT CONSTRAINT_NAME FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='coupon_template' AND CONSTRAINT_TYPE='CHECK'
                """, String.class)).containsExactlyInAnyOrder("chk_coupon_status", "chk_coupon_discount",
                "chk_coupon_threshold", "chk_coupon_amount_order", "chk_coupon_validity",
                "chk_coupon_published_complete", "chk_coupon_version");
        try (var connection = flyway("test").getConfiguration().getDataSource().getConnection();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("SELECT version,type,success FROM flyway_schema_history ORDER BY installed_rank")) {
            for (String version : List.of("1", "2")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo(version);
                if (version.equals("1")) {
                    assertThat(rows.getString(2)).isIn("SQL", "BASELINE");
                } else {
                    assertThat(rows.getString(2)).isEqualTo("SQL");
                }
                assertThat(rows.getInt(3)).isEqualTo(1);
            }
            assertThat(rows.next()).isFalse();
        }
        assertThat(jdbcTemplate.queryForList("SHOW INDEX FROM coupon_template")).hasSize(1);
    }

    static Stream<Arguments> invalidRows() {
        String complete = "status,discount_amount,threshold_amount,valid_from,valid_to";
        String rules = ",100,200,'2030-01-01','2030-01-02'";
        return Stream.of(
                Arguments.of(complete, "'INVALID'" + rules, "chk_coupon_status"),
                Arguments.of(complete, "'draft'" + rules, "chk_coupon_status"),
                Arguments.of(complete, "'Draft'" + rules, "chk_coupon_status"),
                Arguments.of(complete, "'DRAFT '" + rules, "chk_coupon_status"),
                Arguments.of(complete, "' DRAFT'" + rules, "chk_coupon_status"),
                Arguments.of(complete, "''" + rules, "chk_coupon_status"),
                Arguments.of("status", "NULL", "Column 'status' cannot be null"),
                Arguments.of("discount_amount", "0", "chk_coupon_discount"),
                Arguments.of("discount_amount", "-1", "chk_coupon_discount"),
                Arguments.of("threshold_amount", "0", "chk_coupon_threshold"),
                Arguments.of("threshold_amount", "-1", "chk_coupon_threshold"),
                Arguments.of("discount_amount,threshold_amount", "200,100", "chk_coupon_amount_order"),
                Arguments.of("valid_from,valid_to", "'2030-01-02','2030-01-01'", "chk_coupon_validity"),
                Arguments.of("valid_from,valid_to", "'2030-01-01','2030-01-01'", "chk_coupon_validity"),
                Arguments.of("status", "'ONLINE'", "chk_coupon_published_complete"),
                Arguments.of("status", "'OFFLINE'", "chk_coupon_published_complete"),
                Arguments.of("status,discount_amount,threshold_amount,valid_from", "'ONLINE',100,200,'2030-01-01'", "chk_coupon_published_complete"),
                Arguments.of("status,discount_amount,threshold_amount,valid_to", "'OFFLINE',100,200,'2030-01-02'", "chk_coupon_published_complete"),
                Arguments.of("status,threshold_amount,valid_from,valid_to", "'ONLINE',200,'2030-01-01','2030-01-02'", "chk_coupon_published_complete"),
                Arguments.of("status,discount_amount,valid_from,valid_to", "'OFFLINE',100,'2030-01-01','2030-01-02'", "chk_coupon_published_complete"),
                Arguments.of("version", "-1", "chk_coupon_version"),
                Arguments.of("version", "NULL", "Column 'version' cannot be null"),
                Arguments.of("created_at", "NULL", "Column 'created_at' cannot be null"),
                Arguments.of("updated_at", "NULL", "Column 'updated_at' cannot be null"));
    }

    @ParameterizedTest
    @MethodSource("invalidRows")
    void databaseRejectsInvalidRows(String columns, String values, String expectedConstraint) {
        long before = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coupon_template", Long.class);
        // All SQL fragments are fixed test fixtures, not user input.
        var failure = assertThrows(DataAccessException.class, () -> jdbcTemplate.update("INSERT INTO coupon_template (name," + columns
                + ") VALUES ('constraint-case'," + values + ")"));
        boolean notNull = expectedConstraint.startsWith("Column ");
        assertSqlFailure("constraint:" + expectedConstraint, failure, notNull ? 1048 : 3819,
                notNull ? "23000" : "HY000", expectedConstraint);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coupon_template", Long.class)).isEqualTo(before);
    }

    @Test
    void nameOnlyAndPartialDraftsRemainLegalAndDefaultsUseUtc() {
        LocalDateTime before = jdbcTemplate.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class);
        long id = insert("INSERT INTO coupon_template (name) VALUES ('name-only')");
        var row = jdbcTemplate.queryForMap("SELECT * FROM coupon_template WHERE id=?", id);
        assertThat(row).containsEntry("status", "DRAFT").containsEntry("version", 0L);
        for (String field : List.of("discount_amount", "threshold_amount", "valid_from", "valid_to")) {
            assertThat(row.get(field)).isNull();
        }
        LocalDateTime created = jdbcTemplate.queryForObject("SELECT created_at FROM coupon_template WHERE id=?",
                LocalDateTime.class, id);
        assertThat(created).isBetween(before, jdbcTemplate.queryForObject("SELECT UTC_TIMESTAMP(6)", LocalDateTime.class));
        assertThat(jdbcTemplate.queryForObject("SELECT created_at=updated_at FROM coupon_template WHERE id=?",
                Boolean.class, id)).isTrue();
        insert("INSERT INTO coupon_template (name,discount_amount) VALUES ('partial-draft',100)");
        insert("INSERT INTO coupon_template (name,valid_from) VALUES ('partial-validity','2030-01-01')");
        for (String state : List.of("ONLINE", "OFFLINE")) {
            insert("INSERT INTO coupon_template (name,status,discount_amount,threshold_amount,valid_from,valid_to) "
                    + "VALUES ('complete','" + state + "',100,100,'2020-01-01','2020-01-02')");
        }
    }

    @Test
    void microsecondsSurviveJdbcRoundTripAndSessionIsExplicitUtc() throws Exception {
        assertThat(jdbcTemplate.queryForObject("SELECT @@session.time_zone", String.class)).isEqualTo("+00:00");
        long id = insert("INSERT INTO coupon_template(name,valid_from,valid_to) "
                + "VALUES ('microseconds','2030-01-01 01:02:03.123456','2030-01-01 01:02:03.123457')");
        assertThat(jdbcTemplate.queryForObject("SELECT valid_from FROM coupon_template WHERE id=?", LocalDateTime.class, id))
                .isEqualTo(LocalDateTime.of(2030, 1, 1, 1, 2, 3, 123456000));
        try (var c = flyway("test").getConfiguration().getDataSource().getConnection();
                var s = c.createStatement(); var r = s.executeQuery("SELECT @@session.time_zone")) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo("+00:00");
        }
        try (var c = DriverManager.getConnection(url("dev"), "marketing_benefit_app", env("APP_DB_PASSWORD"));
                var s = c.createStatement(); var r = s.executeQuery("SELECT @@session.time_zone")) {
            assertThat(r.next()).isTrue();
            assertThat(r.getString(1)).isEqualTo("+00:00");
        }
    }

    @Test
    void businessCannotExecuteDdlOrModifyHistory() {
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM coupon_template", Long.class)).isNotNegative();
        System.out.println("SQL_POSITIVE role=test-business own-table SELECT succeeded");
        assertSqlFailure("test-business:CREATE", assertThrows(DataAccessException.class,
                () -> jdbcTemplate.execute("CREATE TABLE forbidden_probe(id BIGINT)")), 1142, "42000", "CREATE command denied");
        assertSqlFailure("test-business:history", assertThrows(DataAccessException.class,
                () -> jdbcTemplate.update("UPDATE flyway_schema_history SET description=description WHERE 1=0")),
                1142, "42000", "UPDATE command denied");
        assertSqlFailure("test-business:cross-schema", assertThrows(DataAccessException.class,
                () -> jdbcTemplate.queryForList("SELECT id FROM marketing_benefit.coupon_template LIMIT 0")),
                1142, "42000", "SELECT command denied");
    }

    @Test
    void bothMigrationAccountsCannotReadOtherSchema() throws Exception {
        for (String environment : List.of("dev", "test")) {
            try (var c = flyway(environment).getConfiguration().getDataSource().getConnection(); var s = c.createStatement()) {
                IsolatedDatabaseTestGuard.requireIsolated(c);
                try (var own = s.executeQuery("SELECT COUNT(*) FROM coupon_template")) {
                    assertThat(own.next()).isTrue();
                    assertThat(own.getLong(1)).isNotNegative();
                    System.out.println("SQL_POSITIVE role=" + environment + "-migrator own-table SELECT succeeded");
                }
                String other = environment.equals("dev") ? "marketing_benefit_test" : "marketing_benefit";
                assertSqlFailure(environment + "-migrator:cross-schema", assertThrows(SQLException.class,
                        () -> s.executeQuery("SELECT id FROM " + other + ".coupon_template LIMIT 0")),
                        1142, "42000", "SELECT command denied");
            }
        }
    }

    @Test
    void developmentBusinessHasOnlyOriginalTablePrivilegesAndCannotReadTest() throws Exception {
        try (var connection = DriverManager.getConnection(url("dev"), "marketing_benefit_app", env("APP_DB_PASSWORD"));
                var statement = connection.createStatement()) {
            IsolatedDatabaseTestGuard.requireIsolated(connection);
            try (var own = statement.executeQuery("SELECT COUNT(*) FROM coupon_template")) {
                assertThat(own.next()).isTrue();
                assertThat(own.getLong(1)).isNotNegative();
                System.out.println("SQL_POSITIVE role=dev-business own-table SELECT succeeded");
            }
            for (String sql : List.of("CREATE TABLE forbidden_probe(id BIGINT)",
                    "UPDATE flyway_schema_history SET description=description WHERE 1=0",
                    "SELECT id FROM marketing_benefit_test.coupon_template LIMIT 0")) {
                String verb = sql.substring(0, sql.indexOf(' '));
                assertSqlFailure("dev-business:" + verb, assertThrows(SQLException.class, () -> statement.execute(sql)),
                        1142, "42000", verb + " command denied");
            }
            try (var grants = statement.executeQuery("SHOW GRANTS FOR CURRENT_USER")) {
                assertThat(grants.next()).isTrue();
                assertThat(grants.getString(1)).contains("GRANT USAGE ON *.*");
                assertThat(grants.next()).isTrue();
                assertThat(grants.getString(1)).contains("GRANT SELECT, INSERT ON `marketing_benefit`.`coupon_template`");
                assertThat(grants.next()).isFalse();
            }
        }
    }

    @Test
    void migrationAccountIdentityAndUnsafeSettingsAreRejected() {
        var target = MigrationGuard.Target.forEnvironment("test");
        Flyway original = flyway("test");
        assertThatThrownBy(() -> MigrationGuard.check(Flyway.configure().configuration(original.getConfiguration())
                .dataSource(url("test"), target.businessUser(), env("TEST_DB_PASSWORD")).load(), target,
                business("test"), env("DB_SERVER_UUID"), "migrate", true)).isInstanceOf(IllegalStateException.class);
        for (Flyway unsafe : List.of(
                Flyway.configure().configuration(original.getConfiguration()).baselineOnMigrate(true).load(),
                Flyway.configure().configuration(original.getConfiguration()).validateOnMigrate(false).load(),
                Flyway.configure().configuration(original.getConfiguration()).cleanDisabled(false).load())) {
            assertThatThrownBy(() -> MigrationGuard.check(unsafe, target, business("test"), env("DB_SERVER_UUID"),
                    "migrate", true)).isInstanceOf(IllegalStateException.class).hasMessageContaining("Unsafe Flyway settings");
        }
    }

    @Test
    void wrongTargetsAccountsCredentialsAndMissingUuidFailBeforeMigration() throws Exception {
        Flyway test = flyway("test");
        var target = MigrationGuard.Target.forEnvironment("test");
        var business = business("test");
        String history = historyFingerprint(test);
        assertThatThrownBy(() -> MigrationGuard.check(flyway("dev"), target, business, env("DB_SERVER_UUID"), "migrate", true))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> MigrationGuard.check(test, target, business("dev"), env("DB_SERVER_UUID"), "migrate", true))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> MigrationGuard.check(test, target, business, "00000000-0000-0000-0000-000000000000", "migrate", true))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> MigrationGuard.check(test, target, business, null, "migrate", true))
                .isInstanceOf(IllegalStateException.class);
        assertSqlFailure("business:wrong-credentials", assertThrows(SQLException.class, () -> MigrationGuard.check(test, target,
                new MigrationGuard.BusinessConnection(url("test"), target.businessUser(), "wrong-password"),
                env("DB_SERVER_UUID"), "migrate", true)), 1045, "28000", "Access denied");
        assertSqlFailure("migration:wrong-credentials", assertThrows(SQLException.class, () -> MigrationGuard.check(Flyway.configure().configuration(test.getConfiguration())
                .dataSource(url("test"), target.migrationUser(), "wrong-password").load(), target, business,
                env("DB_SERVER_UUID"), "migrate", true)), 1045, "28000", "Access denied");
        assertThat(historyFingerprint(test)).isEqualTo(history);
    }

    @Test
    void springTestProfileCannotMigrateDevelopmentEvenWhenBothConnectionsAreOverridden() throws Exception {
        String history = historyFingerprint(flyway("dev"));
        SpringApplication application = new SpringApplication(com.example.marketingbenefit.MarketingBenefitServiceApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        assertThatThrownBy(() -> {
            try (var ignored = application.run("--spring.profiles.active=test", "--spring.main.banner-mode=off",
                    "--spring.datasource.url=" + url("dev"), "--spring.datasource.username=marketing_benefit_app",
                    "--spring.datasource.password=" + env("APP_DB_PASSWORD"), "--spring.flyway.url=" + url("dev"),
                    "--spring.flyway.user=marketing_benefit_migrator", "--spring.flyway.password=" + env("APP_MIGRATION_PASSWORD"))) {
                throw new AssertionError("Wrong target unexpectedly started");
            }
        }).hasRootCauseMessage("Migration guard rejected: Business account differs from fixed environment policy");
        assertThat(historyFingerprint(flyway("dev"))).isEqualTo(history);
    }

    @Test
    void actualHikariConnectionOverrideIsCheckedBeforeMigration() throws Exception {
        String history = historyFingerprint(flyway("test"));
        SpringApplication application = new SpringApplication(com.example.marketingbenefit.MarketingBenefitServiceApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        assertThatThrownBy(() -> {
            try (var ignored = application.run("--spring.profiles.active=test", "--spring.main.banner-mode=off",
                    "--spring.datasource.hikari.jdbc-url=" + url("dev"),
                    "--spring.datasource.hikari.username=marketing_benefit_app",
                    "--spring.datasource.hikari.password=" + env("APP_DB_PASSWORD"))) {
                throw new AssertionError("Wrong actual business connection unexpectedly started");
            }
        }).hasRootCauseMessage("Migration guard rejected: Unexpected schema or connection parameters");
        assertThat(historyFingerprint(flyway("test"))).isEqualTo(history);
    }

    @Test
    void checksumMismatchFailsValidationUsingTemporaryCopiesOnly() throws Exception {
        Flyway test = flyway("test");
        MigrationGuard.check(test, MigrationGuard.Target.forEnvironment("test"), business("test"),
                env("DB_SERVER_UUID"), "validate", true);
        for (String name : List.of("V1__create_coupon_template.sql", "V2__extend_coupon_template.sql")) {
            Files.copy(Path.of("src/main/resources/db/migration", name), temporaryScripts.resolve(name));
        }
        Files.writeString(temporaryScripts.resolve("V2__extend_coupon_template.sql"),
                Files.readString(temporaryScripts.resolve("V2__extend_coupon_template.sql"))
                        .replace("version >= 0", "version >= 1"));
        String history = historyFingerprint(test);
        assertThatThrownBy(() -> Flyway.configure().configuration(test.getConfiguration())
                .locations("filesystem:" + temporaryScripts.toAbsolutePath()).load().validate())
                .isInstanceOf(FlywayValidateException.class).hasMessageContaining("checksum mismatch");
        assertThat(historyFingerprint(test)).isEqualTo(history);
    }

    private long insert(String sql) {
        // JdbcTemplate does not pin consecutive statements to a connection: use generated keys.
        var key = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbcTemplate.update(c -> c.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS), key);
        return track(key.getKey().longValue());
    }

    @Test
    void activeProbesRejectTheOriginalContainerBeforeAnyProbeSql() throws Exception {
        var wrong = new java.util.HashMap<>(System.getenv());
        wrong.put("ISOLATED_CONTAINER_NAME", "marketing-benefit-service-mysql");
        try (var connection = actualBusinessDataSource.getConnection()) {
            assertThatThrownBy(() -> IsolatedDatabaseTestGuard.requireIsolated(connection, wrong))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Active probes require a labeled isolated verification container");
        }
    }

    private static void assertSqlFailure(String label, Throwable failure, int code, String state, String message) {
        Throwable cause = failure;
        while (cause != null && !(cause instanceof SQLException)) cause = cause.getCause();
        assertThat(cause).as("Underlying SQLException for %s", label).isInstanceOf(SQLException.class);
        SQLException sql = (SQLException) cause;
        assertThat(sql.getErrorCode()).as(label).isEqualTo(code);
        assertThat(sql.getSQLState()).as(label).isEqualTo(state);
        assertThat(sql.getMessage()).as(label).contains(message);
        System.out.printf("SQL_REJECTION case=%s code=%d state=%s reason=%s%n", label,
                sql.getErrorCode(), sql.getSQLState(), sql.getMessage());
    }

    static String env(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException("Missing isolated test configuration: " + name);
        return value;
    }

    static String url(String environment) {
        return "jdbc:mysql://" + env("MYSQL_HOST") + ":" + env("MYSQL_PORT") + "/"
                + MigrationGuard.Target.forEnvironment(environment).schema() + "?" + MigrationGuard.UTC_QUERY;
    }

    static Flyway flyway(String environment) {
        var target = MigrationGuard.Target.forEnvironment(environment);
        String prefix = environment.equals("dev") ? "APP" : "TEST";
        return Flyway.configure().dataSource(url(environment), target.migrationUser(), env(prefix + "_MIGRATION_PASSWORD"))
                .locations("classpath:db/migration").baselineVersion("1").baselineOnMigrate(false)
                .validateOnMigrate(true).cleanDisabled(true).createSchemas(false).load();
    }

    static MigrationGuard.BusinessConnection business(String environment) {
        return new MigrationGuard.BusinessConnection(url(environment),
                MigrationGuard.Target.forEnvironment(environment).businessUser(),
                env(environment.equals("dev") ? "APP_DB_PASSWORD" : "TEST_DB_PASSWORD"));
    }

    private static String historyFingerprint(Flyway flyway) throws Exception {
        try (var c = flyway.getConfiguration().getDataSource().getConnection(); var s = c.createStatement();
                var r = s.executeQuery("SELECT GROUP_CONCAT(CONCAT_WS(':',installed_rank,version,checksum,success) "
                        + "ORDER BY installed_rank) FROM flyway_schema_history")) {
            r.next();
            return r.getString(1);
        }
    }
}
