package com.wfm.integrated.agent.service;

import com.wfm.integrated.agent.domain.AiRecommendationDocument;
import com.wfm.integrated.agent.repository.AiRecommendationRepository;
import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.security.SecuritySupport;
import com.wfm.integrated.vendor.service.VendorService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecommendationApprovalService {

    public static final String ENTITY_APPOINTMENT = "APPOINTMENT";
    public static final String ENTITY_TASK = "TASK";

    private final AiRecommendationRepository recommendationRepository;
    private final SchedulingService schedulingService;
    private final VendorService vendorService;
    private final TaskInstanceRepository taskInstanceRepository;
    private final AiDecisionLogService decisionLogService;

    public RecommendationApprovalService(
            AiRecommendationRepository recommendationRepository,
            SchedulingService schedulingService,
            VendorService vendorService,
            TaskInstanceRepository taskInstanceRepository,
            AiDecisionLogService decisionLogService) {
        this.recommendationRepository = recommendationRepository;
        this.schedulingService = schedulingService;
        this.vendorService = vendorService;
        this.taskInstanceRepository = taskInstanceRepository;
        this.decisionLogService = decisionLogService;
    }

    @Transactional
    public AppointmentDocument approveAppointmentRecommendation(String recommendationId) {
        AiRecommendationDocument rec = loadPending(recommendationId);
        if (!ENTITY_APPOINTMENT.equals(rec.getEntityType())) {
            throw new BusinessRuleViolationException("Recommendation is not for an appointment");
        }
        String userId = SecuritySupport.userId();
        AppointmentDocument appt =
                schedulingService.assign(rec.getEntityId(), rec.getTechnicianId(), userId, false);
        markApproved(rec, userId);
        rejectSiblings(rec);
        decisionLogService.logDecision(
                SecuritySupport.tenantId(),
                rec.getEntityType(),
                rec.getEntityId(),
                Map.of("recommendationId", recommendationId),
                null,
                Map.of("action", "APPROVED", "technicianId", rec.getTechnicianId()),
                0,
                "APPROVED",
                userId);
        return appt;
    }

    @Transactional
    public Map<String, Object> approveTaskRecommendation(String recommendationId) {
        AiRecommendationDocument rec = loadPending(recommendationId);
        if (!ENTITY_TASK.equals(rec.getEntityType())) {
            throw new BusinessRuleViolationException("Recommendation is not for a task");
        }
        String userId = SecuritySupport.userId();
        TaskInstanceDocument task =
                taskInstanceRepository
                        .findById(rec.getEntityId())
                        .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        vendorService.assignTask(rec.getEntityId(), rec.getTechnicianId());
        task.setAssignedTechnicianId(rec.getTechnicianId());
        task.setStatus("assigned");
        task.setUpdatedAt(Instant.now());
        taskInstanceRepository.save(task);
        markApproved(rec, userId);
        rejectSiblings(rec);
        decisionLogService.logDecision(
                SecuritySupport.tenantId(),
                rec.getEntityType(),
                rec.getEntityId(),
                Map.of("recommendationId", recommendationId),
                null,
                Map.of("action", "APPROVED", "technicianId", rec.getTechnicianId()),
                0,
                "APPROVED",
                userId);
        return Map.of("taskId", rec.getEntityId(), "technicianId", rec.getTechnicianId(), "status", "assigned");
    }

    @Transactional
    public AiRecommendationDocument reject(String recommendationId, String reason) {
        AiRecommendationDocument rec = loadPending(recommendationId);
        rec.setStatus("REJECTED");
        rec.setRejectedBy(SecuritySupport.userId());
        rec.setRejectionReason(reason);
        rec.setUpdatedAt(Instant.now());
        rec = recommendationRepository.save(rec);
        decisionLogService.logDecision(
                SecuritySupport.tenantId(),
                rec.getEntityType(),
                rec.getEntityId(),
                Map.of("recommendationId", recommendationId, "reason", reason != null ? reason : ""),
                null,
                Map.of("action", "REJECTED"),
                0,
                "REJECTED",
                SecuritySupport.userId());
        return rec;
    }

    private AiRecommendationDocument loadPending(String recommendationId) {
        AiRecommendationDocument rec =
                recommendationRepository
                        .findById(recommendationId)
                        .orElseThrow(() -> new ResourceNotFoundException("Recommendation not found"));
        if (!"PENDING".equals(rec.getStatus())) {
            throw new BusinessRuleViolationException("Recommendation is not pending");
        }
        return rec;
    }

    private void markApproved(AiRecommendationDocument rec, String userId) {
        rec.setStatus("APPROVED");
        rec.setApprovedBy(userId);
        rec.setUpdatedAt(Instant.now());
        recommendationRepository.save(rec);
    }

    private void rejectSiblings(AiRecommendationDocument approved) {
        List<AiRecommendationDocument> siblings =
                recommendationRepository.findByEntityTypeAndEntityIdAndStatusOrderByRankAsc(
                        approved.getEntityType(), approved.getEntityId(), "PENDING");
        for (AiRecommendationDocument s : siblings) {
            if (!s.getId().equals(approved.getId())) {
                s.setStatus("REJECTED");
                s.setRejectionReason("Superseded by approved recommendation");
                s.setUpdatedAt(Instant.now());
                recommendationRepository.save(s);
            }
        }
    }
}
