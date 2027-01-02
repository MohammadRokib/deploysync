package com.deploysync.model.serversetup.entity;

import com.deploysync.model.database.dto.DatabaseType;

/**
 * Configuration for a Database Server (defaulting to Oracle: user@host:port/serviceName).
 */
public record DatabaseServerConfig(
        DatabaseType type,
        ServerCredentials connection,
        String serviceName) implements ServerBlockConfig {

    public DatabaseServerConfig {
        type = type != null ? type : DatabaseType.ORACLE;
        connection = connection != null ? connection : ServerCredentials.empty();
        serviceName = normalize(serviceName);
    }

    public static DatabaseServerConfig empty() {
        return new DatabaseServerConfig(DatabaseType.ORACLE, ServerCredentials.empty(), "");
    }

    @Override
    public boolean hasAnyValue() {
        return connection.hasAnyValue() || !serviceName.isBlank();
    }

    /**
     * Returns a display-safe descriptor without exposing the password.
     */
    public String maskedDescriptor() {
        if (!hasAnyValue()) {
            return "";
        }
        String user = connection.username().isBlank() ? "<user>" : connection.username();
        String host = connection.host().isBlank() ? "<host>" : connection.host();
        String port = connection.port().isBlank() ? String.valueOf(type.defaultPort()) : connection.port();
        String service = serviceName.isBlank() ? "<service>" : serviceName;
        return user + "@" + host + ":" + port + "/" + service;
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
