package com.deploysync.model.database.service;

import com.deploysync.model.database.dto.DatabaseType;

import java.sql.SQLException;
import java.util.Properties;

/**
 * Oracle JDBC dialect using Easy Connect service-name URLs and ORA error mapping.
 */
final class OracleDialect implements DatabaseDialect {
    private static final String CONNECT_TIMEOUT_MS = "10000";
    private static final int MAX_ERROR_LENGTH = 220;

    @Override
    public DatabaseType type() {
        return DatabaseType.ORACLE;
    }

    @Override
    public String buildJdbcUrl(String host, int port, String serviceName) {
        return "jdbc:oracle:thin:@//" + host + ":" + port + "/" + serviceName;
    }

    @Override
    public Properties connectionProperties(String username, String password) {
        Properties props = new Properties();
        props.setProperty("user", username);
        props.setProperty("password", password != null ? password : "");
        props.setProperty("oracle.net.CONNECT_TIMEOUT", CONNECT_TIMEOUT_MS);
        props.setProperty("oracle.jdbc.ReadTimeout", CONNECT_TIMEOUT_MS);
        return props;
    }

    @Override
    public String summarizeError(SQLException e, String host, int port, String serviceName) {
        return switch (e.getErrorCode()) {
            case 1017 -> "ORA-01017: Invalid username or password.";
            case 12514 -> "ORA-12514: Service '" + serviceName + "' is not recognized by the listener.";
            case 12541 -> "ORA-12541: No listener at " + host + ":" + port + ".";
            case 12545 -> "ORA-12545: Host '" + host + "' could not be reached.";
            case 28000 -> "ORA-28000: Database account is locked.";
            default -> {
                String raw = e.getMessage();
                if (raw == null || raw.isBlank()) {
                    yield "Connection failed (SQLState " + e.getSQLState() + ").";
                }
                String singleLine = raw.replaceAll("\\s+", " ").trim();
                yield singleLine.length() > MAX_ERROR_LENGTH
                        ? singleLine.substring(0, MAX_ERROR_LENGTH) + "..."
                        : singleLine;
            }
        };
    }
}
