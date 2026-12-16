package com.wfm.integrated.vision.engine;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Picks one human-readable line from rule decisionMessages (pass / fail / warning). */
public final class DecisionMessageResolver {

    private DecisionMessageResolver() {}

    public static String resolve(List<RuleResult> results) {
        Optional<RuleResult> blockingFail =
                results.stream().filter(RuleResult::isBlockingFailure).findFirst();
        if (blockingFail.isPresent()) {
            return formatFailure(blockingFail.get());
        }

        Optional<RuleResult> review = results.stream()
                .filter(result -> result.outcome() == RuleOutcome.SUPERVISOR_REVIEW)
                .findFirst();
        if (review.isPresent()) {
            String message = review.get().decisionMessage();
            return message != null ? message : "Validation needs supervisor review.";
        }

        return results.stream()
                .filter(RuleResult::pass)
                .filter(result -> result.decisionMessage() != null)
                .filter(result -> !isAuxiliaryRule(result.ruleId()))
                .map(RuleResult::decisionMessage)
                .filter(Objects::nonNull)
                .findFirst()
                .orElseGet(() -> results.stream()
                        .filter(RuleResult::pass)
                        .map(RuleResult::decisionMessage)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse("Validation passed."));
    }

    private static String formatFailure(RuleResult result) {
        String message = result.decisionMessage() != null ? result.decisionMessage() : result.message();
        if (message == null || message.isBlank()) {
            return result.ruleName() != null ? result.ruleName() + " failed." : "Validation failed.";
        }
        return message;
    }

    private static boolean isAuxiliaryRule(String ruleId) {
        if (ruleId == null) {
            return false;
        }
        return ruleId.contains("IMG_QUALITY")
                || ruleId.contains("OCR_SERIAL_READABLE")
                || ruleId.contains("METER_SCREEN_READABLE");
    }
}
