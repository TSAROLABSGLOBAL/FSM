package com.wfm.integrated.evidenceaudit;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.vision.service.TaskEvaluationService;
import com.wfm.integrated.vision.web.dto.TaskEvaluationResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** In-process adapter over the vision TaskEvaluationService / DemoVisionProvider stack. */
public final class LocalEvidenceAuditClient implements EvidenceAuditClient {

    private static final Logger log = LoggerFactory.getLogger(LocalEvidenceAuditClient.class);

    private final TaskEvaluationService taskEvaluationService;

    public LocalEvidenceAuditClient(TaskEvaluationService taskEvaluationService) {
        this.taskEvaluationService = taskEvaluationService;
    }

    @Override
    public EvidenceAuditResult audit(String taskId, String tenantId) {
        try {
            TaskEvaluationResponse response =
                    taskEvaluationService.evaluateTask(taskId, tenantId != null ? tenantId : "default");
            return map(response);
        } catch (IOException e) {
            throw new DownstreamServiceException("Evidence AI audit failed: " + e.getMessage(), 502);
        } catch (BusinessRuleViolationException e) {
            // Tasks without a vision profile (e.g. BOM / inventory) — treat as auto PASS.
            log.info(
                    "Evidence audit skipped for task {} (no vision profile): {}",
                    taskId,
                    e.getMessage());
            return EvidenceAuditResult.autoPass();
        }
    }

    static EvidenceAuditResult map(TaskEvaluationResponse response) {
        if (response == null) {
            return EvidenceAuditResult.autoPass();
        }
        boolean supervisor =
                response.requiresSupervisorReview()
                        || (response.message() != null
                                && response.message().toLowerCase().contains("supervisor"));
        Integer confidence = response.confidenceScore();

        if (supervisor || (!response.canComplete() && response.pass())) {
            log.info(
                    "Evidence audit LOW_CONFIDENCE for task {} confidence={}",
                    response.taskInstanceId(),
                    confidence);
            return new EvidenceAuditResult(
                    EvidenceAuditDecision.LOW_CONFIDENCE,
                    false,
                    true,
                    response.message() != null
                            ? response.message()
                            : "Supervisor review required (low confidence)",
                    confidence);
        }
        if (!response.pass() || !response.canComplete()) {
            log.info("Evidence audit FAIL for task {}", response.taskInstanceId());
            return new EvidenceAuditResult(
                    EvidenceAuditDecision.FAIL,
                    false,
                    false,
                    response.message() != null ? response.message() : "Evidence AI audit failed",
                    confidence);
        }
        return new EvidenceAuditResult(
                EvidenceAuditDecision.PASS,
                true,
                false,
                response.message() != null ? response.message() : "Evidence AI audit passed",
                confidence);
    }
}
