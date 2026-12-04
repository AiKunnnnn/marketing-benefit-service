package com.example.marketingbenefit.migration;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration(proxyBeanMethods = false)
public class FlywaySafetyConfiguration {
    @Bean
    FlywayMigrationStrategy guardedMigration(DataSourceProperties business, javax.sql.DataSource dataSource,
                                             Environment environment) {
        // Policy comes from the active profile, never from actual JDBC schema/user settings.
        var target = MigrationGuard.Target.forEnvironment(environment.acceptsProfiles(Profiles.of("test")) ? "test" : "dev");
        return flyway -> {
            try {
                MigrationGuard.check(flyway, target,
                        new MigrationGuard.BusinessConnection(business.determineUrl(), business.determineUsername(),
                                business.determinePassword()),
                        environment.getRequiredProperty("migration.expected-server-uuid"), "migrate", true, dataSource);
                flyway.migrate();
            } catch (java.sql.SQLException e) {
                throw new IllegalStateException("Migration preflight connection failed; no migration executed", e);
            }
        };
    }
}
