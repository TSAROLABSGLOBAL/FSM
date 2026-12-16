package com.wfm.integrated.scheduler.engine;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Port of wfmServices/scheduler_service/scheduler.py {@code Scheduler}. */
@Component
public class SchedulerEngine {

    private static final Logger log = LoggerFactory.getLogger(SchedulerEngine.class);

    private static final List<String> DEFAULT_REQUIRED_SKILLS = List.of("data_analysis", "reporting");

    private final Map<String, BiFunction<Map<String, Object>, List<Map<String, Object>>, Map<String, Object>>>
            schedulingStrategies;

    public SchedulerEngine() {
        schedulingStrategies = Map.of(
                "round_robin", this::roundRobinSchedule,
                "least_loaded", this::leastLoadedSchedule,
                "skill_based", this::skillBasedSchedule,
                "priority_based", this::priorityBasedSchedule);
    }

    public Map<String, Object> scheduleJob(
            Map<String, Object> job, List<Map<String, Object>> analysts, String strategy) {
        try {
            String effective = strategy != null ? strategy : "skill_based";
            BiFunction<Map<String, Object>, List<Map<String, Object>>, Map<String, Object>> fn =
                    schedulingStrategies.get(effective);
            if (fn != null) {
                return fn.apply(job, analysts);
            }
            log.warn("Unknown scheduling strategy: {}, using skill_based", strategy);
            return skillBasedSchedule(job, analysts);
        } catch (Exception ex) {
            log.error("Error scheduling job: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> roundRobinSchedule(
            Map<String, Object> job, List<Map<String, Object>> analysts) {
        try {
            List<Map<String, Object>> available = filterAvailable(analysts);
            if (available.isEmpty()) {
                return null;
            }
            Map<String, Object> best =
                    available.stream()
                            .min(Comparator.comparingInt(a -> intValue(a.get("current_job_count"))))
                            .orElseThrow();
            return createSchedule(job, best);
        } catch (Exception ex) {
            log.error("Error in round-robin scheduling: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> leastLoadedSchedule(
            Map<String, Object> job, List<Map<String, Object>> analysts) {
        try {
            List<Map<String, Object>> available = filterAvailable(analysts);
            if (available.isEmpty()) {
                return null;
            }
            Map<String, Object> best =
                    available.stream()
                            .min(
                                    Comparator.comparingDouble(
                                            a ->
                                                    (double) intValue(a.get("current_job_count"))
                                                            / intValue(a.get("max_concurrent_jobs"), 1)))
                            .orElseThrow();
            return createSchedule(job, best);
        } catch (Exception ex) {
            log.error("Error in least-loaded scheduling: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> skillBasedSchedule(
            Map<String, Object> job, List<Map<String, Object>> analysts) {
        try {
            List<Map<String, Object>> available = filterAvailable(analysts);
            if (available.isEmpty()) {
                return null;
            }
            List<ScoredAnalyst> scored = new ArrayList<>();
            for (Map<String, Object> analyst : available) {
                scored.add(new ScoredAnalyst(analyst, calculateSkillMatch(job, analyst)));
            }
            scored.sort(Comparator.comparingDouble(ScoredAnalyst::score).reversed());
            if (!scored.isEmpty() && scored.get(0).score() > 0) {
                return createSchedule(job, scored.get(0).analyst());
            }
            return null;
        } catch (Exception ex) {
            log.error("Error in skill-based scheduling: {}", ex.getMessage());
            return null;
        }
    }

    private Map<String, Object> priorityBasedSchedule(
            Map<String, Object> job, List<Map<String, Object>> analysts) {
        try {
            List<Map<String, Object>> available = filterAvailable(analysts);
            if (available.isEmpty()) {
                return null;
            }
            String priority = stringValue(job.get("priority"));
            if ("high".equals(priority) || "critical".equals(priority)) {
                return skillBasedSchedule(job, analysts);
            }
            return leastLoadedSchedule(job, analysts);
        } catch (Exception ex) {
            log.error("Error in priority-based scheduling: {}", ex.getMessage());
            return null;
        }
    }

    private static List<Map<String, Object>> filterAvailable(List<Map<String, Object>> analysts) {
        return analysts.stream()
                .filter(
                        a ->
                                "active".equals(stringValue(a.get("status")))
                                        && intValue(a.get("current_job_count"))
                                                < intValue(a.get("max_concurrent_jobs")))
                .toList();
    }

    static double calculateSkillMatch(Map<String, Object> job, Map<String, Object> analyst) {
        try {
            Set<String> analystSkills = new HashSet<>(stringList(analyst.get("skills")));
            List<String> requiredSkills = DEFAULT_REQUIRED_SKILLS;
            if (requiredSkills.isEmpty()) {
                return 0.5;
            }
            long matched =
                    requiredSkills.stream().filter(analystSkills::contains).count();
            if (requiredSkills.isEmpty()) {
                return 0.0;
            }
            return (double) matched / requiredSkills.size();
        } catch (Exception ex) {
            log.error("Error calculating skill match: {}", ex.getMessage());
            return 0.0;
        }
    }

    private Map<String, Object> createSchedule(Map<String, Object> job, Map<String, Object> analyst) {
        try {
            Instant startTime = Instant.now().plus(1, ChronoUnit.HOURS);
            int slaHours = intValue(job.get("sla_hours"), 24);
            Instant endTime = startTime.plus(slaHours, ChronoUnit.HOURS);
            double confidenceScore = calculateConfidenceScore(job, analyst);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("analyst_id", analyst.get("id"));
            result.put("analyst_name", analyst.get("name"));
            result.put("start_time", startTime);
            result.put("end_time", endTime);
            result.put("confidence_score", confidenceScore);
            result.put("scheduling_reason", "Selected based on availability and skills");
            return result;
        } catch (Exception ex) {
            log.error("Error creating schedule: {}", ex.getMessage());
            return null;
        }
    }

    private static double calculateConfidenceScore(Map<String, Object> job, Map<String, Object> analyst) {
        try {
            double score = 0.0;
            int current = intValue(analyst.get("current_job_count"));
            int max = intValue(analyst.get("max_concurrent_jobs"), 1);
            double workloadFactor = 1.0 - ((double) current / max);
            score += workloadFactor * 0.3;

            double skillMatch = calculateSkillMatch(job, analyst);
            score += skillMatch * 0.4;

            double availabilityFactor = 0.8;
            score += availabilityFactor * 0.2;

            double performanceFactor = 0.8;
            score += performanceFactor * 0.1;

            return Math.min(score, 1.0);
        } catch (Exception ex) {
            log.error("Error calculating confidence score: {}", ex.getMessage());
            return 0.5;
        }
    }

    private static int intValue(Object value) {
        return intValue(value, 0);
    }

    private static int intValue(Object value, int defaultValue) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return defaultValue;
    }

    private static String stringValue(Object value) {
        return value != null ? String.valueOf(value) : "";
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private record ScoredAnalyst(Map<String, Object> analyst, double score) {}
}
