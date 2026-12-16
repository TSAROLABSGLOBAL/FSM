package com.wfm.integrated.scheduling.service;

import com.wfm.integrated.agent.service.AiDecisionLogService;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.integration.vendor.VendorServiceClient;
import com.wfm.integrated.notification.service.NotificationService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.process.service.AssignmentAuditService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Batch dispatch optimizer: sorts pending tasks by priority + SLA deadline, assigns each via
 * ConstraintBasedDispatcher with in-memory booking state to prevent within-batch double-booking.
 */
@Service
public class BatchDispatchService {

    private static final Logger log = LoggerFactory.getLogger(BatchDispatchService.class);
    private static final String OPTIMIZER_VERSION = "v1.0";
    private static final double BATCH_RADIUS_KM = 50.0;

    private final ConstraintBasedDispatcher dispatcher;
    private final TaskInstanceRepository taskRepository;
    private final VendorServiceClient vendorServiceClient;
    private final AiDecisionLogService decisionLogService;
    private final NotificationService notificationService;
    private final SlaDeadlineService slaDeadlineService;
    private final AssignmentAuditService assignmentAuditService;

    public BatchDispatchService(
            ConstraintBasedDispatcher dispatcher,
            TaskInstanceRepository taskRepository,
            VendorServiceClient vendorServiceClient,
            AiDecisionLogService decisionLogService,
            NotificationService notificationService,
            SlaDeadlineService slaDeadlineService,
            AssignmentAuditService assignmentAuditService) {
        this.dispatcher = dispatcher;
        this.taskRepository = taskRepository;
        this.vendorServiceClient = vendorServiceClient;
        this.decisionLogService = decisionLogService;
        this.notificationService = notificationService;
        this.slaDeadlineService = slaDeadlineService;
        this.assignmentAuditService = assignmentAuditService;
    }

    public record AssignmentPlan(
            String taskId,
            String taskName,
            String technicianId,
            String technicianName,
            double score,
            int travelEtaMinutes,
            String rationale,
            boolean dryRun) {}

    public record BatchDispatchResult(
            String planId,
            List<AssignmentPlan> assignments,
            List<String> unassignableTaskIds,
            String optimizerVersion,
            int totalScoredCandidates) {}

    /**
     * Optimize assignment of the given tasks (or all pending tasks if taskIds is null/empty).
     * dryRun=true returns the plan without writing any assignments to the database.
     */
    public BatchDispatchResult optimize(List<String> taskIds, boolean dryRun, String tenantId) {
        List<TaskInstanceDocument> tasks = loadTasks(taskIds, tenantId);
        tasks = prioritySorted(tasks);

        Map<String, List<Map<String, Object>>> inMemoryBookings = new HashMap<>();
        List<AssignmentPlan> assignments = new ArrayList<>();
        List<String> unassignable = new ArrayList<>();
        int totalScored = 0;

        for (TaskInstanceDocument task : tasks) {
            applySlaDeadline(task);
            Instant windowStart = task.getScheduledStart() != null ? task.getScheduledStart() : Instant.now();
            Instant windowEnd = task.getScheduledEnd() != null ? task.getScheduledEnd()
                    : windowStart.plusSeconds((task.getEstimatedDurationMinutes() + 120) * 60L);

            DispatchRequest req = new DispatchRequest(
                    task.getRequiredSkills() != null ? task.getRequiredSkills() : List.of(),
                    task.getLocation() != null ? task.getLocation() : Map.of(),
                    windowStart, windowEnd,
                    task.getEstimatedDurationMinutes(),
                    task.getPriority(),
                    tenantId,
                    BATCH_RADIUS_KM,
                    inMemoryBookings);

            List<DispatchCandidate> candidates = dispatcher.rankCandidates(req);
            totalScored += candidates.size();

            DispatchCandidate best = candidates.stream()
                    .filter(DispatchCandidate::constraintsPassed)
                    .findFirst()
                    .orElse(null);

            if (best == null) {
                log.debug("No candidate for task {} ({})", task.getId(), task.getName());
                unassignable.add(task.getId());
                continue;
            }

            if (!dryRun && !executeAssignment(task, best, tenantId)) {
                unassignable.add(task.getId());
                continue;
            }

            inMemoryBookings.computeIfAbsent(best.technicianId(), k -> new ArrayList<>())
                    .add(Map.of("start", windowStart.toString(), "end", windowEnd.toString()));

            assignments.add(new AssignmentPlan(
                    task.getId(), task.getName(),
                    best.technicianId(), best.technicianName(),
                    best.score(), best.travelEtaMinutes(),
                    best.rationale(), dryRun));
        }

        log.info("Batch dispatch: {} assigned, {} unassignable, dryRun={}", assignments.size(), unassignable.size(), dryRun);
        return new BatchDispatchResult(IdGenerator.newId(), assignments, unassignable, OPTIMIZER_VERSION, totalScored);
    }

