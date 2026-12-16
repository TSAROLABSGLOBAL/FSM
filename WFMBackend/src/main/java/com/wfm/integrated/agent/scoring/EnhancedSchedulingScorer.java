package com.wfm.integrated.agent.scoring;

import com.wfm.integrated.scheduling.service.SchedulingScoring;
import java.util.List;
import java.util.Map;

/** Extends heuristic scoring with SLA/priority weighting for agent recommendations. */
public final class EnhancedSchedulingScorer {

    private EnhancedSchedulingScorer() {}

    public record EnhancedScoreResult(
            SchedulingScoring.ScoreResult base,
            double slaScore,
            double finalScore,
            List<String> factors) {}

    public static EnhancedScoreResult calculate(
            Map<String, Object> tech,
            Map<String, Object> apptLocation,
            List<String> requiredSkills,
            Map<String, Double> weights,
            double avgSpeedKmh,
            String slaPriority) {
        SchedulingScoring.ScoreResult base =
                SchedulingScoring.calculateScore(tech, apptLocation, requiredSkills, weights, avgSpeedKmh);
        double slaVal = slaScore(slaPriority);
        double wSla = 0.1;
        double adjusted =
                base.finalScore() * (1.0 - wSla) + slaVal * wSla;
        double rounded = Math.round(adjusted * 10) / 10.0;
        List<String> factors = List.of("skill", "travel", "workload", "sla");
        return new EnhancedScoreResult(base, slaVal, rounded, factors);
    }

    static double slaScore(String priority) {
        if (priority == null || priority.isBlank()) {
            return 70.0;
        }
        return switch (priority.toLowerCase()) {
            case "critical", "emergency" -> 100.0;
            case "high" -> 85.0;
            case "medium" -> 70.0;
            case "low" -> 55.0;
            default -> 70.0;
        };
    }

    public static double confidenceFromScore(double finalScore) {
        return Math.max(0.0, Math.min(1.0, finalScore / 100.0));
    }

    public static String buildRationale(
            String technicianName, EnhancedScoreResult result, int etaMinutes) {
        return String.format(
                "%s: skill match %.0f%%, travel score %.0f (ETA ~%d min), workload %.0f, SLA factor %.0f.",
                technicianName != null ? technicianName : "Technician",
                result.base().skillMatch(),
                result.base().travelScore(),
                etaMinutes,
                result.base().workloadScore(),
                result.slaScore());
    }
}
