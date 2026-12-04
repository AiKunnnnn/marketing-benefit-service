package com.example.marketingbenefit.migration;

import java.util.Map;

import org.flywaydb.core.Flyway;

/** Explicit operations only; never attached to Maven compile/test/package. */
public final class MigrationCli {
    private MigrationCli() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !java.util.List.of("baseline", "migrate", "validate").contains(args[1])) {
            throw new IllegalArgumentException("Usage: migrate.sh dev|test baseline|migrate|validate");
        }
        var target = MigrationGuard.Target.forEnvironment(args[0]);
        Map<String, String> env = System.getenv();
        String host = required(env, "MYSQL_HOST");
        String port = required(env, "MYSQL_PORT");
        if (!host.matches("[A-Za-z0-9.-]+") || !port.matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Invalid endpoint");
        }
        String url = "jdbc:mysql://" + host + ":" + port + "/" + target.schema() + "?" + MigrationGuard.UTC_QUERY;
        String prefix = "test".equals(args[0]) ? "TEST" : "APP";
        var business = new MigrationGuard.BusinessConnection(url, target.businessUser(), required(env, prefix + "_DB_PASSWORD"));
        Flyway flyway = Flyway.configure().dataSource(url, target.migrationUser(), required(env, prefix + "_MIGRATION_PASSWORD"))
                .locations("classpath:db/migration").baselineVersion("1").baselineOnMigrate(false)
                .cleanDisabled(true).validateOnMigrate(true).createSchemas(false).load();
        MigrationGuard.check(flyway, target, business, required(env, "DB_SERVER_UUID"), args[1], false);
        switch (args[1]) {
            case "baseline" -> flyway.baseline();
            case "migrate" -> flyway.migrate();
            case "validate" -> flyway.validate();
            default -> throw new IllegalArgumentException("Unsupported operation");
        }
        System.out.println("Guarded " + args[1] + " completed for " + target.schema());
    }

    private static String required(Map<String, String> env, String name) {
        String value = env.get(name);
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Missing environment variable " + name);
        return value;
    }
}
