package com.deploysync.model.weblogic.dto;

import java.util.List;

/**
 * Result of querying WebLogic domain configuration for .ear deployments and target servers.
 */
public record WeblogicMetadataResult(
        boolean success,
        String message,
        List<WeblogicDeploymentInfo> deployments,
        List<String> targetServers) {

    public WeblogicMetadataResult {
        message = message != null ? message : "";
        deployments = deployments != null ? List.copyOf(deployments) : List.of();
        targetServers = targetServers != null ? List.copyOf(targetServers) : List.of();
    }

    public static WeblogicMetadataResult failure(String message) {
        return new WeblogicMetadataResult(false, message, List.of(), List.of());
    }
}
