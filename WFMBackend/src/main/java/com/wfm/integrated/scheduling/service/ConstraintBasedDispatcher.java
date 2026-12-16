package com.wfm.integrated.scheduling.service;

import com.wfm.integrated.agent.scoring.EnhancedSchedulingScorer;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Constraint-based dispatcher: applies hard constraints (skill, capacity, radius, calendar)
 * then scores passing candidates via EnhancedSchedulingScorer. Replaces the greedy
 * closest-first pick in ProcessService.smartAutoAssign().
 */
@Service
public class ConstraintBasedDispatcher {

    private static final Logger log = LoggerFactory.getLogger(ConstraintBasedDispatcher.class);
    private static final int TRAVEL_BUFFER_MINUTES = 15;

    private final TechnicianRepository technicianRepository;
    private final SchedulingConfigRepository configRepository;
    private final TaskInstanceRepository taskInstanceRepository;

    public ConstraintBasedDispatcher(
            TechnicianRepository technicianRepository,
            SchedulingConfigRepository configRepository,
            TaskInstanceRepository taskInstanceRepository) {
        this.technicianRepository = technicianRepository;
        this.configRepository = configRepository;
        this.taskInstanceRepository = taskInstanceRepository;
    }

    /**
     * Rank all candidate technicians for the given dispatch request.
     * Returns passing candidates (sorted by score desc) followed by rejected candidates.
     * Callers should filter on constraintsPassed=true to find the best assignable technician.
     */
    public List<DispatchCandidate> rankCandidates(DispatchRequest request) {
        var config = configRepository.getOrDefault();
        Map<String, Double> weights = config.getWeights();
        double avgSpeedKmh = config.getAvgSpeedKmh() > 0 ? config.getAvgSpeedKmh()
                : SchedulingScoring.DEFAULT_AVG_SPEED_KMH;

        List<TechnicianDocument> pool = (request.requiredSkills() == null || request.requiredSkills().isEmpty())
                ? technicianRepository.findActive()
                : technicianRepository.findActiveBySkills(request.requiredSkills());

        Map<String, Object> normalizedLocation = normalizeLocation(request.serviceLocation());
        double taskLat = toDouble(normalizedLocation.get("lat"));
        double taskLon = toDouble(normalizedLocation.get("lon"));

        List<DispatchCandidate> passing = new ArrayList<>();
        List<DispatchCandidate> rejected = new ArrayList<>();

        for (TechnicianDocument tech : pool) {
            String reason = checkHardConstraints(tech, request, taskLat, taskLon);
            if (reason != null) {
                rejected.add(buildRejected(tech, reason));
                continue;
            }

            int chained = computeChainedTravel(tech, request, taskLat, taskLon, avgSpeedKmh);
            Map<String, Object> techMap = buildTechMap(tech);
            EnhancedSchedulingScorer.EnhancedScoreResult result = EnhancedSchedulingScorer.calculate(
                    techMap, normalizedLocation, request.requiredSkills(), weights, avgSpeedKmh, request.priority());

            String rationale = buildRationale(tech.getName(), result, chained);
            passing.add(new DispatchCandidate(
                    tech.getId(),
                    tech.getName(),
                    result.finalScore(),
                    EnhancedSchedulingScorer.confidenceFromScore(result.finalScore()),
                    result.base().etaMinutes(),
                    chained,
                    result.base().skillMatch(),
                    result.base().workloadScore(),
                    rationale,
                    true,
                    null));
        }

        passing.sort(Comparator.comparingDouble(DispatchCandidate::score).reversed()
                .thenComparingInt(DispatchCandidate::travelEtaMinutes));

        List<DispatchCandidate> all = new ArrayList<>(passing);
        all.addAll(rejected);
        return all;
    }

    // --- Hard constraint checks ---

    private String checkHardConstraints(
            TechnicianDocument tech, DispatchRequest request, double taskLat, double taskLon) {
        if (!"active".equalsIgnoreCase(tech.getStatus())) {
            return "inactive";
        }
        if (tech.getCurrentTaskCount() >= tech.getMaxConcurrentTasks()) {
            return "at_capacity";
        }
        if (!request.requiredSkills().isEmpty()) {
            double skillScore = SchedulingScoring.skillMatchScore(tech.getSkills(), request.requiredSkills());
            if (skillScore < 100.0) {
                return "skills_incomplete";
            }
        }
        Map<String, Object> techLoc = tech.getLocation() != null ? tech.getLocation() : Map.of();
        double techLat = toDouble(techLoc.get("lat") != null ? techLoc.get("lat") : techLoc.get("latitude"));
        double techLon = toDouble(techLoc.get("lon") != null ? techLoc.get("lon")
                : techLoc.get("lng") != null ? techLoc.get("lng") : techLoc.get("longitude"));
        if (techLat == 0 && techLon == 0 && taskLat != 0) {
            return "location_unknown";
        }
        if (taskLat != 0 || taskLon != 0) {
            double km = SchedulingScoring.haversineKm(techLat, techLon, taskLat, taskLon);
            if (km > request.radiusKm()) {
                return "out_of_radius";
            }
        }
        if (request.windowStart() != null && request.windowEnd() != null) {
            List<Map<String, Object>> calendar = mergedCalendar(tech.getId(), request);
            boolean available = SchedulingScoring.isAvailableInWindow(
                    calendar,
                    request.windowStart().toString(),
                    request.windowEnd().toString(),
                    request.durationMinutes(),
                    TRAVEL_BUFFER_MINUTES);
            if (!available) {
                return "calendar_conflict";
            }
        }
        return null;
    }

