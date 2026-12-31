package com.wfm.integrated.seed;

import java.util.Locale;

/** Seed catalogue selected by {@code wfm.seed.dataset}. */
public enum SeedDataset {
    ALL("All"),
    TELECOM("Telecom");

    private final String configValue;

    SeedDataset(String configValue) {
        this.configValue = configValue;
    }

    public String configValue() {
        return configValue;
    }

    public static SeedDataset parse(String value) {
        if (value == null || value.isBlank()) {
            return ALL;
        }
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "all" -> ALL;
            case "telecom" -> TELECOM;
            default ->
                    throw new IllegalArgumentException(
                            "wfm.seed.dataset must be All or Telecom, got: " + value);
        };
    }
}
