package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.DispositionAction;
import com.wfm.inventorystub.domain.DispositionStatus;
import com.wfm.inventorystub.domain.FaultEventSource;
import com.wfm.inventorystub.domain.FaultEventType;
import com.wfm.inventorystub.domain.FaultEvidenceRefs;
import com.wfm.inventorystub.domain.FaultSeverity;
import com.wfm.inventorystub.domain.FaultStatus;
import com.wfm.inventorystub.domain.LifecycleState;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.domain.ResourceFaultEventEntity;
import com.wfm.inventorystub.dto.ClearFaultRequest;
import com.wfm.inventorystub.dto.DispositionRequest;
import com.wfm.inventorystub.dto.ReplaceResourceRequest;
import com.wfm.inventorystub.dto.ReportFaultRequest;
import com.wfm.inventorystub.repository.ResourceRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Faulty-device replacement workflow:
 * report fault → find replacement → replace → update lifecycle → record disposition.
 *
 * <p>Complements {@link InventoryService} (search / read / patch) and {@link ReservationService}
 * (reserve / install) without changing their behaviour.
 */
@Service
public class FaultReplacementService {

    // UIM resourceStatus values used by this workflow.
    private static final String STATUS_AVAILABLE = "Available";
    private static final String STATUS_RESERVED = "Reserved";
    private static final String STATUS_INSTALLED = "Installed";
    /** Faulty but still in stock — excluded from "Available" searches so it is not handed out. */
    private static final String STATUS_ALARM = "Alarm";
    /** Recovered from site and withdrawn from usable inventory pending disposition. */
    private static final String STATUS_SUSPENDED = "Suspended";

    private static final String SUBSTATE_ASSIGNED = "ASSIGNED";
    private static final String SUBSTATE_UNASSIGNED = "UNASSIGNED";

    /** Statuses a spare may hold to be eligible as a replacement. */
    private static final Set<String> REPLACEMENT_ELIGIBLE_STATUSES = Set.of(
            STATUS_AVAILABLE.toLowerCase(Locale.ROOT),
            STATUS_RESERVED.toLowerCase(Locale.ROOT));

    private final ResourceRepository resources;
    private final FaultEventRecorder faultEvents;

    public FaultReplacementService(ResourceRepository resources, FaultEventRecorder faultEvents) {
        this.resources = resources;
        this.faultEvents = faultEvents;
    }

    /** Both sides of a swap, as returned by {@link #replace}. */
    public record ReplacementOutcome(ResourceEntity replaced, ResourceEntity replacement,
                                     OffsetDateTime replacedAt, String reason,
                                     String workOrderId, String taskId) {
    }

    // ------------------------------------------------------------------
    // Report / clear fault
    // ------------------------------------------------------------------

    /** Raises a fault against a device: faultStatus=FAULTY, lifecycleState=FAULTY. */
    @Transactional
    public ResourceEntity reportFault(String id, ReportFaultRequest request) {
        ResourceEntity r = requireResource(id);
        if (FaultStatus.isFaulty(r.getFaultStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + id + " already has an open fault (" + r.getFaultCode()
                            + "); clear it before reporting a new one");
        }
        if (LifecycleState.isTerminal(r.getLifecycleState())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + id + " is in terminal lifecycleState " + r.getLifecycleState()
                            + " and cannot be reported faulty");
        }
        String severity = request.severity() == null || request.severity().isBlank()
                ? FaultSeverity.MAJOR
                : FaultSeverity.normalize(request.severity());
        if (!FaultSeverity.isKnown(severity)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown severity '" + request.severity() + "' (expected one of "
                            + String.join(" | ", sorted(FaultSeverity.all())) + ")");
        }

