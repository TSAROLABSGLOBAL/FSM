package com.wfm.integrated.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SchedulingScoringTest {

    @Test
    void haversineKm_knownDistance() {
        double km = SchedulingScoring.haversineKm(37.7749, -122.4194, 34.0522, -118.2437);
        assertThat(km).isBetween(500.0, 600.0);
    }

    @Test
    void skillMatchScore_allRequired() {
        assertThat(SchedulingScoring.skillMatchScore(List.of("Fiber", "Install"), List.of("fiber")))
                .isEqualTo(100.0);
    }

    @Test
    void skillMatchScore_partialMatch() {
        assertThat(SchedulingScoring.skillMatchScore(List.of("fiber", "install"), List.of("Fiber", "Install", "Test")))
                .isCloseTo(33.3, org.assertj.core.data.Offset.offset(0.2));
    }

    @Test
    void isAvailableInWindow_noOverlap_returnsTrue() {
        List<Map<String, Object>> calendar =
                List.of(Map.of(
                        "start", "2026-06-13T14:00:00Z",
                        "end", "2026-06-13T15:00:00Z"));
        assertThat(
                        SchedulingScoring.isAvailableInWindow(
                                calendar, "2026-06-13T10:00:00Z", "2026-06-13T12:00:00Z", 60, 15))
                .isTrue();
    }

    @Test
    void isAvailableInWindow_overlap_returnsFalse() {
        List<Map<String, Object>> calendar =
                List.of(Map.of(
                        "start", "2026-06-13T10:00:00Z",
                        "end", "2026-06-13T11:30:00Z"));
        assertThat(
                        SchedulingScoring.isAvailableInWindow(
                                calendar, "2026-06-13T10:00:00Z", "2026-06-13T12:00:00Z", 60, 15))
                .isFalse();
    }

    @Test
    void calculateScore_returnsComponents() {
        Map<String, Object> tech =
                Map.of(
                        "skills", List.of("Fiber"),
                        "location", Map.of("lat", 37.77, "lon", -122.42),
                        "currentUtilizationPct", 0.2);
        Map<String, Object> appt = Map.of("lat", 37.78, "lon", -122.40);
        SchedulingScoring.ScoreResult result =
                SchedulingScoring.calculateScore(tech, appt, List.of("fiber"), null, 40.0);
        assertThat(result.finalScore()).isGreaterThan(0);
        assertThat(result.etaMinutes()).isGreaterThanOrEqualTo(5);
    }
}
