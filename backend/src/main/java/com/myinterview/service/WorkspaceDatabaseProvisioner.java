package com.myinterview.service;

import com.myinterview.config.WorkspaceProperties;
import com.myinterview.security.SecretCryptoService;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.UUID;

@Service
public class WorkspaceDatabaseProvisioner {
    private final WorkspaceProperties properties;
    private final SecretCryptoService crypto;

    public WorkspaceDatabaseProvisioner(WorkspaceProperties properties, SecretCryptoService crypto) {
        this.properties = properties;
        this.crypto = crypto;
    }

    public ProvisionedDatabase provision(String workspaceId) {
        if (!properties.isProvisioningEnabled()) {
            return new ProvisionedDatabase("", properties.getDatabaseHost(), properties.getDatabasePort(),
                    "", "", "DISABLED", null);
        }
        if (properties.getAdminUrl().isBlank() || properties.getAdminUsername().isBlank()
                || properties.getAdminPassword().isBlank()) {
            throw new IllegalStateException("workspace database admin credentials are not configured");
        }
        String compactId = workspaceId.replace("-", "");
        String databaseName = safeIdentifier(properties.getDatabasePrefix() + compactId.substring(0, Math.min(24, compactId.length())));
        String username = safeIdentifier("ws_" + compactId.substring(0, Math.min(24, compactId.length())));
        String password = UUID.randomUUID().toString().replace("-", "") + "A9!";
        try (Connection connection = DriverManager.getConnection(properties.getAdminUrl(),
                properties.getAdminUsername(), properties.getAdminPassword())) {
            execute(connection, "CREATE DATABASE IF NOT EXISTS `" + databaseName + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            execute(connection, "CREATE USER IF NOT EXISTS '" + username + "'@'%' IDENTIFIED BY '" + password + "'");
            execute(connection, "ALTER USER '" + username + "'@'%' IDENTIFIED BY '" + password + "'");
            execute(connection, "GRANT ALL PRIVILEGES ON `" + databaseName + "`.* TO '" + username + "'@'%'");
            execute(connection, "FLUSH PRIVILEGES");
        } catch (Exception ex) {
            throw new IllegalStateException("workspace database provisioning failed", ex);
        }

        String jdbcUrl = "jdbc:mysql://" + properties.getDatabaseHost() + ":" + properties.getDatabasePort()
                + "/" + databaseName + "?useSSL=false&serverTimezone=UTC";
        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password)) {
            String schema = new ClassPathResource("workspace-schema.sql").getContentAsString(StandardCharsets.UTF_8);
            for (String statement : schema.split(";")) {
                if (!statement.isBlank()) execute(connection, statement);
            }
            try (var statement = connection.prepareStatement(
                    "insert into workspace_meta (workspace_id, schema_version) values (?, '1') on duplicate key update schema_version = values(schema_version)")) {
                statement.setString(1, workspaceId);
                statement.executeUpdate();
            }
            return new ProvisionedDatabase(databaseName, properties.getDatabaseHost(), properties.getDatabasePort(),
                    username, crypto.encrypt(password), "READY", "1");
        } catch (Exception ex) {
            throw new IllegalStateException("workspace schema initialization failed", ex);
        }
    }

    private void execute(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement()) { statement.execute(sql); }
    }

    private String safeIdentifier(String value) {
        if (!value.matches("[A-Za-z0-9_]+")) throw new IllegalArgumentException("invalid generated database identifier");
        return value;
    }

    public record ProvisionedDatabase(String databaseName, String host, int port, String username,
                                      String passwordCiphertext, String status, String schemaVersion) {}
}
