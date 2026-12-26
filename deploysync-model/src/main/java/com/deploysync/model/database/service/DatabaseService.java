package com.deploysync.model.database.service;

import com.deploysync.model.database.dto.DatabaseCheckResult;
import com.deploysync.model.database.dto.DatabaseType;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Properties;

/**
 * Tests JDBC connectivity for configured database servers using dialect implementations.
 */
@Service
public class DatabaseService {
    private static final int VALIDATION_TIMEOUT_SECONDS = 5;

    private final Map<DatabaseType, DatabaseDialect> dialects = new EnumMap<>(DatabaseType.class);

    public DatabaseService() {
        registerDialect(new OracleDialect());
    }

    /**
     * Attempts to open and validate a JDBC connection for the selected {@link DatabaseType}.
     */
    public DatabaseCheckResult checkConnection(DatabaseType type, String host, int port,
                                               String username, String password, String databaseOrServiceName) {
        DatabaseType resolvedType = type != null ? type : DatabaseType.ORACLE;
        DatabaseDialect dialect = dialects.get(resolvedType);
        if (dialect == null) {
            return DatabaseCheckResult.failure("Unsupported database type: " + resolvedType);
        }

        String cleanHost = host != null ? host.trim() : "";
        String cleanUser = username != null ? username.trim() : "";
        String cleanName = databaseOrServiceName != null ? databaseOrServiceName.trim() : "";

        if (cleanHost.isEmpty() || cleanUser.isEmpty() || cleanName.isEmpty()) {
            return DatabaseCheckResult.failure(
                    "Host, user, and " + resolvedType.databaseLabel().toLowerCase() + " are required.");
        }
        if (port < 1 || port > 65535) {
            return DatabaseCheckResult.failure("Database port must be between 1 and 65535.");
        }

        String jdbcUrl = dialect.buildJdbcUrl(cleanHost, port, cleanName);
        Properties props = dialect.connectionProperties(cleanUser, password);

        try (Connection connection = DriverManager.getConnection(jdbcUrl, props)) {
            if (connection.isValid(VALIDATION_TIMEOUT_SECONDS)) {
                return DatabaseCheckResult.ok("Connected");
            }
            return DatabaseCheckResult.failure("Connection opened, but validation failed.");
        } catch (SQLException e) {
            return DatabaseCheckResult.failure(dialect.summarizeError(e, cleanHost, port, cleanName));
        }
    }

    private void registerDialect(DatabaseDialect dialect) {
        dialects.put(dialect.type(), dialect);
    }
}
