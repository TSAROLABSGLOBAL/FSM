package com.wfm.integrated.scheduling.web;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.service.BatchDispatchService;
import com.wfm.integrated.scheduling.service.ConstraintBasedDispatcher;
import com.wfm.integrated.scheduling.service.DispatchCandidate;
import com.wfm.integrated.scheduling.service.DispatchRequest;
import com.wfm.integrated.scheduling.service.SlaDeadlineService;
import com.wfm.integrated.security.SecuritySupport;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/v1")
public class DispatchController {

    private final BatchDispatchService batchDispatchService;
    private final ConstraintBasedDispatcher dispatcher;
    private final TaskInstanceRepository taskRepository;
    private final TechnicianRepository technicianRepository;
    private final SlaDeadlineService slaDeadlineService;

    public DispatchController(
            BatchDispatchService batchDispatchService,
            ConstraintBasedDispatcher dispatcher,
            TaskInstanceRepository taskRepository,
            TechnicianRepository technicianRepository,
            SlaDeadlineService slaDeadlineService) {
        this.batchDispatchService = batchDispatchService;
        this.dispatcher = dispatcher;
        this.taskRepository = taskRepository;
        this.technicianRepository = technicianRepository;
        this.slaDeadlineService = slaDeadlineService;
    }

    record OptimizeRequest(List<String> taskIds, boolean dryRun) {}

    record PendingTaskSummary(
            String taskId,
            String taskName,
            String priority,
            Instant scheduledEnd,
            DispatchCandidate topCandidate) {}

    record TechnicianAvailability(
            String technicianId,
            String technicianName,
            int currentTaskCount,
            int maxConcurrentTasks,
            double utilizationPct,
            List<Map<String, Object>> calendarEntries) {}

    /**
     * Batch optimize: assign all pending tasks (or a specific subset) in priority order.
     * Request body is required; set dryRun explicitly (true = preview, false = commit).
     */
    @PostMapping("/dispatch/optimize")
    public BatchDispatchService.BatchDispatchResult optimize(
            @RequestBody(required = false) OptimizeRequest body) {
        if (body == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Request body required; set dryRun explicitly (true or false)");
        }
        return batchDispatchService.optimize(body.taskIds(), body.dryRun(), SecuritySupport.tenantId());
    }

    /**
     * Preview pending unassigned tasks with their top-scoring available candidate.
     */
    @GetMapping("/dispatch/tasks/pending")
    public List<PendingTaskSummary> pendingTasks() {
        String tenantId = SecuritySupport.tenantId();
        List<TaskInstanceDocument> tasks = taskRepository.findUnassigned(tenantId);
        List<PendingTaskSummary> summaries = new ArrayList<>();
        for (TaskInstanceDocument task : tasks) {
            if (task.getScheduledEnd() == null) {
                Instant start = task.getScheduledStart() != null ? task.getScheduledStart() : Instant.now();
                task.setScheduledEnd(slaDeadlineService.computeDeadline(task.getPriority(), start));
            }
            Instant windowStart = task.getScheduledStart() != null ? task.getScheduledStart() : Instant.now();
            Instant windowEnd = task.getScheduledEnd() != null ? task.getScheduledEnd()
                    : windowStart.plusSeconds((task.getEstimatedDurationMinutes() + 120) * 60L);
            DispatchRequest req = new DispatchRequest(
                    task.getRequiredSkills() != null ? task.getRequiredSkills() : List.of(),
                    task.getLocation() != null ? task.getLocation() : Map.of(),
                    windowStart, windowEnd,
                    task.getEstimatedDurationMinutes(),
                    task.getPriority(),
                    tenantId, 50.0, null);
            DispatchCandidate top = dispatcher.rankCandidates(req).stream()
                    .filter(DispatchCandidate::constraintsPassed)
                    .findFirst()
                    .orElse(null);
            summaries.add(new PendingTaskSummary(
                    task.getId(), task.getName(), task.getPriority(), task.getScheduledEnd(), top));
        }
        return summaries;
    }

    /**
     * View technician availability for a given date (default: today).
     */
    @GetMapping("/dispatch/technicians/availability")
    public List<TechnicianAvailability> technicianAvailability(
            @RequestParam(required = false) String date) {
        Instant dayStart = date != null
                ? LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant()
                : LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant dayEnd = dayStart.plusSeconds(86400);

        return technicianRepository.findActive().stream()
                .map(t -> {
                    List<Map<String, Object>> cal = technicianRepository.calendarFor(t.getId());
                    List<Map<String, Object>> dayEntries = cal.stream()
                            .filter(e -> {
                                try {
                                    Instant start = Instant.parse(String.valueOf(e.get("start")));
                                    return !start.isBefore(dayStart) && start.isBefore(dayEnd);
                                } catch (Exception ex) { return false; }
                            }).toList();
                    double util = t.getMaxConcurrentTasks() > 0
                            ? (double) t.getCurrentTaskCount() / t.getMaxConcurrentTasks() : 0;
                    return new TechnicianAvailability(
                            t.getId(), t.getName(),
                            t.getCurrentTaskCount(), t.getMaxConcurrentTasks(),
                            Math.round(util * 1000.0) / 10.0,
                            dayEntries);
                }).toList();
    }
}