    private void applySlaDeadline(TaskInstanceDocument task) {
        if (task.getScheduledEnd() != null) {
            return;
        }
        Instant start = task.getScheduledStart() != null ? task.getScheduledStart() : Instant.now();
        if (task.getScheduledStart() == null) {
            task.setScheduledStart(start);
        }
        task.setScheduledEnd(slaDeadlineService.computeDeadline(task.getPriority(), start));
        taskRepository.save(task);
    }

    private boolean executeAssignment(TaskInstanceDocument task, DispatchCandidate best, String tenantId) {
        if (!vendorServiceClient.assignTask(task.getId(), best.technicianId())) {
            log.warn("vendorServiceClient.assignTask failed for task {} tech {}", task.getId(), best.technicianId());
            return false;
        }
        task.setAssignedTechnicianId(best.technicianId());
        task.setStatus("assigned");
        task.setTravelTimeMinutes(best.travelEtaMinutes());
        task.setAssignmentScore(best.score());
        task.setUpdatedAt(Instant.now());
        taskRepository.save(task);
        assignmentAuditService.record(
                tenantId,
                task.getId(),
                null,
                best.technicianId(),
                AssignmentAuditService.SOURCE_AUTO,
                "batch_optimize",
                "system");
        decisionLogService.logDecision(
                tenantId, "task", task.getId(),
                Map.of("batchOptimize", true, "technicianId", best.technicianId(), "score", best.score()),
                Map.of("technicianId", best.technicianId(), "score", best.score(), "rationale", best.rationale()),
                null, 0L, "BATCH_ASSIGNED", "system");
        notificationService.notifyTaskAssigned(best.technicianId(), task.getId(), task.getName(), tenantId);
        return true;
    }

    private List<TaskInstanceDocument> loadTasks(List<String> taskIds, String tenantId) {
        if (taskIds == null || taskIds.isEmpty()) {
            return new ArrayList<>(taskRepository.findUnassigned(tenantId));
        }
        List<TaskInstanceDocument> result = new ArrayList<>();
        for (String id : taskIds) {
            taskRepository.findById(id)
                    .filter(t -> tenantId.equals(t.getTenantId()))
                    .ifPresent(result::add);
        }
        return result;
    }

    private static List<TaskInstanceDocument> prioritySorted(List<TaskInstanceDocument> tasks) {
        return tasks.stream()
                .sorted(Comparator
                        .comparingInt(BatchDispatchService::priorityTier)
                        .thenComparing(t -> t.getScheduledEnd() != null ? t.getScheduledEnd() : Instant.MAX))
                .toList();
    }

    private static int priorityTier(TaskInstanceDocument task) {
        if (task.getPriority() == null) return 3;
        return switch (task.getPriority().toLowerCase()) {
            case "critical", "emergency" -> 0;
            case "high" -> 1;
            case "medium" -> 2;
            default -> 3;
        };
    }
}
