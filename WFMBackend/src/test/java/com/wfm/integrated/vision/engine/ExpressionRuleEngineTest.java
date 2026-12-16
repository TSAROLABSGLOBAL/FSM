package com.wfm.integrated.vision.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExpressionRuleEngineTest {

    @Mock
    private ExpressionEvaluator expressionEvaluator;

    private ExpressionRuleEngine engine;

    @BeforeEach
    void setUp() {
        engine = new ExpressionRuleEngine(EngineType.VISION, expressionEvaluator);
    }

    @Test
    void evaluate_expressionPass_highConfidence_returnsPassWithMessage() {
        ValidationRuleDto rule = mountRule(0.90, decisionMessages());
        RuleEvaluationContext context = contextWithConfidence(0.97);
        when(expressionEvaluator.evaluate(rule.expression(), context)).thenReturn(true);

        RuleResult result = engine.evaluate(rule, context);

        assertThat(result.pass()).isTrue();
        assertThat(result.outcome()).isEqualTo(RuleOutcome.PASS);
        assertThat(result.confidence()).isEqualTo(0.97);
        assertThat(result.decisionMessage()).isEqualTo("ONT detected successfully.");
    }

    @Test
    void evaluate_expressionPass_lowConfidence_returnsSupervisorReview() {
        ValidationRuleDto rule = mountRule(0.90, decisionMessages());
        RuleEvaluationContext context = contextWithConfidence(0.68);
        when(expressionEvaluator.evaluate(rule.expression(), context)).thenReturn(true);

        RuleResult result = engine.evaluate(rule, context);

        assertThat(result.pass()).isFalse();
        assertThat(result.outcome()).isEqualTo(RuleOutcome.SUPERVISOR_REVIEW);
        assertThat(result.isBlockingFailure()).isFalse();
        assertThat(result.decisionMessage()).isEqualTo("ONT detected with low confidence.");
    }

    @Test
    void evaluate_expressionFail_returnsFailWithDecisionMessage() {
        ValidationRuleDto rule = mountRule(0.90, decisionMessages());
        RuleEvaluationContext context = contextWithConfidence(0.97);
        when(expressionEvaluator.evaluate(rule.expression(), context)).thenReturn(false);
        when(expressionEvaluator.describeOperand(rule.expression().get("right"), context)).thenReturn("true");
        when(expressionEvaluator.describeOperand(rule.expression().get("left"), context)).thenReturn("false");

        RuleResult result = engine.evaluate(rule, context);

        assertThat(result.outcome()).isEqualTo(RuleOutcome.FAIL);
        assertThat(result.isBlockingFailure()).isTrue();
        assertThat(result.decisionMessage()).isEqualTo("ONT could not be detected.");
    }

    @Test
    void evaluate_expressionFail_prefersFailMessageOverDecisionMessages() {
        ValidationRuleDto rule = new ValidationRuleDto(
                "T3_INV_SERIAL_MATCH",
                "OCR serial matches UIM assigned device",
                "task",
                "inventory",
                false,
                true,
                1,
                "ONT_SERIAL_LABEL",
                "ERROR",
                "Serial does not match UIM device 4-1650008 (expected 41444)",
                Map.of(
                        "operator", "EQUALS",
                        "left", "evidence.bySlot.1.serialNumber",
                        "right", "inventory.assignedResources[0].serialNumber"),
                null,
                Map.of(
                        "pass", "Serial matched inventory.",
                        "fail", "Serial mismatch."));
        RuleEvaluationContext context = contextWithConfidence(0.97);
        when(expressionEvaluator.evaluate(rule.expression(), context)).thenReturn(false);
        when(expressionEvaluator.describeOperand(rule.expression().get("right"), context)).thenReturn("41444");
        when(expressionEvaluator.describeOperand(rule.expression().get("left"), context)).thenReturn("99999");

        RuleResult result = engine.evaluate(rule, context);

        assertThat(result.decisionMessage())
                .isEqualTo("Serial does not match UIM device 4-1650008 (expected 41444)");
        assertThat(result.message()).isEqualTo(result.decisionMessage());
    }

    private static ValidationRuleDto mountRule(double minimumConfidence, Map<String, String> messages) {
        return new ValidationRuleDto(
                "T3_MOUNT_DEVICE_DETECTED",
                "ONT device detected as mounted",
                "photo",
                "vision",
                true,
                true,
                2,
                "ONT_MOUNTED",
                "ERROR",
                null,
                Map.of(
                        "operator", "EQUALS",
                        "left", "evidence.deviceDetected",
                        "right", true),
                minimumConfidence,
                messages);
    }

    private static Map<String, String> decisionMessages() {
        return Map.of(
                "pass", "ONT detected successfully.",
                "fail", "ONT could not be detected.",
                "warning", "ONT detected with low confidence.");
    }

    private static RuleEvaluationContext contextWithConfidence(double confidence) {
        return new RuleEvaluationContext(
                "task-1",
                "feasibility-step-3",
                null,
                Map.of(),
                List.of(),
                Map.of(2, Map.of("deviceDetected", true, "confidence", confidence)),
                Map.of(),
                2,
                "photo-1");
    }
}
