package com.deploysync.model.reportserver.dto;

import java.util.List;

/**
 * Result of querying a BI Publisher Report Server for data sources and top-level catalog folders.
 */
public record ReportServerMetadataResult(
        boolean success,
        String message,
        List<ReportDataSourceInfo> dataSources,
        List<ReportCatalogFolder> rootFolders) {

    public ReportServerMetadataResult {
        message = message != null ? message : "";
        dataSources = dataSources != null ? List.copyOf(dataSources) : List.of();
        rootFolders = rootFolders != null ? List.copyOf(rootFolders) : List.of();
    }

    public static ReportServerMetadataResult failure(String message) {
        return new ReportServerMetadataResult(false, message, List.of(), List.of());
    }
}
