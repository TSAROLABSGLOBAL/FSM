package com.wfm.inventorystub.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Represents a UIM inventory resource (PhysicalDevice, Equipment, LogicalDevice, ...).
 * Mirrors the fields used by the WFM ↔ UIM device integration design.
 */
@Entity
@Table(name = "uim_resource")
public class ResourceEntity {

    /** UIM resource id, e.g. "4-1650004". */
    @Id
    @Column(name = "id", length = 128)
    private String id;

    /** UIM "@type" — PhysicalDevice, Equipment, LogicalDevice, PhysicalConnector, ... */
    @Column(name = "resource_type", length = 64, nullable = false)
    private String type;

    private String name;

    @Column(name = "part_number", length = 128)
    private String partNumber;

    @Column(name = "serial_number", length = 128)
    private String serialNumber;

    @Column(name = "manufacturer", length = 128)
    private String manufacturer;

    @Column(name = "model_number", length = 128)
    private String modelNumber;

    /** Operating entity / responsible operator for the resource. */
    @Column(name = "operator", length = 128)
    private String operator;

    /** High-level classification of the resource (e.g. ONT, Router, Cable). */
    @Column(name = "category", length = 64)
    private String category;

    /** Specific equipment type/sub-classification. */
    @Column(name = "equipment_type", length = 64)
    private String equipmentType;

    /** Management/network IP address (IPv4 or IPv6). */
    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    /** Hardware MAC address identifier. */
    @Column(name = "mac_id", length = 64)
    private String macId;

    /** Finance/operations asset tag stencilled on the device (e.g. AST-000123). */
    @Column(name = "asset_tag", length = 64)
    private String assetTag;

    /** Available | Reserved | Installed | Standby | Alarm | Suspended | Unknown. */
    @Column(name = "resource_status", length = 32)
    private String resourceStatus;

    /** PLANNED | INSTALLED | UNAVAILABLE | PENDING_INSTALL | PENDING_REMOVE | FAULTY | END_OF_LIFE | ... */
    @Column(name = "lifecycle_state", length = 32)
    private String lifecycleState;

    /** UNASSIGNED | PENDING_ASSIGN | ASSIGNED | PENDING_UNASSIGN | ... */
    @Column(name = "lifecycle_sub_state", length = 32)
    private String lifecycleSubState;

    /** Geographic/network location used for location-scoped search (UIM networkLocation). */
    @Column(name = "network_location", length = 128)
    private String networkLocation;

    /** Stock location characteristic (WAREHOUSE-CENTRAL, REGIONAL-STORE-x, VAN-123, ...). */
    @Column(name = "stock_location", length = 128)
    private String stockLocation;

    /** Remaining quantity for non-serialized consumables (cable length, connectors). */
    @Column(name = "available_quantity")
    private Double availableQuantity;

    // ---- Asset ownership / association (set on confirm/consume) ----
    @Column(name = "customer_id", length = 128)
    private String customerId;

    @Column(name = "service_id", length = 128)
    private String serviceId;

    @Column(name = "place", length = 128)
    private String place;

    /** Current reservation number when resourceStatus = Reserved. */
    @Column(name = "reservation_number", length = 128)
    private String reservationNumber;

    // ---- Fault state (faulty-device replacement workflow) ----

    /** NONE | FAULTY — see {@link FaultStatus}. */
    @Column(name = "fault_status", length = 32)
    private String faultStatus;

    @Column(name = "fault_code", length = 64)
    private String faultCode;

    /** CRITICAL | MAJOR | MINOR | WARNING — see {@link FaultSeverity}. */
    @Column(name = "fault_severity", length = 32)
    private String faultSeverity;

    @Column(name = "fault_description", length = 1024)
    private String faultDescription;

    /** External trouble ticket that raised the fault. */
    @Column(name = "fault_ticket_id", length = 128)
    private String faultTicketId;

    @Column(name = "fault_reported_by", length = 128)
    private String faultReportedBy;

    @Column(name = "fault_reported_at")
    private OffsetDateTime faultReportedAt;

    @Column(name = "fault_cleared_by", length = 128)
    private String faultClearedBy;

    @Column(name = "fault_cleared_at")
    private OffsetDateTime faultClearedAt;

