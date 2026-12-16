package com.wfm.integrated.scheduling.service;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/**
 * Computes scheduling KPIs from existing task_instances and technicians data.
 * No new tables required; uses columns from V3 migration where available.
 */
@Service
public class SchedulingAnalyticsService {

    private final TaskInstanceRepository taskRepository;
    private final TechnicianRepository technicianRepository;

    public SchedulingAnalyticsService(
            TaskInstanceRepository taskRepository,
            TechnicianRepository technicianRepository) {
        this.taskRepository = taskRepository;
        this.technicianRepository = technicianRepository;
    }

    public record SchedulingKpiResult(
            double slaCompliancePct,
            double technicianUtilizationPct,
            double mttrHours,
            double assignmentSuccessRate,
            Map<String, Long> pendingTasksByPriority) {}

    public SchedulingKpiResult computeKpis(Instant from, Instant to, String tenantId) {
        return new SchedulingKpiResult(
                computeSlaCompliance(from, to, tenantId),
                computeUtilization(tenantId),
                computeMttr(from, to, tenantId),
                computeAssignmentSuccessRate(tenantId),
                computePendingByPriority(tenantId));
    }

    private double computeSlaCompliance(Instant from, Instant to, String tenantId) {
        List<TaskInstanceDocument> completed =
                taskRepository.findByTenantIdAndStatus(tenantId, "completed", Pageable.unpaged());
        List<TaskInstanceDocument> inWindow = completed.stream()
                .filter(t -> t.getActualEnd() != null
                        && !t.getActualEnd().isBefore(from)
                        && !t.getActualEnd().isAfter(to)
                        && t.getScheduledEnd() != null)
                .toList();
        if (inWindow.isEmpty()) {
            return 100.0;
        }
        long onTime = inWindow.stream()
                .filter(t -> !t.getActualEnd().isAfter(t.getScheduledEnd()))
                .count();
        return Math.round((double) onTime / inWindow.size() * 1000.0) / 10.0;
    }

    private double computeUtilization(String tenantId) {
        var technicians = technicianRepository.findActive();
        if (technicians.isEmpty()) {
            return 0.0;
        }
        double sum = technicians.stream()
                .mapToDouble(t -> t.getMaxConcurrentTasks() > 0
                        ? (double) t.getCurrentTaskCount() / t.getMaxConcurrentTasks()
                        : 0.0)
                .sum();
        return Math.round(sum / technicians.size() * 1000.0) / 10.0;
    }

    private double computeMttr(Instant from, Instant to, String tenantId) {
        List<TaskInstanceDocument> completed =
                taskRepository.findByTenantIdAndStatus(tenantId, "completed", Pageable.unpaged());
        List<Double> durations = completed.stream()
                .filter(t -> t.getActualStart() != null && t.getActualEnd() != null
                        && !t.getActualEnd().isBefore(from) && !t.getActualEnd().isAfter(to))
                .map(t -> Duration.between(t.getActualStart(), t.getActualEnd()).toMinutes() / 60.0)
                .toList();
        if (durations.isEmpty()) {
            return 0.0;
        }
        double avg = durations.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        return Math.round(avg * 100.0) / 100.0;
    }

    private double computeAssignmentSuccessRate(String tenantId) {
        List<TaskInstanceDocument> all = taskRepository.findByTenantId(tenantId, Pageable.unpaged());
        if (all.isEmpty()) {
            return 0.0;
        }
        long assigned = all.stream().filter(t -> t.getAssignedTechnicianId() != null).count();
        return Math.round((double) assigned / all.size() * 1000.0) / 10.0;
    }

    private Map<String, Long> computePendingByPriority(String tenantId) {
        return taskRepository.findUnassigned(tenantId).stream()
                .collect(Collectors.groupingBy(
                        t -> t.getPriority() != null ? t.getPriority() : "unknown",
                        Collectors.counting()));
    }
}
