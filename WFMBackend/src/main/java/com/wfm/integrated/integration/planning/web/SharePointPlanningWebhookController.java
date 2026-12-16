package com.wfm.integrated.integration.planning.web;

import com.wfm.integrated.integration.planning.SharePointPlanningIngestService;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound webhook when SharePoint (or a middleware) registers an {@code _approved} planning
 * document for a WFM task.
 */
@RestController
@RequestMapping("/integration/sharepoint")
public class SharePointPlanningWebhookController {

    private final SharePointPlanningIngestService ingestService;

    public SharePointPlanningWebhookController(SharePointPlanningIngestService ingestService) {
        this.ingestService = ingestService;
    }

    @PostMapping("/planning-uploaded")
    public ResponseEntity<Map<String, Object>> onPlanningUploaded(@RequestBody Map<String, Object> payload) {
        String taskId = str(payload, "taskId", "task_id");
        String tenantId = str(payload, "tenantId", "tenant_id");
        String filename = str(payload, "filename", "fileName", "name");
        String externalRef = str(payload, "externalRef", "external_ref", "path", "url");
        Map<String, Object> body =
                ingestService.ingestUploadedDocument(taskId, tenantId, filename, externalRef);
        return ResponseEntity.ok(body);
    }

    private static String str(Map<String, Object> payload, String... keys) {
        if (payload == null) {
            return null;
        }
        for (String key : keys) {
            Object v = payload.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v);
            }
        }
        return null;
    }
}
