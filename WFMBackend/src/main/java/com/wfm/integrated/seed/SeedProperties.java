package com.wfm.integrated.seed;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.seed")
public record SeedProperties(
        boolean force,
        boolean skipIfPopulated,
        String technicianPassword,
        String credentialsCsvPath,
        boolean runOnStartup) {

    public SeedProperties {
        if (technicianPassword == null || technicianPassword.isBlank()) {
            technicianPassword = "tech123";
        }
        if (credentialsCsvPath == null || credentialsCsvPath.isBlank()) {
            credentialsCsvPath = "docs/seeded-technician-credentials.csv";
        }
    }
}