        String previousLifecycleState = r.getLifecycleState();
        String reason = firstNonBlank(request.faultReason(), request.description());
        r.setFaultStatus(FaultStatus.FAULTY);
        r.setFaultCode(request.faultCode().trim());
        r.setFaultSeverity(severity);
        r.setFaultDescription(firstNonBlank(request.description(), request.faultReason()));
        r.setFaultReason(reason);
        r.setFaultTicketId(request.ticketId());
        r.setFaultReportedBy(request.reportedBy());
        r.setFaultReportedAt(OffsetDateTime.now());
        r.setFaultTaskId(blankToNull(request.taskId()));
        r.setFaultWorkOrderId(blankToNull(request.workOrderId()));
        r.setFaultReportId(blankToNull(request.faultReportId()));
        r.setFaultEvidenceRefs(FaultEvidenceRefs.join(request.faultEvidenceRefs()));
        r.setFaultClearedBy(null);
        r.setFaultClearedAt(null);
        r.setFaultCount((r.getFaultCount() == null ? 0 : r.getFaultCount()) + 1);
        if (r.getPreFaultLifecycleState() == null) {
            r.setPreFaultLifecycleState(previousLifecycleState);
        }
        r.setLifecycleState(LifecycleState.FAULTY);
        // Faulty stock must stop appearing in availability searches; in-service devices keep
        // resourceStatus=Installed so they remain findable via GET /resource/installed.
        if (STATUS_AVAILABLE.equalsIgnoreCase(r.getResourceStatus())) {
            r.setResourceStatus(STATUS_ALARM);
        }
        ResourceEntity saved = touchAndSave(r);