    private List<Map<String, Object>> mergedCalendar(String techId, DispatchRequest request) {
        List<Map<String, Object>> live = technicianRepository.calendarFor(techId);
        List<Map<String, Object>> merged = new ArrayList<>(live != null ? live : List.of());
        if (request.inMemoryBookings() != null) {
            List<Map<String, Object>> synthetic = request.inMemoryBookings().get(techId);
            if (synthetic != null) {
                merged.addAll(synthetic);
            }
        }
        return merged;
    }

    // --- Travel chaining ---

    private int computeChainedTravel(
            TechnicianDocument tech, DispatchRequest request, double taskLat, double taskLon, double avgSpeedKmh) {
        if (request.windowStart() == null || taskLat == 0) {
            return 0;
        }
        Instant startOfDay = request.windowStart().truncatedTo(ChronoUnit.DAYS);
        List<TaskInstanceDocument> priorTasks =
                taskInstanceRepository.findByTenantIdAndAssignedTechnicianId(request.tenantId(), tech.getId());

        TaskInstanceDocument lastTask = priorTasks.stream()
                .filter(t -> t.getScheduledEnd() != null
                        && t.getScheduledEnd().isBefore(request.windowStart())
                        && t.getScheduledEnd().isAfter(startOfDay))
                .max(Comparator.comparing(TaskInstanceDocument::getScheduledEnd))
                .orElse(null);

        if (lastTask == null || lastTask.getLocation() == null) {
            return 0;
        }
        Map<String, Object> lastLoc = lastTask.getLocation();
        double lastLat = toDouble(lastLoc.get("lat") != null ? lastLoc.get("lat") : lastLoc.get("latitude"));
        double lastLon = toDouble(lastLoc.get("lon") != null ? lastLoc.get("lon")
                : lastLoc.get("lng") != null ? lastLoc.get("lng") : lastLoc.get("longitude"));
        if (lastLat == 0 && lastLon == 0) {
            return 0;
        }
        return SchedulingScoring.etaMinutes(lastLat, lastLon, taskLat, taskLon, avgSpeedKmh);
    }

    // --- Map builders ---

    private Map<String, Object> buildTechMap(TechnicianDocument tech) {
        Map<String, Object> loc = tech.getLocation() != null ? new HashMap<>(tech.getLocation()) : new HashMap<>();
        if (!loc.containsKey("lon") && loc.get("lng") != null) {
            loc.put("lon", loc.get("lng"));
        }
        double util = tech.getMaxConcurrentTasks() > 0
                ? (double) tech.getCurrentTaskCount() / tech.getMaxConcurrentTasks()
                : 0.0;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", tech.getId());
        map.put("name", tech.getName());
        map.put("location", loc);
        map.put("skills", tech.getSkills());
        map.put("currentUtilizationPct", Math.min(1.0, util));
        return map;
    }

    private static Map<String, Object> normalizeLocation(Map<String, Object> loc) {
        if (loc == null) {
            return Map.of();
        }
        Map<String, Object> norm = new HashMap<>(loc);
        if (!norm.containsKey("lon") && norm.get("lng") != null) {
            norm.put("lon", norm.get("lng"));
        }
        return norm;
    }

    private static DispatchCandidate buildRejected(TechnicianDocument tech, String reason) {
        return new DispatchCandidate(
                tech.getId(), tech.getName(), 0, 0, 0, 0, 0, 0,
                null, false, reason);
    }

    private static String buildRationale(
            String name, EnhancedSchedulingScorer.EnhancedScoreResult result, int chainedMinutes) {
        String base = EnhancedSchedulingScorer.buildRationale(name, result, result.base().etaMinutes());
        if (chainedMinutes > 0) {
            base += String.format(" Chained travel from prior task: ~%d min.", chainedMinutes);
        }
        return base;
    }

    private static double toDouble(Object value) {
        if (value instanceof Number n) return n.doubleValue();
        if (value == null) return 0;
        try { return Double.parseDouble(String.valueOf(value)); }
        catch (NumberFormatException e) { return 0; }
    }
}
