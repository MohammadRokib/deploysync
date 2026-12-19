package com.deploysync.model.serversetup.entity;

/**
 * Complete server setup for a named environment (Application, Report, and Database servers).
 */
public record EnvironmentSetup(
        String name,
        ApplicationServerConfig applicationServer,
        ReportServerConfig reportServer,
        DatabaseServerConfig databaseServer) {

    public EnvironmentSetup {
        name = name != null ? name.trim() : "";
        applicationServer = applicationServer != null ? applicationServer : ApplicationServerConfig.empty();
        reportServer = reportServer != null ? reportServer : ReportServerConfig.empty();
        databaseServer = databaseServer != null ? databaseServer : DatabaseServerConfig.empty();
    }

    public static EnvironmentSetup empty(String name) {
        return new EnvironmentSetup(
                name,
                ApplicationServerConfig.empty(),
                ReportServerConfig.empty(),
                DatabaseServerConfig.empty()
        );
    }

    public int configuredServerCount() {
        int count = 0;
        if (applicationServer.hasAnyValue()) count++;
        if (reportServer.hasAnyValue()) count++;
        if (databaseServer.hasAnyValue()) count++;
        return count;
    }
}
