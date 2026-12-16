package com.wfm.integrated.process.service;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.process.domain.AssignmentEventDocument;
import com.wfm.integrated.process.repository.AssignmentEventRepository;
import com.wfm.integrated.process.web.dto.ProcessWebDtos.AssignmentEventResponse;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssignmentAuditService {

    public static final String SOURCE_AUTO = "auto";
    public static final String SOURCE_MANUAL = "manual";
    public static final String SOURCE_REASSIGN = "reassign";

    private final AssignmentEventRepository repository;

    public AssignmentAuditService(AssignmentEventRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public AssignmentEventDocument record(
            String tenantId,
            String taskId,
            String fromTechnicianId,
            String toTechnicianId,
            String source,
            String reason,
            String actor) {
        String normalizedSource = source == null || source.isBlank() ? SOURCE_MANUAL : source.trim().toLowerCase();
        if (!SOURCE_AUTO.equals(normalizedSource)
                && (reason == null || reason.isBlank())) {
            throw new BusinessRuleViolationException(
                    "Assignment reason is required for manual and reassignment overrides");
        }
        if (Objects.equals(fromTechnicianId, toTechnicianId)) {
            return null;
        }

        AssignmentEventDocument event = new AssignmentEventDocument();
        event.setId(IdGenerator.newId());
        event.setTenantId(tenantId);
        event.setTaskId(taskId);
        event.setFromTechnicianId(fromTechnicianId);
        event.setToTechnicianId(toTechnicianId);
        event.setSource(normalizedSource);
        event.setReason(reason != null && !reason.isBlank() ? reason.trim() : "smart_auto_assign");
        event.setActor(actor != null && !actor.isBlank() ? actor : "system");
        event.setCreatedAt(Instant.now());
        return repository.save(event);
    }

    @Transactional(readOnly = true)
    public List<AssignmentEventResponse> listForTask(String taskId, String tenantId) {
        return repository.findByTaskIdAndTenantIdOrderByCreatedAtDesc(taskId, tenantId).stream()
                .map(
                        e ->
                                new AssignmentEventResponse(
                                        e.getId(),
                                        e.getTaskId(),
                                        e.getFromTechnicianId(),
                                        e.getToTechnicianId(),
                                        e.getReason(),
                                        e.getActor(),
                                        e.getSource(),
                                        e.getCreatedAt()))
                .toList();
    }
}
