package com.deploysync.model.serversetup.entity;

/**
 * Configuration for a WebLogic / Java EE Application Server.
 */
public record ApplicationServerConfig(
        ServerCredentials connection,
        String applicationName,
        String targetServer,
        String masterFilePath) implements ServerBlockConfig {

    public ApplicationServerConfig {
        connection = connection != null ? connection : ServerCredentials.empty();
        applicationName = normalize(applicationName);
        targetServer = normalize(targetServer);
        masterFilePath = normalize(masterFilePath);
    }

    public static ApplicationServerConfig empty() {
        return new ApplicationServerConfig(ServerCredentials.empty(), "", "", "");
    }

    @Override
    public boolean hasAnyValue() {
        return connection.hasAnyValue()
                || !applicationName.isBlank()
                || !targetServer.isBlank()
                || !masterFilePath.isBlank();
    }

    private static String normalize(String value) {
        return value != null ? value.trim() : "";
    }
}
