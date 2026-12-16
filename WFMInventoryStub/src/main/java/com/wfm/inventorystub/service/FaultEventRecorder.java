package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.FaultEventSource;
import com.wfm.inventorystub.domain.FaultEventType;
import com.wfm.inventorystub.domain.FaultStatus;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import com.wfm.inventorystub.repository.ResourceFaultEventRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Single place that appends entries to a resource's fault / replacement / disposition timeline. */
@Component
public class FaultEventRecorder {

    private final ResourceFaultEventRepository events;

    public FaultEventRecorder(ResourceFaultEventRepository events) {
        this.events = events;
    }

    /** Creates an unsaved event with id and timestamp already assigned. */
    public ResourceFaultEventEntity newEvent(String resourceId, String eventType) {
        ResourceFaultEventEntity event = new ResourceFaultEventEntity();
        event.setId("FEV-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase());
        event.setResourceId(resourceId);
        event.setEventType(eventType);
        event.setOccurredAt(OffsetDateTime.now());
        return event;
    }

    @Transactional
    public ResourceFaultEventEntity save(ResourceFaultEventEntity event) {
        return events.save(event);
    }

    /** Audits a lifecycle transition applied outside the fault endpoints (e.g. PATCH /resource/{id}). */
    @Transactional
    public ResourceFaultEventEntity recordLifecycleChange(String resourceId, String from, String to,
                                                          String actor, String notes) {
        ResourceFaultEventEntity event = newEvent(resourceId, FaultEventType.LIFECYCLE_CHANGED);
        event.setFromLifecycleState(from);
        event.setToLifecycleState(to);
        event.setRecordedBy(actor);
        event.setNotes(notes);
        event.setSource(FaultEventSource.F4_PATCH);
        return events.save(event);
    }

    /**
     * Audits a {@code faultStatus} change applied through PATCH. {@code resource} is the saved
     * state after the patch; {@code fromLifecycle} is the lifecycle before this request.
     */
    @Transactional
    public ResourceFaultEventEntity recordFaultStatusChange(ResourceEntity resource,
                                                            String fromLifecycle, String actor) {
        boolean faulty = FaultStatus.isFaulty(resource.getFaultStatus());
        ResourceFaultEventEntity event = newEvent(resource.getId(),
                faulty ? FaultEventType.FAULT_REPORTED : FaultEventType.FAULT_CLEARED);
        event.setFaultCode(resource.getFaultCode());
        event.setFaultSeverity(resource.getFaultSeverity());
        event.setDescription(resource.getFaultDescription());
        event.setFaultReason(resource.getFaultReason());
        event.setTicketId(resource.getFaultTicketId());
        event.setFaultReportId(resource.getFaultReportId());
        event.setEvidenceRefs(resource.getFaultEvidenceRefs());
        event.setWorkOrderId(resource.getFaultWorkOrderId());
        event.setTaskId(resource.getFaultTaskId());
        event.setRecordedBy(firstNonBlank(actor,
                faulty ? resource.getFaultReportedBy() : resource.getFaultClearedBy()));
        event.setFromLifecycleState(fromLifecycle);
        event.setToLifecycleState(resource.getLifecycleState());
        event.setNotes("PATCH");
        event.setSource(FaultEventSource.PATCH);
        return events.save(event);
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second != null && !second.isBlank() ? second : null;
    }

    @Transactional(readOnly = true)
    public List<ResourceFaultEventEntity> history(String resourceId) {
        return events.findByResourceIdOrderByOccurredAtDesc(resourceId);
    }
}
