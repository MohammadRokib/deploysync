package com.deploysync.model.database.dto;

/**
 * Supported database engines for server configuration and connectivity checks.
 */
public enum DatabaseType {
    ORACLE("Oracle", 1521, "Service Name", "e.g. orclpdb1");

    private final String displayName;
    private final int defaultPort;
    private final String databaseLabel;
    private final String databaseHint;

    DatabaseType(String displayName, int defaultPort, String databaseLabel, String databaseHint) {
        this.displayName = displayName;
        this.defaultPort = defaultPort;
        this.databaseLabel = databaseLabel;
        this.databaseHint = databaseHint;
    }

    public String displayName() {
        return displayName;
    }

    public int defaultPort() {
        return defaultPort;
    }

    public String databaseLabel() {
        return databaseLabel;
    }

    public String databaseHint() {
        return databaseHint;
    }

    @Override
    public String toString() {
        return displayName;
    }
}
