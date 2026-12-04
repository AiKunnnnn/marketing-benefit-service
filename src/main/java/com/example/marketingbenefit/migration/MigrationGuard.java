package com.example.marketingbenefit.migration;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.flywaydb.core.Flyway;

/** Read-only checks, always completed before Flyway may write anything. */
public final class MigrationGuard {
    public static final String UTC_QUERY = "connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
            + "&useSSL=false&allowPublicKeyRetrieval=true";

    private MigrationGuard() {
    }

    public record Target(String schema, String businessUser, String migrationUser) {
        public static Target forEnvironment(String environment) {
            return switch (environment) {
                case "dev" -> new Target("marketing_benefit", "marketing_benefit_app", "marketing_benefit_migrator");
                case "test" ->
                        new Target("marketing_benefit_test", "marketing_benefit_test", "marketing_benefit_test_migrator");
                default -> throw new IllegalArgumentException("Expected explicit dev or test environment");
            };
        }
    }

    public record BusinessConnection(String url, String user, String password) {
    }

    public static void check(Flyway flyway, Target target, BusinessConnection business,
                             String expectedServerUuid, String operation, boolean requireBusinessSchema) throws SQLException {
        check(flyway, target, business, expectedServerUuid, operation, requireBusinessSchema, null);
    }

    public static void check(Flyway flyway, Target target, BusinessConnection business,
                             String expectedServerUuid, String operation, boolean requireBusinessSchema,
                             javax.sql.DataSource actualBusinessDataSource) throws SQLException {
        require(List.of("baseline", "migrate", "validate").contains(operation), "Unsupported operation");
        require(expectedServerUuid != null && expectedServerUuid.matches("[0-9a-fA-F-]{36}"),
                "Missing independently confirmed server UUID");
        require(business.password() != null && !business.password().isBlank(), "Missing business credentials");
        require(target.businessUser().equals(business.user()), "Business account differs from fixed environment policy");
        var config = flyway.getConfiguration();
        require(!config.isBaselineOnMigrate() && config.isCleanDisabled() && config.isValidateOnMigrate()
                        && !config.isCreateSchemas() && "1".equals(config.getBaselineVersion().getVersion()),
                "Unsafe Flyway settings");
        require("flyway_schema_history".equals(config.getTable()), "Unexpected history table");
        require(config.getSchemas().length == 0
                        || (config.getSchemas().length == 1 && target.schema().equals(config.getSchemas()[0])),
                "Unexpected Flyway schemas");
        require(config.getDefaultSchema() == null || target.schema().equals(config.getDefaultSchema()),
                "Unexpected default schema");
        require(config.getLocations().length == 1
                        && "classpath:db/migration".equals(config.getLocations()[0].getDescriptor()),
                "Only packaged migration scripts are allowed");

        URI businessUri = checkedUrl(business.url(), target.schema());
        try (Connection migration = config.getDataSource().getConnection()) {
            URI migrationUri = checkedUrl(migration.getMetaData().getURL(), target.schema());
            require(Objects.equals(migrationUri.getHost(), businessUri.getHost())
                    && migrationUri.getPort() == businessUri.getPort(), "Business/migration endpoints differ");
            checkIdentity(migration, target.schema(), target.migrationUser(), expectedServerUuid);
            // Before first migration, USAGE-only business users cannot select an empty schema.
            // Authenticate on the same endpoint without a default schema, then verify the real server/account.
            String businessUrl = requireBusinessSchema ? business.url()
                    : business.url().replace("/" + target.schema() + "?", "/?");
            try (Connection connection = actualBusinessDataSource == null
                    ? DriverManager.getConnection(businessUrl, business.user(), business.password())
                    : actualBusinessDataSource.getConnection()) {
                if (requireBusinessSchema) {
                    URI actualBusinessUri = checkedUrl(connection.getMetaData().getURL(), target.schema());
                    require(Objects.equals(actualBusinessUri.getHost(), migrationUri.getHost())
                            && actualBusinessUri.getPort() == migrationUri.getPort(), "Actual business/migration endpoints differ");
                }
                checkIdentity(connection, requireBusinessSchema ? target.schema() : null,
                        target.businessUser(), expectedServerUuid);
            }
            try (var statement = migration.prepareStatement("""
                    SELECT DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME
                    FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = ?
                    """)) {
                statement.setString(1, target.schema());
                try (var rows = statement.executeQuery()) {
                    require(rows.next() && "utf8mb4".equals(rows.getString(1))
                            && "utf8mb4_0900_ai_ci".equals(rows.getString(2)), "Unexpected schema defaults");
                }
            }
            List<String> tables = new ArrayList<>();
            try (var statement = migration.prepareStatement(
                    "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME")) {
                statement.setString(1, target.schema());
                try (var rows = statement.executeQuery()) {
                    while (rows.next()) tables.add(rows.getString(1));
                }
            }
            if ("baseline".equals(operation)) {
                require(tables.equals(List.of("coupon_template")), "Baseline requires only the legacy business table, no history");
                checkLegacySchema(migration);
            } else {
                require(tables.isEmpty() || tables.contains("flyway_schema_history"),
                        "Non-empty unbaselined schema; explicit reviewed baseline required");
            }
        }
    }

    private static URI checkedUrl(String url, String schema) {
        require(url != null && url.startsWith("jdbc:mysql://"), "Expected a single MySQL endpoint");
        URI uri = URI.create(url.substring(5));
        require(uri.getUserInfo() == null && uri.getHost() != null && uri.getPort() > 0
                && ("/" + schema).equals(uri.getPath()) && UTC_QUERY.equals(uri.getRawQuery())
                && uri.getFragment() == null, "Unexpected schema or connection parameters");
        return uri;
    }

    private static void checkIdentity(Connection connection, String schema, String user, String uuid) throws SQLException {
        try (var statement = connection.createStatement(); ResultSet rows = statement.executeQuery(
                "SELECT DATABASE(), CURRENT_USER(), @@server_uuid, @@session.time_zone, VERSION()")) {
            require(rows.next() && Objects.equals(schema, rows.getString(1))
                    && (user + "@%").equals(rows.getString(2)) && uuid.equalsIgnoreCase(rows.getString(3))
                    && ("+00:00".equals(rows.getString(4)) || "UTC".equals(rows.getString(4)))
                    && "8.4.11".equals(rows.getString(5)), "Actual database/account/server/version/UTC session mismatch");
        }
    }

    private static void checkLegacySchema(Connection connection) throws SQLException {
        String expected;
        try (var input = MigrationGuard.class.getResourceAsStream("/db/migration/V1__create_coupon_template.sql")) {
            require(input != null, "Packaged V1 is missing");
            expected = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read packaged V1", e);
        }
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SHOW CREATE TABLE coupon_template")) {
            require(rows.next() && normalize(expected).equals(normalize(rows.getString(2))), "Legacy structure differs from V1");
        }
    }

    private static String normalize(String ddl) {
        return ddl.replace("`", "").replace(";", "").replaceAll("(?i) AUTO_INCREMENT=\\d+", "")
                .replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Migration guard rejected: " + message);
    }
}
