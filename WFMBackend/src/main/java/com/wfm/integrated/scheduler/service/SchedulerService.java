package com.wfm.integrated.scheduler.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.scheduler.domain.AnalystDocument;
import com.wfm.integrated.scheduler.domain.JobDocument;
import com.wfm.integrated.scheduler.engine.SchedulerEngine;
import com.wfm.integrated.scheduler.repository.AnalystRepository;
import com.wfm.integrated.scheduler.repository.JobRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class SchedulerService {

    private final JobRepository jobRepository;
    private final AnalystRepository analystRepository;
    private final SchedulerEngine schedulerEngine;

    public SchedulerService(
            JobRepository jobRepository,
            AnalystRepository analystRepository,
            SchedulerEngine schedulerEngine) {
        this.jobRepository = jobRepository;
        this.analystRepository = analystRepository;
        this.schedulerEngine = schedulerEngine;
    }

    public JobDocument createJob(JobDocument doc, String tenantId, String userId) {
        if (doc.getTasks() == null || doc.getTasks().isEmpty()) {
            throw new BusinessRuleViolationException("Job must have at least one task");
        }
        doc.setTenantId(tenantId);
        doc.setCreatedBy(userId);
        doc.setUpdatedBy(userId);
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        if (doc.getStatus() == null) {
            doc.setStatus("pending");
        }
        return jobRepository.save(doc);
    }

    public JobDocument getJob(String id, String tenantId) {
        return jobRepository
                .findByIdAndTenant(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found"));
    }

    public List<JobDocument> listJobs(String tenantId, int skip, int limit) {
        return jobRepository.findByTenant(tenantId, skip, limit);
    }

    public JobDocument updateJob(String id, String tenantId, JobDocument patch, String userId) {
        JobDocument existing = getJob(id, tenantId);
        if (patch.getName() != null) {
            existing.setName(patch.getName());
        }
        if (patch.getDescription() != null) {
            existing.setDescription(patch.getDescription());
        }
        if (patch.getTasks() != null) {
            existing.setTasks(patch.getTasks());
        }
        if (patch.getPriority() != null) {
            existing.setPriority(patch.getPriority());
        }
        if (patch.getSlaHours() > 0) {
            existing.setSlaHours(patch.getSlaHours());
        }
        if (patch.getStatus() != null) {
            existing.setStatus(patch.getStatus());
        }
        if (patch.getSchedulingStrategy() != null) {
            existing.setSchedulingStrategy(patch.getSchedulingStrategy());
        }
        existing.setUpdatedBy(userId);
        existing.setUpdatedAt(Instant.now());
        return jobRepository.save(existing);
    }

    public void deleteJob(String id, String tenantId) {
        getJob(id, tenantId);
        jobRepository.deleteById(id);
    }

    public Map<String, Object> scheduleJob(String id, String tenantId) {
        JobDocument job = getJob(id, tenantId);
        List<Map<String, Object>> analystMaps =
                analystRepository.findByTenant(tenantId, 0, 100).stream().map(SchedulerService::toAnalystMap).toList();

        String strategy =
                job.getSchedulingStrategy() != null && !job.getSchedulingStrategy().isBlank()
                        ? job.getSchedulingStrategy()
                        : "skill_based";

        Map<String, Object> schedule =
                schedulerEngine.scheduleJob(toJobMap(job), analystMaps, strategy);
        if (schedule == null) {
            throw new BusinessRuleViolationException("No suitable analyst available for scheduling");
        }

        String analystId = String.valueOf(schedule.get("analyst_id"));
        AnalystDocument analyst = getAnalyst(analystId, tenantId);
        analyst.setCurrentJobCount(analyst.getCurrentJobCount() + 1);
        analyst.setUpdatedAt(Instant.now());
        analystRepository.save(analyst);

        job.setAssignedAnalyst(analystId);
        job.setScheduledStart((Instant) schedule.get("start_time"));
        job.setScheduledEnd((Instant) schedule.get("end_time"));
        job.setStatus("scheduled");
        job.setUpdatedAt(Instant.now());
        jobRepository.save(job);

        Map<String, Object> response = new LinkedHashMap<>(schedule);
        response.put("job_id", job.getId());
        response.put("status", "scheduled");
        response.put("assigned_analyst", analystId);
        return response;
    }

    private static Map<String, Object> toJobMap(JobDocument job) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", job.getId());
        map.put("priority", job.getPriority());
        map.put("sla_hours", job.getSlaHours());
        map.put("tasks", job.getTasks());
        return map;
    }

    private static Map<String, Object> toAnalystMap(AnalystDocument analyst) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", analyst.getId());
        map.put("name", analyst.getName());
        map.put("status", analyst.getStatus());
        map.put("current_job_count", analyst.getCurrentJobCount());
        map.put("max_concurrent_jobs", analyst.getMaxConcurrentJobs());
        map.put("skills", analyst.getSkills());
        map.put("schedule", analyst.getSchedule());
        return map;
    }

    public AnalystDocument createAnalyst(AnalystDocument doc, String tenantId, String userId) {
        if (analystRepository.findByEmailAndTenant(doc.getEmail(), tenantId).isPresent()) {
            throw new BusinessRuleViolationException("Analyst email already exists for tenant");
        }
        doc.setTenantId(tenantId);
        doc.setCreatedBy(userId);
        doc.setUpdatedBy(userId);
        doc.setCreatedAt(Instant.now());
        doc.setUpdatedAt(Instant.now());
        return analystRepository.save(doc);
    }

    public AnalystDocument getAnalyst(String id, String tenantId) {
        return analystRepository
                .findByIdAndTenant(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Analyst not found"));
    }

    public List<AnalystDocument> listAnalysts(String tenantId, int skip, int limit) {
        return analystRepository.findByTenant(tenantId, skip, limit);
    }

    public AnalystDocument updateAnalyst(String id, String tenantId, AnalystDocument patch, String userId) {
        AnalystDocument existing = getAnalyst(id, tenantId);
        if (patch.getName() != null) {
            existing.setName(patch.getName());
        }
        if (patch.getEmail() != null) {
            existing.setEmail(patch.getEmail());
        }
        if (patch.getSkills() != null) {
            existing.setSkills(patch.getSkills());
        }
        if (patch.getAvailability() != null) {
            existing.setAvailability(patch.getAvailability());
        }
        if (patch.getMaxConcurrentJobs() > 0) {
            existing.setMaxConcurrentJobs(patch.getMaxConcurrentJobs());
        }
        if (patch.getStatus() != null) {
            existing.setStatus(patch.getStatus());
        }
        existing.setUpdatedBy(userId);
        existing.setUpdatedAt(Instant.now());
        return analystRepository.save(existing);
    }

    public void deleteAnalyst(String id, String tenantId) {
        getAnalyst(id, tenantId);
        analystRepository.deleteById(id);
    }

    public Map<String, Object> orderJobsSummary(String orderId, String tenantId) {
        List<JobDocument> related =
                jobRepository.findByTenant(tenantId, 0, 1000).stream()
                        .filter(j -> orderId.equals(j.getOrderId()))
                        .toList();
        Map<String, Integer> statusCounts = new HashMap<>();
        int assigned = 0;
        for (JobDocument j : related) {
            statusCounts.merge(j.getStatus() != null ? j.getStatus() : "unknown", 1, Integer::sum);
            if (j.getAssignedAnalyst() != null && !j.getAssignedAnalyst().isBlank()) {
                assigned++;
            }
        }
        return Map.of(
                "order_id", orderId,
                "total_jobs", related.size(),
                "status_counts", statusCounts,
                "assignment",
                Map.of("assigned", assigned, "unassigned", related.size() - assigned),
                "jobs", related);
    }
}
