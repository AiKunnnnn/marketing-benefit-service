package com.example.marketingbenefit.migration;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Active denial probes are fixtures, never a T02-C permission-audit procedure. */
final class IsolatedDatabaseTestGuard {
    private IsolatedDatabaseTestGuard() { }

    static void requireIsolated(Connection connection) throws Exception {
        requireIsolated(connection, System.getenv());
    }

    static void requireIsolated(Connection connection, Map<String, String> environment) throws Exception {
        String name = environment.getOrDefault("ISOLATED_CONTAINER_NAME", "");
        String id = environment.getOrDefault("ISOLATED_CONTAINER_ID", "");
        String token = environment.getOrDefault("ISOLATED_CONTAINER_TOKEN", "");
        require(name.startsWith("marketing-benefit-t02b-") && id.matches("[0-9a-f]{64}")
                && token.matches("[0-9a-f]{12}"), "Active probes require a labeled isolated verification container");
        String template = "{\"id\":{{json .Id}},\"running\":{{json .State.Running}},"
                + "\"labels\":{{json .Config.Labels}},\"ports\":{{json .HostConfig.PortBindings}},"
                + "\"mounts\":{{json .Mounts}}}";
        Process inspect = new ProcessBuilder("docker", "inspect", "--format", template, name).start();
        if (!inspect.waitFor(10, TimeUnit.SECONDS)) {
            inspect.destroyForcibly();
            throw new IllegalStateException("Isolated container inspection timed out");
        }
        require(inspect.exitValue() == 0, "Cannot confirm isolated container ownership");
        var item = new ObjectMapper().readTree(new String(inspect.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        require(id.equals(item.path("id").asText()) && item.path("running").asBoolean()
                && token.equals(item.path("labels").path("marketing-benefit.verification").asText()),
                "Isolated container identity/label mismatch");
        var bindings = item.path("ports").path("3306/tcp");
        require(bindings.size() == 1 && "127.0.0.1".equals(bindings.get(0).path("HostIp").asText()),
                "Isolated port must bind to loopback");
        int port = Integer.parseInt(bindings.get(0).path("HostPort").asText());
        require(port != 13306, "Original database port is forbidden for active probes");
        boolean ownedVolume = false;
        for (var mount : item.path("mounts")) {
            if ("/var/lib/mysql".equals(mount.path("Destination").asText())) {
                ownedVolume = (name + "-data").equals(mount.path("Name").asText());
            }
        }
        require(ownedVolume, "Isolated data volume identity mismatch");
        String url = connection.getMetaData().getURL();
        require(url.startsWith("jdbc:mysql://"), "Expected MySQL connection");
        URI endpoint = URI.create(url.substring(5));
        require("127.0.0.1".equals(endpoint.getHost()) && endpoint.getPort() == port,
                "Actual JDBC endpoint differs from the owned isolated container");
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(
                "SELECT @@server_uuid,VERSION(),DATABASE()")) {
            require(rows.next() && rows.getString(1).equals(environment.get("DB_SERVER_UUID"))
                    && "8.4.11".equals(rows.getString(2))
                    && java.util.List.of("marketing_benefit", "marketing_benefit_test").contains(rows.getString(3)),
                    "Actual server UUID/version/schema differs from isolated verification target");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
