package com.wfm.integrated.vision.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.vision.engine.DecisionPolicyEvaluator.TaskDecision;
import com.wfm.integrated.vision.web.dto.DecisionPolicyDto;
import com.wfm.integrated.vision.web.dto.DecisionReportDto;
import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecisionPolicyEvaluatorTest {

    private static final ValidationRuleDto GPS_RULE = new ValidationRuleDto(
            "META_GPS",
            "GPS within work area",
            "photo",
            "metadata",
            false,
            true,
            null,
            null,
            "ERROR",
            null,
            Map.of(),
            null,
            Map.of("pass", "GPS within work area."));

    private static final ValidationRuleDto SERIAL_RULE = new ValidationRuleDto(
            "T3_INV_SERIAL_MATCH",
            "Serial match",
            "task",
            "inventory",
            false,
            true,
            1,
            null,
            "ERROR",
            "Serial mismatch",
            Map.of(),
            null,
            Map.of("fail", "Serial mismatch"));

    @Test
    void evaluate_allPassed_buildsApprovedReport() {
        List<RuleResult> results = List.of(
                RuleResult.pass(GPS_RULE, "ERROR", null, "GPS within work area."),
                RuleResult.pass(
                        new ValidationRuleDto(
                                "T3_MOUNT",
                                "ONT detected",
                                "photo",
                                "vision",
                                true,
                                true,
                                2,
                                "ONT_MOUNTED",
                                "ERROR",
                                null,
                                Map.of(),
                                0.90,
                                Map.of("pass", "ONT detected successfully.")),
                        "ERROR",
                        0.97,
                        "ONT detected successfully."));

        TaskDecision decision = DecisionPolicyEvaluator.evaluate(results, defaultPolicy());

        assertThat(decision.pass()).isTrue();
        assertThat(decision.requiresSupervisorReview()).isFalse();
        assertThat(decision.report().approvedReasons())
                .containsExactly("✓ GPS within work area.", "✓ ONT detected successfully.");
        assertThat(decision.report().rejectedReasons()).isEmpty();
    }

    @Test
    void evaluate_lowConfidence_triggersSupervisorReview() {
        ValidationRuleDto mountRule = new ValidationRuleDto(
                "T3_MOUNT_DEVICE_DETECTED",
                "ONT device detected",
                "photo",
                "vision",
                true,
                true,
                2,
                "ONT_MOUNTED",
                "ERROR",
                null,
                Map.of(),
                0.90,
                Map.of(
                        "pass", "ONT detected successfully.",
                        "fail", "ONT could not be detected.",
                        "warning", "ONT detected with low confidence."));

        List<RuleResult> results = List.of(RuleResult.supervisorReview(mountRule, 0.68, "ONT detected with low confidence."));

        TaskDecision decision = DecisionPolicyEvaluator.evaluate(results, defaultPolicy());

        assertThat(decision.requiresSupervisorReview()).isTrue();
        assertThat(decision.pass()).isTrue();
        assertThat(decision.canComplete()).isTrue();
        assertThat(decision.report().warningReasons()).containsExactly("⚠ ONT detected with low confidence.");
    }

    @Test
    void evaluate_serialMismatch_buildsRejectedReportWithFailMessage() {
        List<RuleResult> results = List.of(
                RuleResult.fail(
                        SERIAL_RULE,
                        "41444",
                        "41222",
                        "Serial does not match UIM device 4-1650008 (expected 41444)",
                        "ERROR",
                        "Serial does not match UIM device 4-1650008 (expected 41444)"));

        TaskDecision decision = DecisionPolicyEvaluator.evaluate(results, defaultPolicy());

        assertThat(decision.pass()).isFalse();
        assertThat(decision.canComplete()).isFalse();
        DecisionReportDto report = decision.report();
        assertThat(report.rejectedReasons())
                .containsExactly("✗ Serial does not match UIM device 4-1650008 (expected 41444)");
    }

    private static DecisionPolicyDto defaultPolicy() {
        return new DecisionPolicyDto(95, 80, 0, true, "ALL_BLOCKING_RULES_PASS");
    }
}
