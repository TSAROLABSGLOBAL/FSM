package com.wfm.integrated.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pluggable document store. Default {@code provider=local} keeps existing disk uploads.
 * Nomenclature validation applies when attaching planning documents.
 *
 * <p>For local demos of SharePoint, set {@code provider=sharepoint} and {@code
 * sharepoint.local-path} to a folder on disk (files are stored there; browse via {@code
 * /api/v1/planning-docs/...}).
 */
@ConfigurationProperties(prefix = "wfm.integration.documents")
public record DocumentIntegrationProperties(
        @DefaultValue("local") String provider,
        /** Root for {@code provider=local} byte storage (defaults to tmpdir when blank). */
        String localPath,
        @DefaultValue Nomenclature nomenclature,
        @DefaultValue SharePoint sharepoint) {

    public record Nomenclature(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("{workOrderId}_{taskId}_{docType}_v{n}_approved") String pattern) {}

    public record SharePoint(
            String baseUrl,
            String sitePath,
            String driveId,
            @DefaultValue("/sharepoint/documents") String notifyPath,
            /** When set, planning docs are written under this folder (SharePoint stand-in). */
            String localPath) {}

    public boolean isSharePoint() {
        return provider != null && "sharepoint".equalsIgnoreCase(provider.trim());
    }

    public boolean isLocal() {
        return provider == null
                || provider.isBlank()
                || "local".equalsIgnoreCase(provider.trim());
    }
}
