package com.deploysync.model.serversetup.entity;

/**
 * Configuration for an Oracle BI Publisher Report Server.
 */
public record ReportServerConfig(
        ServerCredentials connection,
        String dataSource,
        String modelPath,
        String reportPath) implements ServerBlockConfig {

    public ReportServerConfig {
        connection = connection != null ? connection : ServerCredentials.empty();
        dataSource = normalize(dataSource);
        modelPath = normalize(modelPath);
        reportPath = normalize(reportPath);
    }

    public static ReportServerConfig empty() {
        return new ReportServerConfig(ServerCredentials.empty(), "", "", "");
    }

    @Override
    public boolean hasAnyValue() {
        return connection.hasAnyValue()
                || !dataSource.isBlank()
                || !modelPath.isBlank()
                || !reportPath.isBlank();
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
