package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;
import java.util.Map;

public class ExpressionRuleEngine implements RuleEngine {

    private final EngineType engineType;
    private final ExpressionEvaluator expressionEvaluator;

    public ExpressionRuleEngine(EngineType engineType, ExpressionEvaluator expressionEvaluator) {
        this.engineType = engineType;
        this.expressionEvaluator = expressionEvaluator;
    }

    @Override
    public EngineType type() {
        return engineType;
    }

    @Override
    public RuleResult evaluate(ValidationRuleDto rule, RuleEvaluationContext context) {
        boolean expressionPass = expressionEvaluator.evaluate(rule.expression(), context);
        String severity = rule.severity() != null ? rule.severity() : "ERROR";
        Double confidence = extractConfidence(rule, context);
        String passMessage = decisionMessage(rule, "pass", rule.name() + " passed.");
        String failMessage = rule.resolvedFailMessage();
        String warningMessage = decisionMessage(rule, "warning", rule.name() + " passed with low confidence.");

        if (!expressionPass) {
            String expected = null;
            String actual = null;
            if (isEqualsExpression(rule.expression())) {
                expected = expressionEvaluator.describeOperand(rule.expression().get("right"), context);
                actual = expressionEvaluator.describeOperand(rule.expression().get("left"), context);
            }
            return RuleResult.fail(rule, expected, actual, failMessage, severity, failMessage);
        }

        Double minimumConfidence = rule.minimumConfidence();
        if (minimumConfidence != null
                && confidence != null
                && confidence < minimumConfidence) {
            return RuleResult.supervisorReview(rule, confidence, warningMessage);
        }

        return RuleResult.pass(rule, severity, confidence, passMessage);
    }

    private static String decisionMessage(ValidationRuleDto rule, String key, String fallback) {
        Map<String, String> messages = rule.decisionMessages();
        if (messages == null || messages.isEmpty()) {
            return fallback;
        }
        String message = messages.get(key);
        return message != null && !message.isBlank() ? message : fallback;
    }

    private static boolean isEqualsExpression(Map<String, Object> expression) {
        return expression != null && "EQUALS".equalsIgnoreCase(String.valueOf(expression.get("operator")));
    }

    private static Double extractConfidence(ValidationRuleDto rule, RuleEvaluationContext context) {
        Double fromCurrent = asConfidence(context.currentSlotEvidence().get("confidence"));
        if (fromCurrent != null) {
            return fromCurrent;
        }
        if (rule.photoSlot() != null) {
            return asConfidence(
                    context.evidenceBySlot().getOrDefault(rule.photoSlot(), Map.of()).get("confidence"));
        }
        return null;
    }

    private static Double asConfidence(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value == null) {
            return null;
        }
        try {
            return Double.parseDouble(value.toString());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
