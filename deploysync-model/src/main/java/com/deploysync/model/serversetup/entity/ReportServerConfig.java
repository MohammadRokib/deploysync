package com.deploysync.model.serversetup.entity;

/**
 * Configuration for a Report Server.
 */
public record ReportServerConfig(
        ServerCredentials connection,
        String reportPath) implements ServerBlockConfig {

    public ReportServerConfig {
        connection = connection != null ? connection : ServerCredentials.empty();
        reportPath = normalize(reportPath);
    }

    public static ReportServerConfig empty() {
        return new ReportServerConfig(ServerCredentials.empty(), "");
    }

    @Override
    public boolean hasAnyValue() {
        return connection.hasAnyValue() || !reportPath.isBlank();
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
