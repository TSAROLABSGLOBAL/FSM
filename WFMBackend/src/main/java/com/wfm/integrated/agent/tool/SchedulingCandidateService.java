package com.wfm.integrated.agent.tool;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.domain.SchedulingConfigDocument;
import com.wfm.integrated.scheduling.repository.AppointmentRepository;
import com.wfm.integrated.scheduling.repository.SchedulingConfigRepository;
import com.wfm.integrated.scheduling.service.SchedulingScoring;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Builds scheduling candidate context for appointments and dispatch tasks. */
@Service
public class SchedulingCandidateService {

    private final AppointmentRepository appointmentRepository;
    private final TaskInstanceRepository taskInstanceRepository;
    private final TechnicianRepository technicianRepository;
    private final SchedulingConfigRepository configRepository;

    public SchedulingCandidateService(
            AppointmentRepository appointmentRepository,
            TaskInstanceRepository taskInstanceRepository,
            TechnicianRepository technicianRepository,
            SchedulingConfigRepository configRepository) {
        this.appointmentRepository = appointmentRepository;
        this.taskInstanceRepository = taskInstanceRepository;
        this.technicianRepository = technicianRepository;
        this.configRepository = configRepository;
    }

    public AppointmentContext loadAppointmentContext(String appointmentId) {
        AppointmentDocument doc =
                appointmentRepository
                        .findById(appointmentId)
                        .orElseThrow(() -> new ResourceNotFoundException("Appointment not found"));
        SchedulingConfigDocument cfg = configRepository.getOrDefault();
        List<Map<String, Object>> candidates = buildCandidatesForAppointment(doc);
        return new AppointmentContext(doc, cfg, candidates, List.of());
    }

    public TaskContext loadTaskContext(String taskId, String tenantId) {
        TaskInstanceDocument task =
                taskInstanceRepository
                        .findById(taskId)
                        .filter(t -> tenantId.equals(t.getTenantId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        Map<String, Object> location = resolveTaskLocation(task);
        List<String> skills = task.getRequiredSkills();
        List<TechnicianDocument> techs =
                skills == null || skills.isEmpty()
                        ? technicianRepository.findActive()
                        : technicianRepository.findActiveBySkills(skills);
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (TechnicianDocument tech : techs) {
            candidates.add(technicianToMap(tech));
        }
        return new TaskContext(task, location, skills, candidates, List.of());
    }

    private List<Map<String, Object>> buildCandidatesForAppointment(AppointmentDocument doc) {
        List<String> skills = doc.getRequiredSkills();
        List<TechnicianDocument> techs =
                skills == null || skills.isEmpty()
                        ? technicianRepository.findActive()
                        : technicianRepository.findActiveBySkills(skills);
        Map<String, Object> window = doc.getWindow();
        String wStart = String.valueOf(window.get("start"));
        String wEnd = String.valueOf(window.get("end"));
        List<Map<String, Object>> candidates = new ArrayList<>();
        for (TechnicianDocument tech : techs) {
            Map<String, Object> techMap = technicianToMap(tech);
            if (!SchedulingScoring.isAvailableInWindow(
                    castList(techMap.get("calendar")), wStart, wEnd, doc.getDurationMinutes(), 15)) {
                continue;
            }
            candidates.add(techMap);
        }
        return candidates;
    }

    private Map<String, Object> technicianToMap(TechnicianDocument tech) {
        Map<String, Object> loc = tech.getLocation() != null ? new HashMap<>(tech.getLocation()) : new HashMap<>();
        if (!loc.containsKey("lon") && loc.get("lng") != null) {
            loc.put("lon", loc.get("lng"));
        }
        double util =
                tech.getMaxConcurrentTasks() > 0
                        ? (double) tech.getCurrentTaskCount() / tech.getMaxConcurrentTasks()
                        : 0.0;
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", tech.getId());
        row.put("name", tech.getName());
        row.put("skills", tech.getSkills());
        row.put("location", loc);
        row.put("calendar", technicianRepository.calendarFor(tech.getId()));
        row.put("currentUtilizationPct", util);
        return row;
    }

    private Map<String, Object> resolveTaskLocation(TaskInstanceDocument task) {
        if (task.getInputData() != null) {
            Object loc = task.getInputData().get("location");
            if (loc instanceof Map<?, ?> m) {
                Map<String, Object> map = new HashMap<>();
                m.forEach((k, v) -> map.put(String.valueOf(k), v));
                return map;
            }
        }
        return Map.of("lat", 0.0, "lon", 0.0);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> castList(Object value) {
        if (value instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    Map<String, Object> row = new HashMap<>();
                    m.forEach((k, v) -> row.put(String.valueOf(k), v));
                    out.add(row);
                }
            }
            return out;
        }
        return List.of();
    }

    public record AppointmentContext(
            AppointmentDocument appointment,
            SchedulingConfigDocument config,
            List<Map<String, Object>> candidates,
            List<Map<String, Object>> heuristicSuggestions) {}

    public record TaskContext(
            TaskInstanceDocument task,
            Map<String, Object> serviceLocation,
            List<String> requiredSkills,
            List<Map<String, Object>> candidates,
            List<Map<String, Object>> heuristicSuggestions) {}
}
