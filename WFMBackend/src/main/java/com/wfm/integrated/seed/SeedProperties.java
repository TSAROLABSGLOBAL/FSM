package com.wfm.integrated.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.seed")
public record SeedProperties(
        boolean force,
        boolean skipIfPopulated,
        String technicianPassword,
        String credentialsCsvPath,
        boolean runOnStartup,
        String dataset) {

    public SeedProperties {
        if (technicianPassword == null || technicianPassword.isBlank()) {
            technicianPassword = "tech123";
        }
        if (credentialsCsvPath == null || credentialsCsvPath.isBlank()) {
            credentialsCsvPath = "docs/seeded-technician-credentials.csv";
        }
        dataset = SeedDataset.parse(dataset).configValue();
    }

    public SeedDataset resolvedDataset() {
        return SeedDataset.parse(dataset);
    }

    public boolean telecomDataset() {
        return resolvedDataset() == SeedDataset.TELECOM;
    }
}
