package com.wfm.integrated.agent.service;

import com.wfm.integrated.agent.agent.SchedulingIntelligenceAgent;
import com.wfm.integrated.agent.agent.SchedulingIntelligenceAgent.AgentRecommendation;
import com.wfm.integrated.agent.config.AiProperties;
import com.wfm.integrated.agent.domain.AiRecommendationDocument;
import com.wfm.integrated.agent.event.AgentDomainEventPublisher;
import com.wfm.integrated.agent.event.AgentRecommendationGeneratedEvent;
import com.wfm.integrated.agent.repository.AiRecommendationRepository;
import com.wfm.integrated.agent.tool.SchedulingCandidateService;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.scheduling.service.SchedulingService;
import com.wfm.integrated.security.SecuritySupport;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgentOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestrationService.class);

    private final AiProperties aiProperties;
    private final SchedulingIntelligenceAgent schedulingAgent;
    private final SchedulingCandidateService candidateService;
    private final AiRecommendationRepository recommendationRepository;
    private final AiDecisionLogService decisionLogService;
    private final SchedulingTelemetryService telemetryService;
    private final AgentDomainEventPublisher eventPublisher;
    private final SchedulingService schedulingService;
    private final TechnicianRepository technicianRepository;

    public AgentOrchestrationService(
            AiProperties aiProperties,
            SchedulingIntelligenceAgent schedulingAgent,
            SchedulingCandidateService candidateService,
            AiRecommendationRepository recommendationRepository,
            AiDecisionLogService decisionLogService,
            SchedulingTelemetryService telemetryService,
            AgentDomainEventPublisher eventPublisher,
            SchedulingService schedulingService,
            TechnicianRepository technicianRepository) {
        this.aiProperties = aiProperties;
        this.schedulingAgent = schedulingAgent;
        this.candidateService = candidateService;
        this.recommendationRepository = recommendationRepository;
        this.decisionLogService = decisionLogService;
        this.telemetryService = telemetryService;
        this.eventPublisher = eventPublisher;
        this.schedulingService = schedulingService;
        this.technicianRepository = technicianRepository;
    }

    @Transactional
    public Map<String, Object> generateAppointmentRecommendations(String appointmentId) {
        if (!aiProperties.isRecommendMode()) {
            throw new IllegalStateException("AI recommendations require RECOMMEND mode");
        }
        long start = System.currentTimeMillis();
        List<Map<String, Object>> heuristicSuggestions = schedulingService.getSuggestions(appointmentId, 5);
        SchedulingCandidateService.AppointmentContext ctx = candidateService.loadAppointmentContext(appointmentId);
        telemetryService.capture(
                RecommendationApprovalService.ENTITY_APPOINTMENT,
                appointmentId,
                buildTelemetryFeatures(ctx));
        List<AgentRecommendation> agentRecs = schedulingAgent.recommendForAppointment(ctx);
        String batchId = IdGenerator.newId();
        List<AiRecommendationDocument> saved = persistRecommendations(
                RecommendationApprovalService.ENTITY_APPOINTMENT,
                appointmentId,
                batchId,
                agentRecs);
        long latency = System.currentTimeMillis() - start;
        Map<String, Object> heuristicTop =
                heuristicSuggestions.isEmpty() ? null : heuristicSuggestions.get(0);
        Map<String, Object> agentTop = agentRecs.isEmpty() ? null : toMap(agentRecs.get(0), saved.get(0).getId());
        decisionLogService.logDecision(
                SecuritySupport.tenantId(),
                RecommendationApprovalService.ENTITY_APPOINTMENT,
                appointmentId,
                Map.of("appointmentId", appointmentId),
                heuristicTop,
                agentTop,
                latency,
                "GENERATED",
                SecuritySupport.userId());
        eventPublisher.recommendationGenerated(
                new AgentRecommendationGeneratedEvent(
                        batchId,
                        RecommendationApprovalService.ENTITY_APPOINTMENT,
                        appointmentId,
                        SecuritySupport.tenantId(),
                        saved.size()));
        return Map.of(
                "batchId", batchId,
                "entityType", RecommendationApprovalService.ENTITY_APPOINTMENT,
                "entityId", appointmentId,
                "recommendations", saved.stream().map(this::toResponse).toList(),
                "latencyMs", latency,
                "llmAvailable", isLlmAvailable(agentRecs));
    }

    @Transactional
    public Map<String, Object> generateTaskRecommendations(String taskId) {
        if (!aiProperties.isRecommendMode()) {
            throw new IllegalStateException("AI recommendations require RECOMMEND mode");
        }
        long start = System.currentTimeMillis();
        SchedulingCandidateService.TaskContext ctx =
                candidateService.loadTaskContext(taskId, SecuritySupport.tenantId());
        telemetryService.capture(
                RecommendationApprovalService.ENTITY_TASK, taskId, buildTelemetryFeatures(ctx));
        List<AgentRecommendation> agentRecs = schedulingAgent.recommendForTask(ctx);
        String batchId = IdGenerator.newId();
        List<AiRecommendationDocument> saved =
                persistRecommendations(RecommendationApprovalService.ENTITY_TASK, taskId, batchId, agentRecs);
        long latency = System.currentTimeMillis() - start;
        decisionLogService.logDecision(
                SecuritySupport.tenantId(),
                RecommendationApprovalService.ENTITY_TASK,
                taskId,
                Map.of("taskId", taskId),
                null,
                agentRecs.isEmpty() ? null : toMap(agentRecs.get(0), saved.get(0).getId()),
                latency,
                "GENERATED",
                SecuritySupport.userId());
        eventPublisher.recommendationGenerated(
                new AgentRecommendationGeneratedEvent(
                        batchId,
                        RecommendationApprovalService.ENTITY_TASK,
                        taskId,
                        SecuritySupport.tenantId(),
                        saved.size()));
        return Map.of(
                "batchId", batchId,
                "entityType", RecommendationApprovalService.ENTITY_TASK,
                "entityId", taskId,
                "recommendations", saved.stream().map(this::toResponse).toList(),
                "latencyMs", latency);
    }

    @Async
    public void runShadowComparisonForAppointment(String appointmentId, List<Map<String, Object>> heuristicSuggestions) {
        if (!aiProperties.isShadowMode()) {
            return;
        }
        try {
            SchedulingCandidateService.AppointmentContext ctx = candidateService.loadAppointmentContext(appointmentId);
            List<AgentRecommendation> agentRecs = schedulingAgent.recommendForAppointment(ctx);
            Map<String, Object> heuristicTop =
                    heuristicSuggestions != null && !heuristicSuggestions.isEmpty()
                            ? heuristicSuggestions.get(0)
                            : null;
            Map<String, Object> agentTop =
                    agentRecs.isEmpty()
                            ? null
                            : Map.of(
                                    "technicianId", agentRecs.get(0).technicianId(),
                                    "score", agentRecs.get(0).score(),
                                    "confidence", agentRecs.get(0).confidence());
            if (aiProperties.shadow().logHeuristicDelta() && heuristicTop != null && agentTop != null) {
                String hTech = String.valueOf(heuristicTop.get("technicianId"));
                String aTech = String.valueOf(agentTop.get("technicianId"));
                if (!hTech.equals(aTech)) {
                    log.info(
                            "AI shadow delta for appointment {}: heuristic={} agent={}",
                            appointmentId,
                            hTech,
                            aTech);
                }
            }
            decisionLogService.logDecision(
                    SecuritySupport.tenantId(),
                    RecommendationApprovalService.ENTITY_APPOINTMENT,
                    appointmentId,
                    Map.of("shadow", true),
                    heuristicTop,
                    agentTop,
                    0,
                    "SHADOW",
                    "system");
        } catch (Exception ex) {
            log.warn("Shadow comparison failed for appointment {}: {}", appointmentId, ex.getMessage());
        }
    }

    @Async
    public void runShadowComparisonForTask(String taskId, String assignedTechnicianId) {
        if (!aiProperties.isShadowMode()) {
            return;
        }
        try {
            SchedulingCandidateService.TaskContext ctx =
                    candidateService.loadTaskContext(taskId, SecuritySupport.tenantId());
            List<AgentRecommendation> agentRecs = schedulingAgent.recommendForTask(ctx);
            Map<String, Object> agentTop =
                    agentRecs.isEmpty()
                            ? null
                            : Map.of("technicianId", agentRecs.get(0).technicianId());
            Map<String, Object> actual =
                    assignedTechnicianId != null
                            ? Map.of("technicianId", assignedTechnicianId)
                            : null;
            if (aiProperties.shadow().logHeuristicDelta() && actual != null && agentTop != null) {
                String aTech = String.valueOf(agentTop.get("technicianId"));
                if (!assignedTechnicianId.equals(aTech)) {
                    log.info(
                            "AI shadow delta for task {}: assigned={} agent={}",
                            taskId,
                            assignedTechnicianId,
                            aTech);
                }
            }
            decisionLogService.logDecision(
                    SecuritySupport.tenantId(),
                    RecommendationApprovalService.ENTITY_TASK,
                    taskId,
                    Map.of("shadow", true),
                    actual,
                    agentTop,
                    0,
                    "SHADOW",
                    "system");
        } catch (Exception ex) {
            log.warn("Shadow comparison failed for task {}: {}", taskId, ex.getMessage());
        }
    }

    public List<Map<String, Object>> listRecommendations(String entityType, String entityId) {
        return recommendationRepository.findByEntityTypeAndEntityIdOrderByRankAsc(entityType, entityId).stream()
                .map(this::toResponse)
                .toList();
    }

    public Map<String, Object> getRecommendation(String recommendationId) {
        AiRecommendationDocument doc =
                recommendationRepository
                        .findById(recommendationId)
                        .orElseThrow(
                                () ->
                                        new com.wfm.integrated.common.exception.ResourceNotFoundException(
                                                "Recommendation not found"));
        return toResponse(doc);
    }

    public Map<String, Object> health() {
        Map<String, Object> health = new LinkedHashMap<>();
        health.put("enabled", aiProperties.enabled());
        health.put("mode", aiProperties.mode().name());
        health.put("active", aiProperties.isActive());
        health.put("recommendMode", aiProperties.isRecommendMode());
        return health;
    }

    private List<AiRecommendationDocument> persistRecommendations(
            String entityType, String entityId, String batchId, List<AgentRecommendation> recs) {
        recommendationRepository
                .findByEntityTypeAndEntityIdAndStatusOrderByRankAsc(entityType, entityId, "PENDING")
                .forEach(
                        old -> {
                            old.setStatus("REJECTED");
                            old.setRejectionReason("Superseded by new batch");
                            old.setUpdatedAt(Instant.now());
                            recommendationRepository.save(old);
                        });
        List<AiRecommendationDocument> saved = new ArrayList<>();
        for (AgentRecommendation rec : recs) {
            AiRecommendationDocument doc = new AiRecommendationDocument();
            doc.setTenantId(SecuritySupport.tenantId());
            doc.setEntityType(entityType);
            doc.setEntityId(entityId);
            doc.setTechnicianId(rec.technicianId());
            doc.setRank(rec.rank());
            doc.setConfidence(rec.confidence());
            doc.setScore(rec.score());
            doc.setRationale(rec.rationale());
            doc.setScoreBreakdown(rec.scoreBreakdown());
            doc.setFactors(rec.factors());
            doc.setSource(rec.source());
            doc.setStatus("PENDING");
            doc.setBatchId(batchId);
            saved.add(recommendationRepository.saveNew(doc));
        }
        return saved;
    }

    private Map<String, Object> toResponse(AiRecommendationDocument doc) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("recommendationId", doc.getId());
        row.put("technicianId", doc.getTechnicianId());
        technicianRepository
                .findById(doc.getTechnicianId())
                .ifPresent(t -> row.put("technicianName", t.getName()));
        row.put("rank", doc.getRank());
        row.put("confidence", doc.getConfidence());
        row.put("score", doc.getScore());
        row.put("rationale", doc.getRationale());
        row.put("scoreBreakdown", doc.getScoreBreakdown());
        row.put("factors", doc.getFactors());
        row.put("source", doc.getSource());
        row.put("status", doc.getStatus());
        row.put("batchId", doc.getBatchId());
        row.put("entityType", doc.getEntityType());
        row.put("entityId", doc.getEntityId());
        return row;
    }

    private Map<String, Object> toMap(AgentRecommendation rec, String recommendationId) {
        Map<String, Object> m = new HashMap<>();
        m.put("recommendationId", recommendationId);
        m.put("technicianId", rec.technicianId());
        m.put("score", rec.score());
        m.put("confidence", rec.confidence());
        m.put("rank", rec.rank());
        return m;
    }

    private boolean isLlmAvailable(List<AgentRecommendation> recs) {
        return recs.stream().anyMatch(r -> "AI".equals(r.source()));
    }

    private Map<String, Object> buildTelemetryFeatures(SchedulingCandidateService.AppointmentContext ctx) {
        Map<String, Object> f = new HashMap<>();
        f.put("requiredSkills", ctx.appointment().getRequiredSkills());
        f.put("durationMinutes", ctx.appointment().getDurationMinutes());
        f.put("candidateCount", ctx.candidates().size());
        return f;
    }

    private Map<String, Object> buildTelemetryFeatures(SchedulingCandidateService.TaskContext ctx) {
        Map<String, Object> f = new HashMap<>();
        f.put("requiredSkills", ctx.requiredSkills());
        f.put("priority", ctx.task().getPriority());
        f.put("candidateCount", ctx.candidates().size());
        return f;
    }
}
