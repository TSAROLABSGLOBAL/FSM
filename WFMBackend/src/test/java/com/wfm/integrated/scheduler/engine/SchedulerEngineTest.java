package com.wfm.integrated.scheduler.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Port of wfmUnified/tests/unit/test_scheduler_core.py */
class SchedulerEngineTest {

    private SchedulerEngine scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new SchedulerEngine();
    }

    @Test
    void roundRobinSchedule_picksLowestJobCount() {
        Map<String, Object> job = Map.of("id", "j1");
        List<Map<String, Object>> analysts =
                List.of(
                        analyst("a1", "A1", 5, 10, List.of()),
                        analyst("a2", "A2", 2, 10, List.of()));

        Map<String, Object> result = scheduler.scheduleJob(job, analysts, "round_robin");

        assertThat(result).isNotNull();
        assertThat(result.get("analyst_id")).isEqualTo("a2");
    }

    @Test
    void leastLoadedSchedule_picksLowestUtilization() {
        Map<String, Object> job = Map.of("id", "j1");
        List<Map<String, Object>> analysts =
                List.of(
                        analyst("a1", "A1", 50, 100, List.of()),
                        analyst("a2", "A2", 2, 10, List.of()));

        Map<String, Object> result = scheduler.scheduleJob(job, analysts, "least_loaded");

        assertThat(result).isNotNull();
        assertThat(result.get("analyst_id")).isEqualTo("a2");
    }

    @Test
    void skillBasedSchedule_picksBestSkillMatch() {
        Map<String, Object> job = Map.of("tasks", List.of("task1"));
        List<Map<String, Object>> analysts =
                List.of(
                        analyst("a1", "A1", 0, 10, List.of("data_analysis")),
                        analyst("a2", "A2", 0, 10, List.of()));

        Map<String, Object> result = scheduler.scheduleJob(job, analysts, "skill_based");

        assertThat(result).isNotNull();
        assertThat(result.get("analyst_id")).isEqualTo("a1");
    }

    @Test
    void priorityBasedSchedule_highUsesSkillLowUsesLeastLoaded() {
        Map<String, Object> jobHigh = Map.of("priority", "high", "tasks", List.of());
        Map<String, Object> jobLow = Map.of("priority", "low", "tasks", List.of());

        List<Map<String, Object>> analysts =
                List.of(
                        analyst("a1", "A1", 0, 10, List.of("data_analysis")),
                        analyst("a2", "A2", 0, 10, List.of()));

        Map<String, Object> resultHigh = scheduler.scheduleJob(jobHigh, analysts, "priority_based");
        assertThat(resultHigh.get("analyst_id")).isEqualTo("a1");

        analysts.get(0).put("current_job_count", 5);
        Map<String, Object> resultLow = scheduler.scheduleJob(jobLow, analysts, "priority_based");
        assertThat(resultLow.get("analyst_id")).isEqualTo("a2");
    }

    @Test
    void scheduleJob_noAnalysts_returnsNull() {
        Map<String, Object> job = Map.of("id", "j1");
        assertThat(scheduler.scheduleJob(job, List.of(), "round_robin")).isNull();
        assertThat(scheduler.scheduleJob(job, List.of(), "least_loaded")).isNull();
        assertThat(scheduler.scheduleJob(job, List.of(), "skill_based")).isNull();
        assertThat(scheduler.scheduleJob(job, List.of(), "priority_based")).isNull();
    }

    @Test
    void scheduleJob_unknownStrategy_defaultsToSkillBased() {
        Map<String, Object> job = Map.of("id", "j1");
        List<Map<String, Object>> analysts =
                List.of(analyst("a1", "A1", 0, 1, List.of("data_analysis")));

        Map<String, Object> result = scheduler.scheduleJob(job, analysts, "unknown");

        assertThat(result).isNotNull();
        assertThat(result.get("analyst_id")).isEqualTo("a1");
    }

  @Test
    void createSchedule_includesConfidenceAndTimes() {
        Map<String, Object> job = Map.of("sla_hours", 12);
        List<Map<String, Object>> analysts = List.of(analyst("a1", "A1", 0, 5, List.of("data_analysis")));

        Map<String, Object> result = scheduler.scheduleJob(job, analysts, "round_robin");

        assertThat(result).containsKeys(
                "analyst_id", "analyst_name", "start_time", "end_time", "confidence_score", "scheduling_reason");
        assertThat((Double) result.get("confidence_score")).isBetween(0.0, 1.0);
    }

    @Test
    void roundRobin_withNonListSkills_stillSchedules() {
        // Analyst has skills as a raw string (not a List) — stringList() falls back to List.of()
        Map<String, Object> badSkillsAnalyst = new LinkedHashMap<>();
        badSkillsAnalyst.put("id", "a1");
        badSkillsAnalyst.put("name", "Alice");
        badSkillsAnalyst.put("status", "active");
        badSkillsAnalyst.put("current_job_count", 0);
        badSkillsAnalyst.put("max_concurrent_jobs", 5);
        badSkillsAnalyst.put("skills", "fiber"); // string instead of List

        Map<String, Object> job = Map.of("id", "j1");
        var result = scheduler.scheduleJob(job, List.of(badSkillsAnalyst), "round_robin");

        assertThat(result).isNotNull(); // round_robin doesn't filter by skills
        assertThat(result.get("analyst_id")).isEqualTo("a1");
    }

    private static Map<String, Object> analyst(
            String id, String name, int currentJobs, int maxJobs, List<String> skills) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("name", name);
        map.put("status", "active");
        map.put("current_job_count", currentJobs);
        map.put("max_concurrent_jobs", maxJobs);
        map.put("skills", skills);
        return map;
    }
}
