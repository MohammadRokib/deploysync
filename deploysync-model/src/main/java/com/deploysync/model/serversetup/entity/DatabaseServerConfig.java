package com.deploysync.model.serversetup.entity;

/**
 * Configuration for an Oracle / Database Server (e.g. user@host:port/serviceName).
 */
public record DatabaseServerConfig(
        ServerCredentials connection,
        String serviceName) implements ServerBlockConfig {

    public DatabaseServerConfig {
        connection = connection != null ? connection : ServerCredentials.empty();
        serviceName = normalize(serviceName);
    }

    public static DatabaseServerConfig empty() {
        return new DatabaseServerConfig(ServerCredentials.empty(), "");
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
        String port = connection.port().isBlank() ? "1521" : connection.port();
        String service = serviceName.isBlank() ? "<service>" : serviceName;
        return user + "@" + host + ":" + port + "/" + service;
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
