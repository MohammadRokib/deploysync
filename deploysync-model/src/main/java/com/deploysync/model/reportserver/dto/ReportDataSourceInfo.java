package com.deploysync.model.reportserver.dto;

/**
 * Metadata for a configured BI Publisher data source, including its database host if available.
 */
public record ReportDataSourceInfo(
        String name,
        String host,
        String jdbcUrl) {

    public ReportDataSourceInfo {
        name = name != null ? name.trim() : "";
        host = host != null ? host.trim() : "";
        jdbcUrl = jdbcUrl != null ? jdbcUrl.trim() : "";
    }

    public String displayLabel() {
        return host.isEmpty() ? name : name + " (" + host + ")";
    }
}
