package com.wfm.integrated.evidenceaudit;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import java.util.Locale;
import java.util.Map;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** HTTP adapter for an external evidence-audit service. */
public final class HttpEvidenceAuditClient implements EvidenceAuditClient {

    private final RestClient restClient;
    private final String auditPathTemplate;

    public HttpEvidenceAuditClient(RestClient.Builder builder, EvidenceAuditProperties.Http http) {
        String base = http.baseUrl() != null ? http.baseUrl().replaceAll("/$", "") : "";
        this.restClient = builder.baseUrl(base).build();
        this.auditPathTemplate =
                http.auditPath() != null ? http.auditPath() : "/api/v1/evidence-audit/tasks/{taskId}";
    }

    @Override
    @SuppressWarnings("unchecked")
    public EvidenceAuditResult audit(String taskId, String tenantId) {
        String path = auditPathTemplate.replace("{taskId}", taskId);
        try {
            Map<String, Object> body =
                    restClient
                            .post()
                            .uri(path)
                            .header("X-Tenant-Id", tenantId != null ? tenantId : "default")
                            .retrieve()
                            .body(Map.class);
            return mapBody(body);
        } catch (RestClientException e) {
            throw new DownstreamServiceException("Remote evidence audit failed: " + e.getMessage(), 502);
        }
    }

    static EvidenceAuditResult mapBody(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return EvidenceAuditResult.autoPass();
        }
        String decisionRaw =
                String.valueOf(body.getOrDefault("decision", body.getOrDefault("status", "PASS")));
        String normalized = decisionRaw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        if ("SUPERVISOR_REVIEW".equals(normalized) || "LOW_CONFIDENCE".equals(normalized)) {
            normalized = EvidenceAuditDecision.LOW_CONFIDENCE.name();
        }
        EvidenceAuditDecision decision;
        try {
            decision = EvidenceAuditDecision.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            decision =
                    Boolean.TRUE.equals(body.get("pass")) || Boolean.TRUE.equals(body.get("canComplete"))
                            ? EvidenceAuditDecision.PASS
                            : EvidenceAuditDecision.FAIL;
        }
        boolean canComplete =
                decision == EvidenceAuditDecision.PASS
                        && !Boolean.FALSE.equals(body.get("canComplete"));
        Integer confidence = null;
        Object c = body.get("confidenceScore");
        if (c == null) {
            c = body.get("confidence_score");
        }
        if (c instanceof Number n) {
            confidence = n.intValue();
        }
        String message = body.get("message") != null ? String.valueOf(body.get("message")) : null;
        boolean supervisor =
                decision == EvidenceAuditDecision.LOW_CONFIDENCE
                        || Boolean.TRUE.equals(body.get("requiresSupervisorReview"));
        return new EvidenceAuditResult(decision, canComplete, supervisor, message, confidence);
    }
}
