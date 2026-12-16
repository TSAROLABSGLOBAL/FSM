package com.wfm.integrated.vision.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class VisionPropertiesTest {

    @Test
    void construction_failsWhenPhotoDirUnsetOutsideDemo() {
        assertThatThrownBy(() -> new VisionProperties(false, "classpath:vision/", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WFM_VISION_PHOTO_DIR");
        assertThatThrownBy(() -> new VisionProperties(false, "classpath:vision/", "  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("WFM_VISION_PHOTO_DIR");
    }

    @Test
    void construction_allowsBlankPhotoDirInDemo() {
        VisionProperties properties = new VisionProperties(true, "classpath:vision/", null);

        assertThat(properties.demoMode()).isTrue();
        assertThat(properties.hasPhotoStorageDir()).isFalse();
    }

    @Test
    void construction_acceptsConfiguredDirOutsideDemo() {
        VisionProperties properties = new VisionProperties(false, "classpath:vision/", "/var/lib/wfm/vision-photos");

        assertThat(properties.hasPhotoStorageDir()).isTrue();
        assertThat(properties.photoStorageDir()).isEqualTo("/var/lib/wfm/vision-photos");
    }
}
