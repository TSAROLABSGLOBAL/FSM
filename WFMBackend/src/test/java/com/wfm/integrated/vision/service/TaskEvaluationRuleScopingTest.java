package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TaskEvaluationRuleScopingTest {

    private static final ValidationRuleDto IMG_QUALITY = rule(
            "T3_IMG_QUALITY", "photo", null, "opencv");
    private static final ValidationRuleDto OCR_SERIAL = rule(
            "T3_OCR_SERIAL", "photo", 1, "ocr");
    private static final ValidationRuleDto INV_SERIAL = rule(
            "T3_INV_SERIAL_MATCH", "task", 1, "inventory");
    private static final ValidationRuleDto MOUNT = rule(
            "T3_MOUNT_DEVICE_DETECTED", "photo", 2, "vision");
    private static final ValidationRuleDto GPS = rule(
            "META_GPS_GEOFENCE", "photo", null, "metadata");
    private static final ValidationRuleDto CROSS = rule(
            "T3_CROSS_SERIAL_ACTIVATION", "task", null, "cross_evidence");

    @Test
    void applicableRulesForPhoto_slot1_excludesGlobalsAndOtherSlots() {
        var photo = photo(1, "ONT_SERIAL_LABEL");
        List<ValidationRuleDto> all = List.of(IMG_QUALITY, OCR_SERIAL, INV_SERIAL, MOUNT, GPS, CROSS);

        List<ValidationRuleDto> scoped = TaskEvaluationService.applicableRulesForPhotoForTest(all, photo);

        assertThat(scoped)
                .extracting(ValidationRuleDto::ruleId)
                .containsExactly("T3_IMG_QUALITY", "T3_OCR_SERIAL", "T3_INV_SERIAL_MATCH", "META_GPS_GEOFENCE");
    }

    @Test
    void applicableRulesForPhoto_slot2_onlyMountAndImageQuality() {
        var photo = photo(2, "ONT_MOUNTED");
        List<ValidationRuleDto> all = List.of(IMG_QUALITY, OCR_SERIAL, INV_SERIAL, MOUNT, GPS);

        List<ValidationRuleDto> scoped = TaskEvaluationService.applicableRulesForPhotoForTest(all, photo);

        assertThat(scoped)
                .extracting(ValidationRuleDto::ruleId)
                .containsExactly("T3_IMG_QUALITY", "T3_MOUNT_DEVICE_DETECTED", "META_GPS_GEOFENCE");
    }

    private static ValidationRuleDto rule(String id, String scope, Integer slot, String engine) {
        return new ValidationRuleDto(
                id, id, scope, engine, false, true, slot, null, null, null, Map.of(), null, null);
    }

    private static com.wfm.integrated.vision.domain.TaskPhoto photo(int slot, String type) {
        var photo = new com.wfm.integrated.vision.domain.TaskPhoto();
        photo.setCaptureStep(slot);
        photo.setPhotoType(type);
        return photo;
    }
}
