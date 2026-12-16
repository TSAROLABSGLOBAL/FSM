package com.wfm.inventorystub.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/**
 * One entry in a resource's fault / replacement / disposition timeline, returned by
 * {@code GET /resource/{id}/faultHistory}.
 */
@Entity
@Table(name = "uim_resource_fault_event",
        indexes = @Index(name = "idx_fault_event_resource", columnList = "resource_id"))
public class ResourceFaultEventEntity {

    @Id
    @Column(name = "id", length = 64)
    private String id;

    @Column(name = "resource_id", length = 128, nullable = false)
    private String resourceId;

    /** See {@link FaultEventType}. */
    @Column(name = "event_type", length = 32, nullable = false)
    private String eventType;

    @Column(name = "fault_code", length = 64)
    private String faultCode;

    @Column(name = "fault_severity", length = 32)
    private String faultSeverity;

    @Column(name = "description", length = 1024)
    private String description;

    @Column(name = "ticket_id", length = 128)
    private String ticketId;

    @Column(name = "work_order_id", length = 128)
    private String workOrderId;

    @Column(name = "task_id", length = 128)
    private String taskId;

    /** Replacement counterpart: the new device on REPLACED, the faulty one on REPLACEMENT_INSTALLED. */
    @Column(name = "related_resource_id", length = 128)
    private String relatedResourceId;

    @Column(name = "disposition_action", length = 32)
    private String dispositionAction;

    @Column(name = "rma_number", length = 128)
    private String rmaNumber;

    @Column(name = "from_lifecycle_state", length = 32)
    private String fromLifecycleState;

    @Column(name = "to_lifecycle_state", length = 32)
    private String toLifecycleState;

    @Column(name = "notes", length = 1024)
    private String notes;

    @Column(name = "recorded_by", length = 128)
    private String recordedBy;

    /** Why the fault was raised, copied from the resource at the time of the event. */
    @Column(name = "fault_reason", length = 1024)
    private String faultReason;

    @Column(name = "fault_report_id", length = 128)
    private String faultReportId;

    /** Semicolon-separated evidence references. See {@link FaultEvidenceRefs}. */
    @Column(name = "evidence_refs", length = 1024)
    private String evidenceRefs;

    /** {@code F1}, {@code F2}, {@code F4/PATCH}, or {@code PATCH}. See {@link FaultEventSource}. */
    @Column(name = "source", length = 32)
    private String source;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    public ResourceFaultEventEntity() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getResourceId() {
        return resourceId;
    }

    public void setResourceId(String resourceId) {
        this.resourceId = resourceId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getFaultCode() {
        return faultCode;
    }

    public void setFaultCode(String faultCode) {
        this.faultCode = faultCode;
    }

    public String getFaultSeverity() {
        return faultSeverity;
    }

    public void setFaultSeverity(String faultSeverity) {
        this.faultSeverity = faultSeverity;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTicketId() {
        return ticketId;
    }

    public void setTicketId(String ticketId) {
        this.ticketId = ticketId;
    }

    public String getWorkOrderId() {
        return workOrderId;
    }

    public void setWorkOrderId(String workOrderId) {
        this.workOrderId = workOrderId;
    }

    public String getTaskId() {
        return taskId;
    }

    public void setTaskId(String taskId) {
        this.taskId = taskId;
    }

    public String getRelatedResourceId() {
        return relatedResourceId;
    }

    public void setRelatedResourceId(String relatedResourceId) {
        this.relatedResourceId = relatedResourceId;
    }

    public String getDispositionAction() {
        return dispositionAction;
    }

    public void setDispositionAction(String dispositionAction) {
        this.dispositionAction = dispositionAction;
    }

    public String getRmaNumber() {
        return rmaNumber;
    }

    public void setRmaNumber(String rmaNumber) {
        this.rmaNumber = rmaNumber;
    }

    public String getFromLifecycleState() {
        return fromLifecycleState;
    }

    public void setFromLifecycleState(String fromLifecycleState) {
        this.fromLifecycleState = fromLifecycleState;
    }

    public String getToLifecycleState() {
        return toLifecycleState;
    }

    public void setToLifecycleState(String toLifecycleState) {
        this.toLifecycleState = toLifecycleState;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getRecordedBy() {
        return recordedBy;
    }

    public void setRecordedBy(String recordedBy) {
        this.recordedBy = recordedBy;
    }

    public OffsetDateTime getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(OffsetDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }

    public String getFaultReason() {
        return faultReason;
    }

    public void setFaultReason(String faultReason) {
        this.faultReason = faultReason;
    }

    public String getFaultReportId() {
        return faultReportId;
    }

    public void setFaultReportId(String faultReportId) {
        this.faultReportId = faultReportId;
    }

    public String getEvidenceRefs() {
        return evidenceRefs;
    }

    public void setEvidenceRefs(String evidenceRefs) {
        this.evidenceRefs = evidenceRefs;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }
}
