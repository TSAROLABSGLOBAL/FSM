package com.wfm.integrated.vision.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecisionMessageResolverTest {

    @Test
    void resolve_pass_returnsPrimaryDecisionMessage() {
        List<RuleResult> results = List.of(
                RuleResult.pass(rule("T3_IMG_QUALITY"), "ERROR", null, "Image quality passed."),
                RuleResult.pass(
                        rule("T3_MOUNT_DEVICE_DETECTED"),
                        "ERROR",
                        0.97,
                        "ONT detected successfully."));

        assertThat(DecisionMessageResolver.resolve(results)).isEqualTo("ONT detected successfully.");
    }

    @Test
    void resolve_fail_returnsFailMessageWithoutExpectedDetectedSuffix() {
        List<RuleResult> results = List.of(
                RuleResult.fail(
                        rule("T3_INV_SERIAL_MATCH"),
                        "41444",
                        "41222",
                        "Serial does not match UIM device 4-1650008 (expected 41444)",
                        "ERROR",
                        "Serial does not match UIM device 4-1650008 (expected 41444)"));

        assertThat(DecisionMessageResolver.resolve(results))
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
    }

    @Test
    void resolve_supervisorReview_returnsWarningMessage() {
        List<RuleResult> results = List.of(
                RuleResult.supervisorReview(
                        rule("T3_MOUNT_DEVICE_DETECTED"), 0.68, "ONT detected with low confidence."));

        assertThat(DecisionMessageResolver.resolve(results)).isEqualTo("ONT detected with low confidence.");
    }

    private static ValidationRuleDto rule(String id) {
        return new ValidationRuleDto(
                id, id, "photo", "vision", true, true, 2, "ONT_MOUNTED", "ERROR", null, Map.of(), 0.9, Map.of());
    }
}