    /** Number of faults ever reported against this resource. */
    @Column(name = "fault_count")
    private Integer faultCount = 0;

    /** Why the device was reported faulty. */
    @Column(name = "fault_reason", length = 1024)
    private String faultReason;

    /** Task that reported the fault. */
    @Column(name = "fault_task_id", length = 128)
    private String faultTaskId;

    /** Work order that reported the fault. */
    @Column(name = "fault_work_order_id", length = 128)
    private String faultWorkOrderId;

    /** Caller-supplied idempotency key for the fault report. */
    @Column(name = "fault_report_id", length = 128)
    private String faultReportId;

    /** Semicolon-separated evidence references (photos, attachments). See {@link FaultEvidenceRefs}. */
    @Column(name = "fault_evidence_refs", length = 1024)
    private String faultEvidenceRefs;

    /** Lifecycle state captured when the current fault episode was first reported. Cleared faults restore this. */
    @Column(name = "pre_fault_lifecycle_state", length = 32)
    private String preFaultLifecycleState;

    // ---- Replacement relationship ----

    /** Set on the faulty device: the resource that took over from it. */
    @Column(name = "replaced_by_resource_id", length = 128)
    private String replacedByResourceId;

    /** Set on the replacement device: the faulty resource it took over from. */
    @Column(name = "replaces_resource_id", length = 128)
    private String replacesResourceId;

    @Column(name = "replaced_at")
    private OffsetDateTime replacedAt;

    @Column(name = "replacement_reason", length = 512)
    private String replacementReason;

    /** Work order / task under which the swap was performed. */
    @Column(name = "replacement_work_order_id", length = 128)
    private String replacementWorkOrderId;

    @Column(name = "replacement_task_id", length = 128)
    private String replacementTaskId;

    // ---- RMA / disposition of the recovered faulty device ----

    /**
     * Disposition of a recovered device (RMA, REPAIR, SCRAP, RESTOCK, RETURN_TO_VENDOR).
     * Kept in step with {@link #dispositionAction}.
     */
    @Column(name = "disposition", length = 32)
    private String disposition;

    /** RMA | REPAIR | SCRAP | RESTOCK | RETURN_TO_VENDOR — see {@link DispositionAction}. */
    @Column(name = "disposition_action", length = 32)
    private String dispositionAction;

    /** PENDING | IN_TRANSIT | RECEIVED | COMPLETED | REJECTED — see {@link DispositionStatus}. */
    @Column(name = "disposition_status", length = 32)
    private String dispositionStatus;

    @Column(name = "rma_number", length = 128)
    private String rmaNumber;

    /** Vendor / repair centre the device is returned to. */
    @Column(name = "disposition_vendor", length = 128)
    private String dispositionVendor;

    @Column(name = "disposition_carrier", length = 128)
    private String dispositionCarrier;

    @Column(name = "disposition_tracking_number", length = 128)
    private String dispositionTrackingNumber;

    /** Where the recovered device physically sits (warehouse, van, repair centre). */
    @Column(name = "disposition_location", length = 128)
    private String dispositionLocation;

    @Column(name = "disposition_notes", length = 1024)
    private String dispositionNotes;

    @Column(name = "disposition_by", length = 128)
    private String dispositionBy;

    @Column(name = "disposition_at")
    private OffsetDateTime dispositionAt;

    /** Free-form extra characteristics for extensibility (e.g. scanned barcode). */
    @ElementCollection(fetch = jakarta.persistence.FetchType.EAGER)
    @CollectionTable(name = "uim_resource_characteristic",
            joinColumns = @JoinColumn(name = "resource_id"))
    @MapKeyColumn(name = "char_name")
    @Column(name = "char_value")
    private Map<String, String> characteristics = new HashMap<>();

    @Version
    @Column(name = "resource_version")
    private Long resourceVersion;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public ResourceEntity() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPartNumber() {
        return partNumber;
    }

    public void setPartNumber(String partNumber) {
        this.partNumber = partNumber;
    }

    public String getSerialNumber() {
        return serialNumber;
    }

    public void setSerialNumber(String serialNumber) {
        this.serialNumber = serialNumber;
    }

    public String getManufacturer() {
        return manufacturer;
    }

