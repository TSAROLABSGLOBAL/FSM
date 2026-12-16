package com.wfm.integrated.agent.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EnhancedSchedulingScorerTest {

    @Test
    void calculate_includesSlaWeight() {
        Map<String, Object> tech =
                Map.of(
                        "skills", List.of("fiber"),
                        "location", Map.of("lat", 41.9, "lon", -87.65),
                        "currentUtilizationPct", 0.2);
        Map<String, Object> loc = Map.of("lat", 41.95, "lon", -87.7);
        EnhancedSchedulingScorer.EnhancedScoreResult result =
                EnhancedSchedulingScorer.calculate(
                        tech, loc, List.of("fiber"), null, 40.0, "high");
        assertThat(result.finalScore()).isGreaterThan(0);
        assertThat(result.factors()).contains("sla");
    }

    @Test
    void confidenceFromScore_normalizes() {
        assertThat(EnhancedSchedulingScorer.confidenceFromScore(85.0)).isBetween(0.84, 0.86);
    }

    @Test
    void slaScore_tierMatrix() {
        assertThat(EnhancedSchedulingScorer.slaScore("critical")).isEqualTo(100.0);
        assertThat(EnhancedSchedulingScorer.slaScore("emergency")).isEqualTo(100.0);
        assertThat(EnhancedSchedulingScorer.slaScore("high")).isEqualTo(85.0);
        assertThat(EnhancedSchedulingScorer.slaScore("medium")).isEqualTo(70.0);
        assertThat(EnhancedSchedulingScorer.slaScore("low")).isEqualTo(55.0);
        assertThat(EnhancedSchedulingScorer.slaScore(null)).isEqualTo(70.0);
    }
}
