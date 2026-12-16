package com.wfm.integrated.bpmn.worker;

import com.wfm.integrated.evidenceaudit.EvidenceAuditClient;
import com.wfm.integrated.evidenceaudit.EvidenceAuditResult;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EvidenceAuditServiceTaskHandler implements BpmnServiceTaskHandler {

    private final EvidenceAuditClient evidenceAuditClient;

    public EvidenceAuditServiceTaskHandler(
            @Autowired(required = false) EvidenceAuditClient evidenceAuditClient) {
        this.evidenceAuditClient = evidenceAuditClient;
    }

    @Override
    public String topic() {
        return "wfm.evidenceaudit";
    }

    @Override
    public Map<String, Object> execute(BpmnServiceTaskContext context) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (evidenceAuditClient == null || context.relatedTask() == null) {
            out.put("evidence_audit_skipped", true);
            out.put("evidence_audit_decision", "PASS");
            out.put("evidenceAuditDecision", "PASS");
            return out;
        }
        EvidenceAuditResult result =
                evidenceAuditClient.audit(context.relatedTask().getId(), context.tenantId());
        out.put("evidence_audit_decision", result.decision().name());
        out.put("evidenceAuditDecision", result.decision().name());
        out.put("evidence_audit_can_complete", result.canComplete());
        out.put("evidence_audit_message", result.message());
        return out;
    }
}
