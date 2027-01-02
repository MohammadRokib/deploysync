package com.deploysync.model.serversetup.entity;

/**
 * Common connection credentials shared across Application, Report, and Database servers.
 */
public record ServerCredentials(
        String host,
        String port,
        String username,
        String password) {

    public ServerCredentials {
        host = normalize(host);
        port = normalize(port);
        username = normalize(username);
        password = password != null ? password : "";
    }

    public static ServerCredentials empty() {
        return new ServerCredentials("", "", "", "");
    }

    public boolean hasAnyValue() {
        return !host.isBlank() || !port.isBlank() || !username.isBlank() || !password.isBlank();
    }

    @Override
    public String toString() {
        return "ServerCredentials[host=" + host + ", port=" + port + ", username=" + username + ", password=***]";
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
