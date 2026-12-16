package com.wfm.integrated.seed;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SeedPropertiesTest {

    @Test
    void compactConstructor_appliesDefaultsForBlankStrings() {
        SeedProperties props = new SeedProperties(false, true, "  ", "  ", true);

        assertThat(props.technicianPassword()).isEqualTo("tech123");
        assertThat(props.credentialsCsvPath()).isEqualTo("docs/seeded-technician-credentials.csv");
    }

    @Test
    void compactConstructor_preservesExplicitValues() {
        SeedProperties props = new SeedProperties(true, false, "secret", "out/creds.csv", false);

        assertThat(props.force()).isTrue();
        assertThat(props.skipIfPopulated()).isFalse();
        assertThat(props.technicianPassword()).isEqualTo("secret");
        assertThat(props.credentialsCsvPath()).isEqualTo("out/creds.csv");
        assertThat(props.runOnStartup()).isFalse();
    }
}
