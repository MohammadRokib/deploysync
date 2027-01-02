package com.deploysync.model.database.service;

import com.deploysync.model.database.dto.DatabaseType;

import java.sql.SQLException;
import java.util.Properties;

/**
 * Encapsulates vendor-specific JDBC URL construction, connection properties, and error mapping.
 */
interface DatabaseDialect {
    DatabaseType type();

    String buildJdbcUrl(String host, int port, String databaseOrServiceName);

    Properties connectionProperties(String username, String password);

    String summarizeError(SQLException exception, String host, int port, String databaseOrServiceName);
}
