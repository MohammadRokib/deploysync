package com.deploysync.model.serversetup.entity;

/**
 * Common contract for server configuration records belonging to an environment.
 */
public sealed interface ServerBlockConfig
        permits ApplicationServerConfig, ReportServerConfig, DatabaseServerConfig {

    ServerCredentials connection();

    boolean hasAnyValue();
}