        ResourceFaultEventEntity event = faultEvents.newEvent(id, FaultEventType.FAULT_REPORTED);
        event.setFaultCode(saved.getFaultCode());
        event.setFaultSeverity(saved.getFaultSeverity());
        event.setDescription(saved.getFaultDescription());
        event.setFaultReason(saved.getFaultReason());
        event.setTicketId(request.ticketId());
        event.setFaultReportId(saved.getFaultReportId());
        event.setEvidenceRefs(saved.getFaultEvidenceRefs());
        event.setWorkOrderId(saved.getFaultWorkOrderId());
        event.setTaskId(saved.getFaultTaskId());
        event.setNotes(request.notes());
        event.setRecordedBy(request.reportedBy());
        event.setFromLifecycleState(previousLifecycleState);
        event.setToLifecycleState(saved.getLifecycleState());
        event.setSource(FaultEventSource.F1);
        faultEvents.save(event);
        return saved;
    }

    /** Clears an open fault that was fixed in place (no swap). */
    @Transactional
    public ResourceEntity clearFault(String id, ClearFaultRequest request) {
        ResourceEntity r = requireResource(id);
        if (!FaultStatus.isFaulty(r.getFaultStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + id + " has no open fault to clear");
        }
        ClearFaultRequest req = request != null
                ? request
                : new ClearFaultRequest(null, null, null, null);

        String previousLifecycleState = r.getLifecycleState();
        String target = req.lifecycleState() != null && !req.lifecycleState().isBlank()
                ? LifecycleState.normalize(req.lifecycleState())
                : r.getPreFaultLifecycleState() != null
                        ? r.getPreFaultLifecycleState()
                        : defaultStateAfterClear(r);
        requireNotTerminalTransition(r, target);

        r.setFaultStatus(FaultStatus.NONE);
        r.setFaultClearedBy(req.clearedBy());
        r.setFaultClearedAt(OffsetDateTime.now());
        r.setLifecycleState(target);
        r.setPreFaultLifecycleState(null);
        if (req.ticketId() != null && !req.ticketId().isBlank()) {
            r.setFaultTicketId(req.ticketId());
        }
        if (STATUS_ALARM.equalsIgnoreCase(r.getResourceStatus())) {
            r.setResourceStatus(STATUS_AVAILABLE);
        }
        ResourceEntity saved = touchAndSave(r);

        ResourceFaultEventEntity event = faultEvents.newEvent(id, FaultEventType.FAULT_CLEARED);
        event.setFaultCode(saved.getFaultCode());
        event.setFaultSeverity(saved.getFaultSeverity());
        event.setFaultReason(saved.getFaultReason());
        event.setFaultReportId(saved.getFaultReportId());
        event.setEvidenceRefs(saved.getFaultEvidenceRefs());
        event.setTicketId(saved.getFaultTicketId());
        event.setWorkOrderId(saved.getFaultWorkOrderId());
        event.setTaskId(saved.getFaultTaskId());
        event.setNotes(req.resolutionNotes());
        event.setRecordedBy(req.clearedBy());
        event.setFromLifecycleState(previousLifecycleState);
        event.setToLifecycleState(saved.getLifecycleState());
        event.setSource(FaultEventSource.F2);
        faultEvents.save(event);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<ResourceFaultEventEntity> faultHistory(String id) {
        requireResource(id);
        return faultEvents.history(id);
    }

    // ------------------------------------------------------------------
    // Replace
    // ------------------------------------------------------------------

    /**
     * Swaps a faulty in-service device for a spare: the replacement goes Installed and inherits the
     * customer/service/place, the faulty device is withdrawn to PENDING_RETURN awaiting disposition.
     */
    @Transactional
    public ReplacementOutcome replace(String id, ReplaceResourceRequest request) {
        ResourceEntity faulty = requireResource(id);
        String replacementId = request.replacementResourceId().trim();
        if (replacementId.equals(id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "replacementResourceId must differ from the resource being replaced");
        }
        ResourceEntity replacement = resources.findById(replacementId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Replacement resource not found: " + replacementId));

        requireReplaceable(faulty, request);
        requireEligibleReplacement(faulty, replacement);

        OffsetDateTime now = OffsetDateTime.now();
        String faultyPreviousState = faulty.getLifecycleState();
        String replacementPreviousState = replacement.getLifecycleState();
        String faultyTargetState = request.faultyLifecycleState() != null
                && !request.faultyLifecycleState().isBlank()
                ? LifecycleState.normalize(request.faultyLifecycleState())
                : LifecycleState.PENDING_RETURN;
        requireNotTerminalTransition(faulty, faultyTargetState);

        // ---- Replacement takes over the service ----
        replacement.setReplacesResourceId(faulty.getId());
        replacement.setReplacedAt(now);
        replacement.setReplacementReason(request.reason());
        replacement.setReplacementWorkOrderId(request.workOrderId());
        replacement.setReplacementTaskId(request.taskId());
        replacement.setResourceStatus(STATUS_INSTALLED);
        replacement.setLifecycleState(LifecycleState.INSTALLED);
        replacement.setLifecycleSubState(SUBSTATE_ASSIGNED);
        if (request.replacementSerialNumber() != null && !request.replacementSerialNumber().isBlank()) {
            replacement.setSerialNumber(request.replacementSerialNumber().trim());
        }
        if (request.transferOwnershipOrDefault()) {
            replacement.setCustomerId(faulty.getCustomerId());
            replacement.setServiceId(faulty.getServiceId());
            replacement.setPlace(faulty.getPlace());
            replacement.setNetworkLocation(faulty.getNetworkLocation());
        }

        // ---- Faulty device is recovered from site ----
        faulty.setReplacedByResourceId(replacement.getId());
        faulty.setReplacedAt(now);
        faulty.setReplacementReason(request.reason());
        faulty.setReplacementWorkOrderId(request.workOrderId());
        faulty.setReplacementTaskId(request.taskId());
        faulty.setResourceStatus(STATUS_SUSPENDED);
        faulty.setLifecycleState(faultyTargetState);
        faulty.setLifecycleSubState(SUBSTATE_UNASSIGNED);
        faulty.setCustomerId(null);
        faulty.setServiceId(null);
        if (request.recoveredToLocation() != null && !request.recoveredToLocation().isBlank()) {
            faulty.setStockLocation(request.recoveredToLocation().trim());
        }

        ResourceEntity savedFaulty = touchAndSave(faulty);
        ResourceEntity savedReplacement = touchAndSave(replacement);

        ResourceFaultEventEntity replacedEvent = faultEvents.newEvent(id, FaultEventType.REPLACED);
        replacedEvent.setRelatedResourceId(savedReplacement.getId());
        replacedEvent.setFaultCode(savedFaulty.getFaultCode());
        replacedEvent.setFaultSeverity(savedFaulty.getFaultSeverity());
        replacedEvent.setDescription(request.reason());
        replacedEvent.setWorkOrderId(request.workOrderId());
        replacedEvent.setTaskId(request.taskId());
        replacedEvent.setRecordedBy(request.performedBy());
        replacedEvent.setFromLifecycleState(faultyPreviousState);
        replacedEvent.setToLifecycleState(savedFaulty.getLifecycleState());
        replacedEvent.setNotes("Replaced by " + savedReplacement.getId());
        faultEvents.save(replacedEvent);

        ResourceFaultEventEntity installedEvent =
                faultEvents.newEvent(savedReplacement.getId(), FaultEventType.REPLACEMENT_INSTALLED);
        installedEvent.setRelatedResourceId(savedFaulty.getId());
        installedEvent.setDescription(request.reason());
        installedEvent.setWorkOrderId(request.workOrderId());
        installedEvent.setTaskId(request.taskId());
        installedEvent.setRecordedBy(request.performedBy());
        installedEvent.setFromLifecycleState(replacementPreviousState);
        installedEvent.setToLifecycleState(savedReplacement.getLifecycleState());
        installedEvent.setNotes("Replaces " + savedFaulty.getId());
        faultEvents.save(installedEvent);

        return new ReplacementOutcome(savedFaulty, savedReplacement, now, request.reason(),
                request.workOrderId(), request.taskId());
    }

    // ------------------------------------------------------------------
    // Disposition
    // ------------------------------------------------------------------

    /** Records what happens to a recovered device: RMA, repair, scrap, restock or return to vendor. */
    @Transactional
    public ResourceEntity recordDisposition(String id, DispositionRequest request) {
        ResourceEntity r = requireResource(id);
        String action = DispositionAction.normalize(request.action());
        if (!DispositionAction.isKnown(action)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown disposition action '" + request.action() + "' (expected one of "
                            + String.join(" | ", sorted(DispositionAction.all())) + ")");
        }
        if (DispositionAction.RMA.equals(action)
                && (request.rmaNumber() == null || request.rmaNumber().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "rmaNumber is required for disposition action RMA");
        }
        String status = request.status() == null || request.status().isBlank()
                ? defaultDispositionStatus(action, request.trackingNumber())
                : DispositionStatus.normalize(request.status());
        if (!DispositionStatus.isKnown(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown disposition status '" + request.status() + "' (expected one of "
                            + String.join(" | ", sorted(DispositionStatus.all())) + ")");
        }
        if (isInService(r)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + id + " is still in service; replace it before recording a disposition");
        }
        if (LifecycleState.isTerminal(r.getLifecycleState())
                && !action.equals(DispositionAction.normalize(r.getDispositionAction()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + id + " is in terminal lifecycleState " + r.getLifecycleState()
                            + "; only a " + r.getDispositionAction() + " status update is allowed");
        }

        String previousLifecycleState = r.getLifecycleState();
        String target = request.lifecycleState() != null && !request.lifecycleState().isBlank()
                ? LifecycleState.normalize(request.lifecycleState())
                : DispositionAction.resultingLifecycleState(action);

        r.setDisposition(action);
        r.setDispositionAction(action);
        r.setDispositionStatus(status);
        r.setRmaNumber(request.rmaNumber());
        r.setDispositionVendor(request.vendor());
        r.setDispositionCarrier(request.carrier());
        r.setDispositionTrackingNumber(request.trackingNumber());
        r.setDispositionNotes(request.notes());
        r.setDispositionBy(request.performedBy());
        r.setDispositionAt(OffsetDateTime.now());
        if (request.location() != null && !request.location().isBlank()) {
            r.setDispositionLocation(request.location().trim());
            r.setStockLocation(request.location().trim());
        } else {
            r.setDispositionLocation(r.getStockLocation());
        }
        if (target != null) {
            r.setLifecycleState(target);
        }
        if (DispositionAction.RESTOCK.equals(action)) {
            // Tested good and returned to sellable stock.
            r.setResourceStatus(STATUS_AVAILABLE);
            r.setLifecycleSubState(SUBSTATE_UNASSIGNED);
            r.setFaultStatus(FaultStatus.NONE);
            r.setFaultClearedBy(request.performedBy());
            r.setFaultClearedAt(OffsetDateTime.now());
        } else {
            r.setResourceStatus(STATUS_SUSPENDED);
        }
        ResourceEntity saved = touchAndSave(r);

        ResourceFaultEventEntity event = faultEvents.newEvent(id, FaultEventType.DISPOSITION_RECORDED);
        event.setDispositionAction(action);
        event.setRmaNumber(request.rmaNumber());
        event.setDescription(status);
        event.setNotes(request.notes());
        event.setRecordedBy(request.performedBy());
        event.setFaultCode(saved.getFaultCode());
        event.setFromLifecycleState(previousLifecycleState);
        event.setToLifecycleState(saved.getLifecycleState());
        faultEvents.save(event);
        return saved;
    }

    // ------------------------------------------------------------------
    // Validation helpers
    // ------------------------------------------------------------------

    private void requireReplaceable(ResourceEntity faulty, ReplaceResourceRequest request) {
        if (faulty.getReplacedByResourceId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + faulty.getId() + " was already replaced by "
                            + faulty.getReplacedByResourceId());
        }
        if (!FaultStatus.isFaulty(faulty.getFaultStatus())
                && (request.reason() == null || request.reason().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Resource " + faulty.getId() + " has no open fault; report the fault first or "
                            + "supply a reason for the replacement");
        }
    }

    private void requireEligibleReplacement(ResourceEntity faulty, ResourceEntity replacement) {
        if (replacement.getReplacesResourceId() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + replacement.getId() + " has already replaced "
                            + replacement.getReplacesResourceId());
        }
        if (FaultStatus.isFaulty(replacement.getFaultStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement " + replacement.getId() + " is itself faulty ("
                            + replacement.getFaultCode() + ")");
        }
        if (LifecycleState.isTerminal(replacement.getLifecycleState())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement " + replacement.getId() + " is in terminal lifecycleState "
                            + replacement.getLifecycleState());
        }
        String status = replacement.getResourceStatus();
        if (status == null
                || !REPLACEMENT_ELIGIBLE_STATUSES.contains(status.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement " + replacement.getId() + " is not available (resourceStatus: "
                            + status + "); expected Available or Reserved");
        }
        if (faulty.getType() != null && !faulty.getType().equalsIgnoreCase(replacement.getType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement @type " + replacement.getType() + " does not match "
                            + faulty.getType());
        }
        if (faulty.getCategory() != null && replacement.getCategory() != null
                && !faulty.getCategory().equalsIgnoreCase(replacement.getCategory())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Replacement category " + replacement.getCategory() + " does not match "
                            + faulty.getCategory());
        }
    }

    private void requireNotTerminalTransition(ResourceEntity r, String target) {
        if (LifecycleState.isTerminal(r.getLifecycleState())
                && !LifecycleState.normalize(target).equals(LifecycleState.normalize(r.getLifecycleState()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + r.getId() + " is in terminal lifecycleState " + r.getLifecycleState()
                            + " and cannot move to " + target);
        }
    }

    /** After an in-place fix: back in service if still installed, otherwise back to warehouse stock. */
    private String defaultStateAfterClear(ResourceEntity r) {
        return STATUS_INSTALLED.equalsIgnoreCase(r.getResourceStatus())
                ? LifecycleState.INSTALLED
                : LifecycleState.UNAVAILABLE;
    }

    private String defaultDispositionStatus(String action, String trackingNumber) {
        if (DispositionAction.SCRAP.equals(action) || DispositionAction.RESTOCK.equals(action)) {
            return DispositionStatus.COMPLETED;
        }
        return trackingNumber != null && !trackingNumber.isBlank()
                ? DispositionStatus.IN_TRANSIT
                : DispositionStatus.PENDING;
    }

    private boolean isInService(ResourceEntity r) {
        return STATUS_INSTALLED.equalsIgnoreCase(r.getResourceStatus())
                || LifecycleState.INSTALLED.equalsIgnoreCase(r.getLifecycleState());
    }

    private ResourceEntity requireResource(String id) {
        return resources.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Resource not found: " + id));
    }

    private ResourceEntity touchAndSave(ResourceEntity r) {
        r.setUpdatedAt(OffsetDateTime.now());
        return resources.save(r);
    }

    private List<String> sorted(Set<String> values) {
        return values.stream().sorted().toList();
    }

    private static String firstNonBlank(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred.trim();
        }
        return fallback == null || fallback.isBlank() ? null : fallback.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
