package com.wfm.integrated.vision.engine;

import com.wfm.integrated.vision.web.dto.DecisionPolicyDto;
import com.wfm.integrated.vision.web.dto.DecisionReportDto;
import java.util.ArrayList;
import java.util.List;

public final class DecisionPolicyEvaluator {

    private DecisionPolicyEvaluator() {}

    public record TaskDecision(
            boolean pass,
            boolean canComplete,
            boolean requiresSupervisorReview,
            int confidenceScore,
            String summary,
            DecisionReportDto report) {}

    public static TaskDecision evaluate(List<RuleResult> results, DecisionPolicyDto policy) {
        DecisionPolicyDto resolved = policy != null ? policy : defaultPolicy();
        DecisionReportDto report = buildReport(results);

        boolean blockingFail = results.stream().anyMatch(RuleResult::isBlockingFailure);
        boolean requiresSupervisorReview =
                results.stream().anyMatch(result -> result.outcome() == RuleOutcome.SUPERVISOR_REVIEW);
        int confidenceScore = aggregateConfidenceScore(results);

        boolean pass = !blockingFail && (!requiresSupervisorReview || resolved.resolvedAllowCompletionWithWarnings());
        boolean canComplete = pass;
        if ("ALL_BLOCKING_RULES_PASS".equalsIgnoreCase(resolved.resolvedTaskPassCondition())) {
            canComplete = !blockingFail && (resolved.resolvedAllowCompletionWithWarnings() || !requiresSupervisorReview);
        }

        if (blockingFail) {
            return new TaskDecision(
                    false,
                    false,
                    requiresSupervisorReview,
                    confidenceScore,
                    "Rejected — one or more blocking validation rules failed.",
                    report);
        }
        if (requiresSupervisorReview && !resolved.resolvedAllowCompletionWithWarnings()) {
            return new TaskDecision(
                    false,
                    false,
                    true,
                    confidenceScore,
                    "Supervisor review required — one or more checks have low AI confidence.",
                    report);
        }
        if (confidenceScore < resolved.resolvedSupervisorReviewThreshold()) {
            return new TaskDecision(
                    pass,
                    canComplete && resolved.resolvedAllowCompletionWithWarnings(),
                    true,
                    confidenceScore,
                    "Supervisor review recommended — aggregate confidence below threshold.",
                    report);
        }
        if (confidenceScore >= resolved.resolvedAutoApproveThreshold()) {
            return new TaskDecision(
                    true,
                    canComplete,
                    requiresSupervisorReview,
                    confidenceScore,
                    "Approved — all blocking rules passed with high confidence.",
                    report);
        }
        return new TaskDecision(
                pass,
                canComplete,
                requiresSupervisorReview,
                confidenceScore,
                pass
                        ? "Passed with warnings — review recommended before final approval."
                        : "Validation did not meet approval thresholds.",
                report);
    }

    public static DecisionReportDto buildReport(List<RuleResult> results) {
        List<String> approved = new ArrayList<>();
        List<String> rejected = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        for (RuleResult result : results) {
            String label = result.decisionMessage() != null ? result.decisionMessage() : result.ruleName();
            if (result.outcome() == RuleOutcome.SUPERVISOR_REVIEW
                    || result.outcome() == RuleOutcome.WARNING) {
                warnings.add("⚠ " + label);
                continue;
            }
            if (result.pass()) {
                approved.add("✓ " + label);
                continue;
            }
            if (result.isBlockingFailure()) {
                rejected.add("✗ " + label);
            }
        }

        return new DecisionReportDto(approved, rejected, warnings);
    }

    private static int aggregateConfidenceScore(List<RuleResult> results) {
        List<Double> confidences = results.stream()
                .map(RuleResult::confidence)
                .filter(value -> value != null && value > 0)
                .toList();
        if (confidences.isEmpty()) {
            long passed = results.stream().filter(RuleResult::pass).count();
            return results.isEmpty() ? 0 : (int) Math.round((passed * 100.0) / results.size());
        }
        double average = confidences.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        return (int) Math.round(average * 100.0);
    }

    private static DecisionPolicyDto defaultPolicy() {
        return new DecisionPolicyDto(95, 80, 0, true, "ALL_BLOCKING_RULES_PASS");
    }
}
