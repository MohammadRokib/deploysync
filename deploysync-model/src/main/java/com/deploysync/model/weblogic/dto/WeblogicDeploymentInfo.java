package com.deploysync.model.weblogic.dto;

import java.util.List;

/**
 * Metadata for a deployed application discovered from WebLogic {@code domainConfig/appDeployments}.
 */
public record WeblogicDeploymentInfo(
        String name,
        String applicationName,
        String moduleType,
        String masterFilePath,
        List<String> targets) {

    public WeblogicDeploymentInfo {
        name = name != null ? name.trim() : "";
        applicationName = applicationName != null ? applicationName.trim() : "";
        moduleType = moduleType != null ? moduleType.trim() : "";
        masterFilePath = masterFilePath != null ? masterFilePath.trim() : "";
        targets = targets != null ? List.copyOf(targets) : List.of();
    }
}
