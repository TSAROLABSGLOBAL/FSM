package com.wfm.integrated.integration.documents.web;

import com.wfm.integrated.integration.documents.PlanningDocumentService;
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
public class PlanningDocumentController {

    private final PlanningDocumentService planningDocumentService;

    public PlanningDocumentController(PlanningDocumentService planningDocumentService) {
        this.planningDocumentService = planningDocumentService;
    }

    /**
     * Attach a planning document reference to a task. Filename must match configured nomenclature
     * when validation is enabled.
     *
     * <p>Body: {@code filename}, optional {@code external_ref}, {@code document_type}, {@code
     * tenant_id}.
     */
    @PostMapping("/task-instances/{taskId}/planning-documents")
    public Map<String, Object> attach(
            @PathVariable String taskId,
            @RequestBody Map<String, Object> body,
            @RequestParam(defaultValue = "default") String tenant_id,
            @AuthenticationPrincipal TokenPrincipal principal) {
        String filename = str(body, "filename");
        String externalRef = str(body, "external_ref", "externalRef");
        String docType = str(body, "document_type", "documentType");
        String tenant = str(body, "tenant_id", "tenantId");
        if (tenant == null || tenant.isBlank()) {
            tenant = tenant_id;
        }
        String uploadedBy = principal != null ? principal.userId() : "system";
        return planningDocumentService.attachPlanningDocument(
                taskId, tenant, filename, externalRef, docType, uploadedBy);
    }

    @GetMapping("/task-instances/{taskId}/planning-documents")
    public Map<String, Object> list(@PathVariable String taskId) {
        List<Map<String, Object>> docs = planningDocumentService.listPlanningDocuments(taskId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("documents", docs);
        out.put("count", docs.size());
        return out;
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
