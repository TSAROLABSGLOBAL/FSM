package com.wfm.integrated.evidenceaudit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "wfm.integration.evidence-audit")
public record EvidenceAuditProperties(
        /** When false, audits auto-PASS and never block completion. */
        @DefaultValue("false") boolean enabled,
        /** local = in-process vision TaskEvaluationService; http = remote auditor. */
        @DefaultValue("local") String provider,
        Http http) {

    public EvidenceAuditProperties {
        if (provider == null || provider.isBlank()) {
            provider = "local";
        }
        if (http == null) {
            http = new Http(null, null);
        }
    }

    public record Http(String baseUrl, String auditPath) {
        public Http {
            if (auditPath == null || auditPath.isBlank()) {
                auditPath = "/api/v1/evidence-audit/tasks/{taskId}";
            }
        }
    }
}
