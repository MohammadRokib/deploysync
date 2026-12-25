package com.deploysync.model.reportserver.dto;

/**
 * Represents a directory node in the BI Publisher report server catalog tree.
 */
public record ReportCatalogFolder(
        String path,
        String name) {

    public ReportCatalogFolder {
        path = path != null ? path.trim() : "";
        name = name != null ? name.trim() : "";
    }

    @Override
    public String toString() {
        return name.isEmpty() ? path : name;
    }
}
