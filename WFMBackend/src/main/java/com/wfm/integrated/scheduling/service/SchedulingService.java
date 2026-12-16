package com.wfm.integrated.scheduling.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.agent.service.AgentOrchestrationService;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class SchedulingService {

    private final AppointmentRepository appointmentRepository;
    private final SchedulingConfigRepository configRepository;
    private final TechnicianRepository technicianRepository;
    private final AgentOrchestrationService agentOrchestrationService;
    private final SlaDeadlineService slaDeadlineService;

    public SchedulingService(
            AppointmentRepository appointmentRepository,
            SchedulingConfigRepository configRepository,
            TechnicianRepository technicianRepository,
            @Lazy @Autowired(required = false) AgentOrchestrationService agentOrchestrationService,
            SlaDeadlineService slaDeadlineService) {
        this.appointmentRepository = appointmentRepository;
        this.configRepository = configRepository;
        this.technicianRepository = technicianRepository;
        this.agentOrchestrationService = agentOrchestrationService;
        this.slaDeadlineService = slaDeadlineService;
    }

    public Map<String, Object> createAppointment(Map<String, Object> body, String createdBy, int topN) {
        AppointmentDocument doc = new AppointmentDocument();
        doc.setServiceLocation(castMap(body.get("serviceLocation")));
        doc.setWindow(castMap(body.get("window")));
        doc.setRequiredSkills(castStringList(body.get("requiredSkills")));
        doc.setDurationMinutes(intValue(body.get("durationMinutes"), 60));
        doc.setCreatedBy(createdBy);
        doc.setState("PENDING");
        doc = appointmentRepository.save(doc);

        List<Map<String, Object>> suggestions = suggestionsFor(doc, topN);
        String status = suggestions.isEmpty() ? "PENDING_SUGGESTIONS" : "CREATED";
        return Map.of(
                "appointmentId", doc.getId(),
                "status", status,
                "suggestions", suggestions);
    }

    public List<Map<String, Object>> getSuggestions(String appointmentId, int topN) {
        AppointmentDocument doc =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        return suggestionsFor(doc, topN);
    }

    public List<AppointmentDocument> listAppointments(String state, List<String> states, int limit) {
        if (states != null && !states.isEmpty()) {
            return appointmentRepository.findByStates(states, limit);
        }
        return appointmentRepository.findByState(state != null ? state : "SCHEDULED", limit);
    }

    public AppointmentDocument assign(String appointmentId, String technicianId, String assignedBy, boolean manual) {
        AppointmentDocument appt =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if ("SCHEDULED".equals(appt.getState())) {
            throw new BusinessRuleViolationException("Appointment already assigned");
        }
        technicianRepository
                .findById(technicianId)
                .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));

        Map<String, Object> window = appt.getWindow();
        if (!SchedulingScoring.isAvailableInWindow(
                technicianRepository.calendarFor(technicianId),
                String.valueOf(window.get("start")),
                String.valueOf(window.get("end")),
                appt.getDurationMinutes(),
                15)) {
            throw new BusinessRuleViolationException("Technician not available in window");
        }

        Instant start = Instant.parse(String.valueOf(window.get("start")));
        Instant end = start.plusSeconds(appt.getDurationMinutes() * 60L);
        if (!technicianRepository.addCalendarEntry(technicianId, start.toString(), end.toString(), "appointment")) {
            throw new BusinessRuleViolationException("Failed to update technician calendar");
        }

        appointmentRepository.updateFields(
                appointmentId,
                ap -> {
                    ap.setState("SCHEDULED");
                    ap.setAssignedTechnicianId(technicianId);
                    ap.setAssignedBy(assignedBy);
                    ap.setAssignedAt(start.toString());
                    ap.setManual(manual);
                });
        return appointmentRepository
                .findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
    }

    public AppointmentDocument unassign(String appointmentId, String unassignedBy) {
        AppointmentDocument appt =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if (!"SCHEDULED".equals(appt.getState())) {
            throw new BusinessRuleViolationException("Appointment is not assigned");
        }
        String techId = appt.getAssignedTechnicianId();
        if (techId == null) {
            throw new BusinessRuleViolationException("No technician assigned");
        }
        Map<String, Object> window = appt.getWindow();
        Instant start = Instant.parse(String.valueOf(window.get("start")));
        Instant end = start.plusSeconds(appt.getDurationMinutes() * 60L);
        if (!technicianRepository.removeCalendarEntry(techId, start.toString(), end.toString())) {
            throw new BusinessRuleViolationException("Could not remove existing calendar entry for the assigned technician");
        }

        appointmentRepository.updateFields(
                appointmentId,
                ap -> {
                    ap.setState("PENDING");
                    ap.setAssignedTechnicianId(null);
                    ap.setAssignedBy(null);
                    ap.setAssignedAt(null);
                    ap.setManual(false);
                    ap.setUnassignedAt(Instant.now().toString());
                    ap.setUnassignedBy(unassignedBy);
                });
        return appointmentRepository
                .findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
    }

    public AppointmentDocument cancel(String appointmentId, String reason, String cancelledBy) {
        AppointmentDocument appt =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if (!"SCHEDULED".equals(appt.getState())) {
            throw new BusinessRuleViolationException("Appointment cannot be cancelled");
        }
        String techId = appt.getAssignedTechnicianId();
        if (techId != null) {
            Map<String, Object> window = appt.getWindow();
            Instant start = Instant.parse(String.valueOf(window.get("start")));
            Instant end = start.plusSeconds(appt.getDurationMinutes() * 60L);
            technicianRepository.removeCalendarEntry(techId, start.toString(), end.toString());
        }
        appointmentRepository.updateFields(
                appointmentId,
                ap -> {
                    ap.setState("CANCELLED");
                    ap.setCancellationReason(reason);
                    ap.setCancelledAt(Instant.now().toString());
                    ap.setCancelledBy(cancelledBy);
                });
        return appointmentRepository
                .findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
    }

    public List<Map<String, Object>> listTechnicians(List<String> skills) {
        List<TechnicianDocument> techs =
                skills == null || skills.isEmpty()
                        ? technicianRepository.findActive()
                        : technicianRepository.findActiveBySkills(skills);
        List<Map<String, Object>> out = new ArrayList<>();
        for (TechnicianDocument t : techs) {
            out.add(technicianToSchedulingMap(t));
        }
        return out;
    }

    public Map<String, Object> getSchedulingConfig() {
        SchedulingConfigDocument cfg = configRepository.getOrDefault();
        return Map.of(
                "weights",
                Map.of(
                        "skill", cfg.getWeights().getOrDefault("skill", 0.5),
                        "travel", cfg.getWeights().getOrDefault("travel", 0.3),
                        "workload", cfg.getWeights().getOrDefault("workload", 0.2)),
                "avgSpeedKmh", cfg.getAvgSpeedKmh(),
                "slaHoursByPriority", slaDeadlineService.configuredHours());
    }

    public AppointmentDocument patchAppointment(String appointmentId, Map<String, Object> body, String assignedBy) {
        boolean hasWindow = body.get("window") != null;
        boolean hasDuration = body.get("durationMinutes") != null;
        boolean hasTech = body.get("assignedTechnicianId") != null;
        if (!hasWindow && !hasDuration && !hasTech) {
            throw new BusinessRuleViolationException("No fields to update");
        }

        AppointmentDocument appt =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        if (!"SCHEDULED".equals(appt.getState())) {
            throw new BusinessRuleViolationException("Appointment cannot be updated");
        }
        String oldTechId = appt.getAssignedTechnicianId();
        if (oldTechId == null || oldTechId.isBlank()) {
            throw new BusinessRuleViolationException("No technician assigned");
        }

        Map<String, Object> oldWindow = appt.getWindow();
        int oldDuration = appt.getDurationMinutes();
        Map<String, Object> newWindow = hasWindow ? castMap(body.get("window")) : oldWindow;
        int newDuration = hasDuration ? intValue(body.get("durationMinutes"), oldDuration) : oldDuration;
        String newTechId = hasTech ? String.valueOf(body.get("assignedTechnicianId")) : oldTechId;

        Instant startOld = Instant.parse(String.valueOf(oldWindow.get("start")));
        Instant endOld = startOld.plusSeconds(oldDuration * 60L);
        String oldStartIso = startOld.toString();
        String oldEndIso = endOld.toString();

        if (!technicianRepository.removeCalendarEntry(oldTechId, oldStartIso, oldEndIso)) {
            throw new BusinessRuleViolationException("Could not remove existing calendar entry for the assigned technician");
        }

        try {
            technicianRepository
                    .findById(newTechId)
                    .orElseThrow(() -> new ResourceNotFoundException("Technician not found"));
            String wStart = String.valueOf(newWindow.get("start"));
            String wEnd = String.valueOf(newWindow.get("end"));
            if (!SchedulingScoring.isAvailableInWindow(
                    technicianRepository.calendarFor(newTechId), wStart, wEnd, newDuration, 15)) {
                throw new BusinessRuleViolationException("Technician not available in window");
            }
            Instant newStart = Instant.parse(wStart);
            Instant newEndSlot = newStart.plusSeconds(newDuration * 60L);
            if (!technicianRepository.addCalendarEntry(
                    newTechId, newStart.toString(), newEndSlot.toString(), "appointment")) {
                throw new BusinessRuleViolationException("Failed to update technician calendar");
            }
        } catch (RuntimeException ex) {
            technicianRepository.addCalendarEntry(oldTechId, oldStartIso, oldEndIso, "appointment");
            throw ex;
        }

        appointmentRepository.updateFields(
                appointmentId,
                ap -> {
                    ap.setWindow(newWindow);
                    ap.setDurationMinutes(newDuration);
                    ap.setAssignedTechnicianId(newTechId);
                    if (!newTechId.equals(oldTechId)) {
                        ap.setAssignedBy(assignedBy);
                        ap.setAssignedAt(Instant.now().toString());
                        ap.setManual(true);
                    }
                });
        return appointmentRepository
                .findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
    }

    public Map<String, Object> updateSchedulingConfig(Map<String, Object> body) {
        SchedulingConfigDocument cfg = configRepository.getOrDefault();
        if (body.get("weights") instanceof Map<?, ?> w) {
            Map<String, Double> weights = new LinkedHashMap<>();
            double skill = toDouble(w.get("skill"));
            double travel = toDouble(w.get("travel"));
            double workload = toDouble(w.get("workload"));
            double sum = skill + travel + workload;
            if (sum > 0) {
                weights.put("skill", skill / sum);
                weights.put("travel", travel / sum);
                weights.put("workload", workload / sum);
            }
            cfg.setWeights(weights);
        }
        if (body.get("avgSpeedKmh") != null) {
            cfg.setAvgSpeedKmh(toDouble(body.get("avgSpeedKmh")));
        }
        if (body.get("slaHoursByPriority") instanceof Map<?, ?> slaMap) {
            Map<String, Integer> slaHours = new LinkedHashMap<>();
            slaMap.forEach((k, v) -> {
                int hours = intValue(v, 0);
                if (hours > 0) {
                    slaHours.put(String.valueOf(k).toLowerCase(), hours);
                }
            });
            if (!slaHours.isEmpty()) {
                cfg.setSlaHoursByPriority(slaHours);
            }
        }
        configRepository.save(cfg);
        return getSchedulingConfig();
    }

    private List<Map<String, Object>> suggestionsFor(AppointmentDocument doc, int topN) {
        SchedulingConfigDocument cfg = configRepository.getOrDefault();
        List<String> skills = doc.getRequiredSkills();
        List<TechnicianDocument> techs =
                skills == null || skills.isEmpty()
                        ? technicianRepository.findActive()
                        : technicianRepository.findActiveBySkills(skills);

        Map<String, Object> apptLoc = doc.getServiceLocation();
        Map<String, Object> window = doc.getWindow();
        String wStart = String.valueOf(window.get("start"));
        String wEnd = String.valueOf(window.get("end"));

        List<Map<String, Object>> results = new ArrayList<>();
        for (TechnicianDocument tech : techs) {
            Map<String, Object> techMap = technicianToSchedulingMap(tech);
            if (!SchedulingScoring.isAvailableInWindow(
                    castList(techMap.get("calendar")), wStart, wEnd, doc.getDurationMinutes(), 15)) {
                continue;
            }
            SchedulingScoring.ScoreResult score =
                    SchedulingScoring.calculateScore(
                            techMap, apptLoc, skills, cfg.getWeights(), cfg.getAvgSpeedKmh());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("technicianId", tech.getId());
            row.put("technicianName", tech.getName());
            row.put("score", score.finalScore());
            row.put(
                    "scoreBreakdown",
                    Map.of(
                            "skillMatch", score.skillMatch(),
                            "travelScore", score.travelScore(),
                            "workloadScore", score.workloadScore()));
            row.put("estimatedTravelMinutes", score.etaMinutes());
            row.put("distanceKm", score.distanceKm());
            row.put("availableWindow", window);
            results.add(row);
        }
        results.sort((a, b) -> Double.compare(toDouble(b.get("score")), toDouble(a.get("score"))));
        List<Map<String, Object>> top =
                results.size() > topN ? results.subList(0, topN) : results;
        if (agentOrchestrationService != null) {
            agentOrchestrationService.runShadowComparisonForAppointment(doc.getId(), top);
        }
        return top;
    }

    private Map<String, Object> technicianToSchedulingMap(TechnicianDocument tech) {
        Map<String, Object> loc = tech.getLocation() != null ? new HashMap<>(tech.getLocation()) : new HashMap<>();
        if (!loc.containsKey("lon") && loc.get("lng") != null) {
            loc.put("lon", loc.get("lng"));
        }
        double util =
                tech.getMaxConcurrentTasks() > 0
                        ? (double) tech.getCurrentTaskCount() / tech.getMaxConcurrentTasks()
                        : 0;
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", tech.getId());
        map.put("name", tech.getName());
        map.put("location", loc);
        map.put("skills", tech.getSkills());
        map.put("calendar", technicianRepository.calendarFor(tech.getId()));
        map.put("hours", Map.of());
        map.put("currentUtilizationPct", Math.min(1.0, util));
        return map;
    }

  @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        if (value instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return new HashMap<>();
    }

  @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object o : list) {
                if (o instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
            return out;
        }
        return List.of();
    }

    private static List<String> castStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        return List.of();
    }

    private static int intValue(Object value, int defaultValue) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        try {
            return value != null ? Integer.parseInt(String.valueOf(value)) : defaultValue;
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }

    private static double toDouble(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return value != null ? Double.parseDouble(String.valueOf(value)) : 0;
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
