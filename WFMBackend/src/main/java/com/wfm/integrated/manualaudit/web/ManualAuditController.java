package com.wfm.integrated.manualaudit.web;

import com.wfm.integrated.manualaudit.ManualAuditService;
import com.wfm.integrated.security.TokenPrincipal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ManualAuditController {

    private final ManualAuditService manualAuditService;

    public ManualAuditController(ManualAuditService manualAuditService) {
        this.manualAuditService = manualAuditService;
    }

    @GetMapping("/audit/manual-queue")
    public Map<String, Object> listQueue(
            @RequestParam(defaultValue = "default") String tenant_id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        String tenant = resolveTenant(tenant_id, principal);
        List<Map<String, Object>> items = manualAuditService.listQueue(tenant);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        body.put("count", items.size());
        return body;
    }

    @GetMapping("/audit/manual-queue/{taskId}")
    public Map<String, Object> getItem(
            @PathVariable String taskId,
            @RequestParam(defaultValue = "default") String tenant_id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        return manualAuditService.getQueueItem(taskId, resolveTenant(tenant_id, principal));
    }

    @GetMapping("/audit/manual-queue/{taskId}/decisions")
    public Map<String, Object> listDecisions(@PathVariable String taskId) {
        List<Map<String, Object>> decisions = manualAuditService.listDecisions(taskId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("decisions", decisions);
        body.put("count", decisions.size());
        return body;
    }

    /**
     * Body: decision (approved|rejected|retake_requested), reason (required), actor?
     */
    @PostMapping("/audit/manual-queue/{taskId}/decide")
    public Map<String, Object> decide(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "default") String tenant_id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        String tenant = resolveTenant(tenant_id, principal);
        if (body != null) {
            String bodyTenant = str(body, "tenant_id", "tenantId");
            if (bodyTenant != null && !bodyTenant.isBlank()) {
                tenant = bodyTenant;
            }
        }
        String actor = str(body, "actor");
        if ((actor == null || actor.isBlank()) && principal != null && principal.username() != null) {
            actor = principal.username();
        }
        return manualAuditService.decide(
                taskId,
                tenant,
                str(body, "decision"),
                str(body, "reason"),
                actor);
    }

    private static String resolveTenant(String tenantParam, TokenPrincipal principal) {
        if (tenantParam != null && !tenantParam.isBlank() && !"default".equals(tenantParam)) {
            return tenantParam;
        }
        if (principal != null && principal.tenantId() != null && !principal.tenantId().isBlank()) {
            return principal.tenantId();
        }
        return tenantParam != null && !tenantParam.isBlank() ? tenantParam : "default";
    }

    private static String str(Map<String, Object> body, String... keys) {
        if (body == null) {
            return null;
        }
        for (String key : keys) {
            Object v = body.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v);
            }
        }
        return null;
    }
}
