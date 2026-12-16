package com.wfm.integrated.integration.planning.web;

import com.wfm.integrated.integration.planning.PlanReadyEvent;
import com.wfm.integrated.integration.planning.PlanningCoordinationService;
import com.wfm.integrated.integration.planning.PlanningWorkflowAdvanceService;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhaseMapper;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.TaskInstanceResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/integration/planner")
public class PlannerWebhookController {

    private final PlanningCoordinationService planningCoordinationService;
    private final PlanningWorkflowAdvanceService planningWorkflowAdvanceService;

    public PlannerWebhookController(
            PlanningCoordinationService planningCoordinationService,
            PlanningWorkflowAdvanceService planningWorkflowAdvanceService) {
        this.planningCoordinationService = planningCoordinationService;
        this.planningWorkflowAdvanceService = planningWorkflowAdvanceService;
    }

    /**
     * Inbound callback when an external planner has a plan/BoM ready.
     *
     * <p>Accepted JSON fields (camelCase or snake_case): {@code workOrderId}/{@code work_order_id},
     * {@code taskId}/{@code task_id}, {@code planRef}/{@code plan_ref}, {@code bomRef}/{@code bom_ref},
     * {@code planVersion}/{@code plan_version}, {@code approvalStatus}/{@code approval_status},
     * {@code tenantId}/{@code tenant_id}, optional {@code metadata}.
     */
    @PostMapping("/plan-ready")
    public ResponseEntity<Map<String, Object>> onPlanReady(@RequestBody Map<String, Object> payload) {
        PlanReadyEvent event = toEvent(payload);
        TaskInstanceDocument task = planningCoordinationService.onPlanReady(event);
        String approval =
                event.approvalStatus() == null
                        ? "approved"
                        : event.approvalStatus().trim().toLowerCase();
        TaskInstanceResponse advanced = null;
        if ("approved".equals(approval)) {
            advanced = planningWorkflowAdvanceService.advanceAfterPlanReady(task);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("taskId", task.getId());
        body.put("workOrderId", task.getOrderId());
        if (advanced != null) {
            body.put("workflowAdvanced", true);
            body.put("status", advanced.status());
            body.put(
                    "operationalPhase",
                    advanced.operationalPhase() != null
                            ? advanced.operationalPhase()
                            : OperationalPhaseMapper.effectivePhase(
                                    task.getOperationalPhase(), advanced.status()));
        } else {
            body.put("status", task.getStatus());
            body.put(
                    "operationalPhase",
                    OperationalPhaseMapper.effectivePhase(task.getOperationalPhase(), task.getStatus()));
        }
        body.put("approvalStatus", event.approvalStatus());
        return ResponseEntity.ok(body);
    }

    static PlanReadyEvent toEvent(Map<String, Object> payload) {
        if (payload == null) {
            payload = Map.of();
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> metadata =
                payload.get("metadata") instanceof Map<?, ?> m
                        ? (Map<String, Object>) m
                        : Map.of();
        return new PlanReadyEvent(
                str(payload, "workOrderId", "work_order_id"),
                str(payload, "taskId", "task_id"),
                str(payload, "tenantId", "tenant_id"),
                str(payload, "planRef", "plan_ref"),
                str(payload, "bomRef", "bom_ref"),
                str(payload, "planVersion", "plan_version"),
                str(payload, "approvalStatus", "approval_status"),
                metadata);
    }

    private static String str(Map<String, Object> payload, String camel, String snake) {
        Object v = payload.get(camel);
        if (v == null) {
            v = payload.get(snake);
        }
        return v == null ? null : String.valueOf(v);
    }
}
