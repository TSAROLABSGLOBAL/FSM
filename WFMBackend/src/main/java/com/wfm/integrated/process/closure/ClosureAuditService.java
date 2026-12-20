package com.wfm.integrated.process.closure;

import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.domain.ClosureAuditEventDocument;
import com.wfm.integrated.process.repository.ClosureAuditEventRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Persists closure validation and blocked-closure audit events. Failures are logged, not thrown. */
@Service
public class ClosureAuditService {

    private static final Logger log = LoggerFactory.getLogger(ClosureAuditService.class);

    private final ClosureAuditEventRepository repository;

    public ClosureAuditService(ClosureAuditEventRepository repository) {
        this.repository = repository;
    }

    public void recordValidation(
            String tenantId,
            String workOrderId,
            String taskId,
            ClosureEvaluation evaluation,
            Map<String, Object> details) {
        save(
                tenantId,
                workOrderId,
                taskId,
                ClosureAuditEventDocument.EVENT_VALIDATION,
                evaluation,
                details);
        if (evaluation != null && evaluation.blocked()) {
            save(
                    tenantId,
                    workOrderId,
                    taskId,
                    ClosureAuditEventDocument.EVENT_BLOCKED,
                    evaluation,
                    details);
        }
    }

    private void save(
            String tenantId,
            String workOrderId,
            String taskId,
            String eventType,
            ClosureEvaluation evaluation,
            Map<String, Object> details) {
        try {
            ClosureAuditEventDocument event = new ClosureAuditEventDocument();
            event.setId(IdGenerator.newId());
            event.setTenantId(tenantId != null && !tenantId.isBlank() ? tenantId : "default");
            event.setWorkOrderId(workOrderId);
            event.setTaskId(taskId);
            event.setEventType(eventType);
            event.setAllowed(evaluation == null || evaluation.allowed());
            event.setReasonCodes(
                    evaluation == null
                            ? List.of()
                            : evaluation.reasonCodes().stream().map(Enum::name).toList());
            event.setMessage(evaluation != null ? evaluation.message() : null);
            event.setDetails(details != null ? new LinkedHashMap<>(details) : new LinkedHashMap<>());
            event.setCreatedAt(Instant.now());
            repository.save(event);
        } catch (RuntimeException ex) {
            log.warn(
                    "Failed to record closure audit event type={} taskId={} workOrderId={}: {}",
                    eventType,
                    taskId,
                    workOrderId,
                    ex.getMessage());
        }
    }
}
