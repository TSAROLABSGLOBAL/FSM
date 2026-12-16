package com.wfm.integrated.scheduler.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Port of availability tests in wfmUnified/tests/unit/test_scheduler_core.py */
class AvailabilityCheckerTest {

    private AvailabilityChecker checker;

    @BeforeEach
    void setUp() {
        checker = new AvailabilityChecker();
    }

    @Test
    void isAvailable_weekdayBusinessHours() {
        Map<String, Object> analyst =
                Map.of("status", "active", "current_job_count", 0, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isTrue();
    }

    @Test
    void isAvailable_weekend_returnsFalse() {
        Map<String, Object> analyst =
                Map.of("status", "active", "current_job_count", 0, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-01T10:00:00Z");
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isFalse();
    }

    @Test
    void isAvailable_atCapacity_returnsFalse() {
        Map<String, Object> analyst =
                Map.of("status", "active", "current_job_count", 5, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isFalse();
    }

    @Test
    void isAvailable_overlappingScheduleEntry_returnsFalse() {
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);
        Map<String, Object> block = Map.of(
                "start", start.minusSeconds(600).toString(),
                "end", start.plusSeconds(1800).toString());
        Map<String, Object> analyst = Map.of(
                "status", "active",
                "current_job_count", 0,
                "max_concurrent_jobs", 5,
                "schedule", List.of(block));

        assertThat(checker.isAvailable(analyst, start, end)).isFalse();
    }

    @Test
    void isAvailable_adjacentScheduleEntry_notAConflict() {
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);
        // Entry ends exactly when the window starts — not a conflict
        Map<String, Object> block = Map.of(
                "start", start.minusSeconds(3600).toString(),
                "end", start.toString());
        Map<String, Object> analyst = Map.of(
                "status", "active",
                "current_job_count", 0,
                "max_concurrent_jobs", 5,
                "schedule", List.of(block));

        assertThat(checker.isAvailable(analyst, start, end)).isTrue();
    }

    @Test
    void isAvailable_missingScheduleKey_noConflict() {
        Map<String, Object> analyst =
                Map.of("status", "active", "current_job_count", 0, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isTrue();
    }

    @Test
    void isAvailable_inactiveStatus_returnsFalse() {
        Map<String, Object> analyst =
                Map.of("status", "inactive", "current_job_count", 0, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-02T10:00:00Z");
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isFalse();
    }

    @Test
    void isAvailable_outsideWorkingHours_returnsFalse() {
        Map<String, Object> analyst =
                Map.of("status", "active", "current_job_count", 0, "max_concurrent_jobs", 5);
        Instant start = Instant.parse("2023-01-02T07:00:00Z"); // 7am UTC, before 9am
        Instant end = start.plusSeconds(3600);

        assertThat(checker.isAvailable(analyst, start, end)).isFalse();
    }
}
