package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.ValidationRuleDto;

public record RuleResult(
        String ruleId,
        String ruleName,
        boolean pass,
        RuleOutcome outcome,
        String severity,
        Double confidence,
        String expectedValue,
        String actualValue,
        String message,
        String decisionMessage) {

    public static RuleResult pass(ValidationRuleDto rule, String severity, Double confidence, String decisionMessage) {
        return new RuleResult(
                rule.ruleId(),
                rule.name(),
                true,
                RuleOutcome.PASS,
                severity,
                confidence,
                null,
                null,
                null,
                decisionMessage);
    }

    public static RuleResult supervisorReview(
            ValidationRuleDto rule, Double confidence, String decisionMessage) {
        return new RuleResult(
                rule.ruleId(),
                rule.name(),
                false,
                RuleOutcome.SUPERVISOR_REVIEW,
                "WARNING",
                confidence,
                null,
                null,
                decisionMessage,
                decisionMessage);
    }

    public static RuleResult fail(
            ValidationRuleDto rule,
            String expected,
            String actual,
            String message,
            String severity,
            String decisionMessage) {
        return new RuleResult(
                rule.ruleId(),
                rule.name(),
                false,
                RuleOutcome.FAIL,
                severity,
                null,
                expected,
                actual,
                message,
                decisionMessage);
    }

    public boolean isBlockingFailure() {
        return outcome == RuleOutcome.FAIL;
    }
}