    public void setManufacturer(String manufacturer) {
        this.manufacturer = manufacturer;
    }

    public String getModelNumber() {
        return modelNumber;
    }

    public void setModelNumber(String modelNumber) {
        this.modelNumber = modelNumber;
    }

    public String getOperator() {
        return operator;
    }

    public void setOperator(String operator) {
        this.operator = operator;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getEquipmentType() {
        return equipmentType;
    }

    public void setEquipmentType(String equipmentType) {
        this.equipmentType = equipmentType;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getMacId() {
        return macId;
    }

    public void setMacId(String macId) {
        this.macId = macId;
    }

    public String getAssetTag() {
        return assetTag;
    }

    public void setAssetTag(String assetTag) {
        this.assetTag = assetTag;
    }

    public String getResourceStatus() {
        return resourceStatus;
    }

    public void setResourceStatus(String resourceStatus) {
        this.resourceStatus = resourceStatus;
    }

    public String getLifecycleState() {
        return lifecycleState;
    }

    public void setLifecycleState(String lifecycleState) {
        this.lifecycleState = lifecycleState;
    }

    public String getLifecycleSubState() {
        return lifecycleSubState;
    }

    public void setLifecycleSubState(String lifecycleSubState) {
        this.lifecycleSubState = lifecycleSubState;
    }

    public String getNetworkLocation() {
        return networkLocation;
    }

    public void setNetworkLocation(String networkLocation) {
        this.networkLocation = networkLocation;
    }

    public String getStockLocation() {
        return stockLocation;
    }

    public void setStockLocation(String stockLocation) {
        this.stockLocation = stockLocation;
    }

    public Double getAvailableQuantity() {
        return availableQuantity;
    }

    public void setAvailableQuantity(Double availableQuantity) {
        this.availableQuantity = availableQuantity;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getServiceId() {
        return serviceId;
    }

    public void setServiceId(String serviceId) {
        this.serviceId = serviceId;
    }

    public String getPlace() {
        return place;
    }

    public void setPlace(String place) {
        this.place = place;
    }

    public String getReservationNumber() {
        return reservationNumber;
    }

    public void setReservationNumber(String reservationNumber) {
        this.reservationNumber = reservationNumber;
    }

    public String getFaultStatus() {
        return faultStatus;
    }

    public void setFaultStatus(String faultStatus) {
        this.faultStatus = faultStatus;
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

    public String getFaultDescription() {
        return faultDescription;
    }

    public void setFaultDescription(String faultDescription) {
        this.faultDescription = faultDescription;
    }

    public String getFaultTicketId() {
        return faultTicketId;
    }

    public void setFaultTicketId(String faultTicketId) {
        this.faultTicketId = faultTicketId;
    }

    public String getFaultReportedBy() {
        return faultReportedBy;
    }

    public void setFaultReportedBy(String faultReportedBy) {
        this.faultReportedBy = faultReportedBy;
    }

    public OffsetDateTime getFaultReportedAt() {
        return faultReportedAt;
    }

    public void setFaultReportedAt(OffsetDateTime faultReportedAt) {
        this.faultReportedAt = faultReportedAt;
    }

    public String getFaultClearedBy() {
        return faultClearedBy;
    }

    public void setFaultClearedBy(String faultClearedBy) {
        this.faultClearedBy = faultClearedBy;
    }

    public OffsetDateTime getFaultClearedAt() {
        return faultClearedAt;
    }

    public void setFaultClearedAt(OffsetDateTime faultClearedAt) {
        this.faultClearedAt = faultClearedAt;
    }

    public Integer getFaultCount() {
        return faultCount;
    }

    public void setFaultCount(Integer faultCount) {
        this.faultCount = faultCount;
    }

    public String getFaultReason() {
        return faultReason;
    }

    public void setFaultReason(String faultReason) {
        this.faultReason = faultReason;
    }

    public String getFaultTaskId() {
        return faultTaskId;
    }

    public void setFaultTaskId(String faultTaskId) {
        this.faultTaskId = faultTaskId;
    }

    public String getFaultWorkOrderId() {
        return faultWorkOrderId;
    }

    public void setFaultWorkOrderId(String faultWorkOrderId) {
        this.faultWorkOrderId = faultWorkOrderId;
    }

    public String getFaultReportId() {
        return faultReportId;
    }

    public void setFaultReportId(String faultReportId) {
        this.faultReportId = faultReportId;
    }

    public String getFaultEvidenceRefs() {
        return faultEvidenceRefs;
    }

    public void setFaultEvidenceRefs(String faultEvidenceRefs) {
        this.faultEvidenceRefs = faultEvidenceRefs;
    }

    public String getPreFaultLifecycleState() {
        return preFaultLifecycleState;
    }

    public void setPreFaultLifecycleState(String preFaultLifecycleState) {
        this.preFaultLifecycleState = preFaultLifecycleState;
    }

    public String getReplacedByResourceId() {
        return replacedByResourceId;
    }

    public void setReplacedByResourceId(String replacedByResourceId) {
        this.replacedByResourceId = replacedByResourceId;
    }

    public String getReplacesResourceId() {
        return replacesResourceId;
    }

    public void setReplacesResourceId(String replacesResourceId) {
        this.replacesResourceId = replacesResourceId;
    }

    public OffsetDateTime getReplacedAt() {
        return replacedAt;
    }

    public void setReplacedAt(OffsetDateTime replacedAt) {
        this.replacedAt = replacedAt;
    }

    public String getReplacementReason() {
        return replacementReason;
    }

    public void setReplacementReason(String replacementReason) {
        this.replacementReason = replacementReason;
    }

    public String getReplacementWorkOrderId() {
        return replacementWorkOrderId;
    }

    public void setReplacementWorkOrderId(String replacementWorkOrderId) {
        this.replacementWorkOrderId = replacementWorkOrderId;
    }

    public String getReplacementTaskId() {
        return replacementTaskId;
    }

    public void setReplacementTaskId(String replacementTaskId) {
        this.replacementTaskId = replacementTaskId;
    }

    public String getDisposition() {
        return disposition;
    }

    public void setDisposition(String disposition) {
        this.disposition = disposition;
    }

    public String getDispositionAction() {
        return dispositionAction;
    }

    public void setDispositionAction(String dispositionAction) {
        this.dispositionAction = dispositionAction;
    }

    public String getDispositionStatus() {
        return dispositionStatus;
    }

    public void setDispositionStatus(String dispositionStatus) {
        this.dispositionStatus = dispositionStatus;
    }

    public String getRmaNumber() {
        return rmaNumber;
    }

    public void setRmaNumber(String rmaNumber) {
        this.rmaNumber = rmaNumber;
    }

    public String getDispositionVendor() {
        return dispositionVendor;
    }

    public void setDispositionVendor(String dispositionVendor) {
        this.dispositionVendor = dispositionVendor;
    }

    public String getDispositionCarrier() {
        return dispositionCarrier;
    }

    public void setDispositionCarrier(String dispositionCarrier) {
        this.dispositionCarrier = dispositionCarrier;
    }

    public String getDispositionTrackingNumber() {
        return dispositionTrackingNumber;
    }

    public void setDispositionTrackingNumber(String dispositionTrackingNumber) {
        this.dispositionTrackingNumber = dispositionTrackingNumber;
    }

    public String getDispositionLocation() {
        return dispositionLocation;
    }

    public void setDispositionLocation(String dispositionLocation) {
        this.dispositionLocation = dispositionLocation;
    }

    public String getDispositionNotes() {
        return dispositionNotes;
    }

    public void setDispositionNotes(String dispositionNotes) {
        this.dispositionNotes = dispositionNotes;
    }

    public String getDispositionBy() {
        return dispositionBy;
    }

    public void setDispositionBy(String dispositionBy) {
        this.dispositionBy = dispositionBy;
    }

    public OffsetDateTime getDispositionAt() {
        return dispositionAt;
    }

    public void setDispositionAt(OffsetDateTime dispositionAt) {
        this.dispositionAt = dispositionAt;
    }

    public Map<String, String> getCharacteristics() {
        return characteristics;
    }

    public void setCharacteristics(Map<String, String> characteristics) {
        this.characteristics = characteristics;
    }

    public Long getResourceVersion() {
        return resourceVersion;
    }

    public void setResourceVersion(Long resourceVersion) {
        this.resourceVersion = resourceVersion;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
