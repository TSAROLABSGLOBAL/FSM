package com.wfm.integrated.agent.web;

import com.wfm.integrated.agent.service.AgentOrchestrationService;
import com.wfm.integrated.agent.service.AiDecisionLogService;
import com.wfm.integrated.agent.service.RecommendationApprovalService;
import com.wfm.integrated.scheduling.domain.AppointmentDocument;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
public class AgentRecommendationController {

    private final AgentOrchestrationService orchestrationService;
    private final RecommendationApprovalService approvalService;
    private final AiDecisionLogService decisionLogService;

    public AgentRecommendationController(
            AgentOrchestrationService orchestrationService,
            RecommendationApprovalService approvalService,
            AiDecisionLogService decisionLogService) {
        this.orchestrationService = orchestrationService;
        this.approvalService = approvalService;
        this.decisionLogService = decisionLogService;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return orchestrationService.health();
    }

    @PostMapping("/recommendations/scheduling/appointments/{appointmentId}")
    public Map<String, Object> generateForAppointment(@PathVariable String appointmentId) {
        return orchestrationService.generateAppointmentRecommendations(appointmentId);
    }

    @PostMapping("/recommendations/dispatch/tasks/{taskId}")
    public Map<String, Object> generateForTask(@PathVariable String taskId) {
        return orchestrationService.generateTaskRecommendations(taskId);
    }

    @GetMapping("/recommendations/{recommendationId}")
    public Map<String, Object> getRecommendation(@PathVariable String recommendationId) {
        return orchestrationService.getRecommendation(recommendationId);
    }

    @GetMapping("/recommendations")
    public List<Map<String, Object>> listRecommendations(
            @RequestParam String entityType, @RequestParam String entityId) {
        return orchestrationService.listRecommendations(entityType, entityId);
    }

    @PostMapping("/recommendations/{recommendationId}/approve")
    public Object approve(
            @PathVariable String recommendationId, @RequestBody(required = false) Map<String, Object> body) {
        var rec = orchestrationService.getRecommendation(recommendationId);
        String entityType = String.valueOf(rec.get("entityType"));
        if (RecommendationApprovalService.ENTITY_APPOINTMENT.equals(entityType)) {
            AppointmentDocument appt = approvalService.approveAppointmentRecommendation(recommendationId);
            return appt;
        }
        return approvalService.approveTaskRecommendation(recommendationId);
    }

    @PostMapping("/recommendations/{recommendationId}/reject")
    public Map<String, Object> reject(
            @PathVariable String recommendationId, @RequestBody(required = false) Map<String, Object> body) {
        String reason = body != null && body.get("reason") != null ? String.valueOf(body.get("reason")) : null;
        return Map.of("recommendation", approvalService.reject(recommendationId, reason));
    }

    @GetMapping("/decisions")
    public List<?> decisions(@RequestParam String entityId, @RequestParam(defaultValue = "20") int limit) {
        return decisionLogService.listForEntity(entityId, limit);
    }
}
