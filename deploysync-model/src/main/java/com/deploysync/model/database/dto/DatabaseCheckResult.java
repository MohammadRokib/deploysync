package com.deploysync.model.database.dto;

/**
 * Result of testing connectivity to a database server.
 */
public record DatabaseCheckResult(boolean success, String message) {

    public DatabaseCheckResult {
        message = message != null ? message : "";
    }

    public static DatabaseCheckResult ok(String message) {
        return new DatabaseCheckResult(true, message);
    }

    public static DatabaseCheckResult failure(String message) {
        return new DatabaseCheckResult(false, message);
    }
}
