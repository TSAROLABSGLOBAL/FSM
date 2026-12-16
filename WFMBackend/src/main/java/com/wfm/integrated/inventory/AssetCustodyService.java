package com.wfm.integrated.inventory;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.common.util.IdGenerator;
import com.wfm.integrated.config.InventoryIntegrationProperties;
import com.wfm.integrated.inventory.domain.AssetCustodyEventDocument;
import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import com.wfm.integrated.inventory.repository.AssetCustodyEventRepository;
import com.wfm.integrated.inventory.repository.AssetReservationRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.phase.OperationalPhase;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AssetCustodyService {

    private static final Logger log = LoggerFactory.getLogger(AssetCustodyService.class);

    private final InventoryClient inventoryClient;
    private final InventoryIntegrationProperties properties;
    private final AssetReservationRepository reservationRepository;
    private final AssetCustodyEventRepository custodyEventRepository;
    private final TaskInstanceRepository taskRepository;

    public AssetCustodyService(
            InventoryClient inventoryClient,
            InventoryIntegrationProperties properties,
            AssetReservationRepository reservationRepository,
            AssetCustodyEventRepository custodyEventRepository,
            TaskInstanceRepository taskRepository) {
        this.inventoryClient = inventoryClient;
        this.properties = properties;
        this.reservationRepository = reservationRepository;
        this.custodyEventRepository = custodyEventRepository;
        this.taskRepository = taskRepository;
    }

    @Transactional
    public Map<String, Object> recordEvent(
            String taskId,
            String tenantId,
            String reservationId,
            String eventType,
            String serialNumber,
            String location,
            String notes,
            String actor,
            boolean suggestReschedule) {
        requireEnabled();
        String type = CustodyEventType.normalize(eventType);
        if (!CustodyEventType.isKnown(type)) {
            throw new BusinessRuleViolationException(
                    "Unknown custody event_type '%s' (expected issued|collected|returned|installed|unavailable|faulty_returned)"
                            .formatted(eventType));
        }

        AssetReservationDocument reservation =
                reservationRepository
                        .findById(reservationId)
                        .filter(r -> sameWorkScope(taskId, tenantId, r))
                        .orElseThrow(() -> new ResourceNotFoundException("Reservation not found"));

        List<String> alternates = List.of();
        boolean reschedule = suggestReschedule;
        if (CustodyEventType.UNAVAILABLE.equals(type)) {
            List<InventoryResource> suggestions =
                    inventoryClient.suggestAlternatives(
                            reservation.getPartNumber(),
                            reservation.getExternalResourceId(),
                            reservation.getCollectionLocation());
            alternates = suggestions.stream().map(InventoryResource::id).toList();
            if (alternates.isEmpty()) {
                reschedule = true;
            }
            reservation.setStatus("unavailable");
            if (reschedule) {
                TaskInstanceDocument task = findTask(taskId, tenantId);
                task.setOperationalPhase(OperationalPhase.EXCEPTION.wireValue());
                task.setErrorMessage(
                        "Asset unavailable at collection; reschedule suggested for reservation "
                                + reservationId);
                task.setUpdatedAt(Instant.now());
                taskRepository.save(task);
            }
        }

        if (serialNumber != null && !serialNumber.isBlank()) {
            reservation.setConfirmedSerialNumber(serialNumber.trim());
            if (reservation.getSerialNumber() == null || reservation.getSerialNumber().isBlank()) {
                reservation.setSerialNumber(serialNumber.trim());
            }
        }
        reservation.setCustodyStatus(type);
        if (CustodyEventType.COLLECTED.equals(type) || CustodyEventType.ISSUED.equals(type)) {
            reservation.setStatus("in_custody");
        } else if (CustodyEventType.RETURNED.equals(type)) {
            reservation.setStatus("returned");
        } else if (CustodyEventType.INSTALLED.equals(type)) {
            reservation.setStatus("installed");
        } else if (CustodyEventType.FAULTY_RETURNED.equals(type)) {
            reservation.setStatus("faulty_returned");
        }
        reservation.setUpdatedAt(Instant.now());
        reservationRepository.save(reservation);

        AssetCustodyEventDocument event = new AssetCustodyEventDocument();
        event.setId(IdGenerator.newId());
        event.setTenantId(tenantId != null ? tenantId : "default");
        event.setReservationId(reservationId);
        event.setTaskId(taskId);
        event.setWorkOrderId(reservation.getWorkOrderId());
        event.setEventType(type);
        event.setSerialNumber(
                serialNumber != null && !serialNumber.isBlank()
                        ? serialNumber.trim()
                        : reservation.getConfirmedSerialNumber());
        event.setLocation(
                location != null && !location.isBlank()
                        ? location
                        : reservation.getCollectionLocation());
        event.setNotes(notes);
        event.setActor(actor != null ? actor : "technician");
        event.setAlternateResourceIds(new ArrayList<>(alternates));
        event.setRescheduleSuggested(reschedule);
        event.setCreatedAt(Instant.now());
        custodyEventRepository.save(event);

        log.info(
                "Custody {} for reservation {} task {} serial={}",
                type,
                reservationId,
                taskId,
                event.getSerialNumber());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("event", toEventMap(event));
        body.put("reservation", reservationSummary(reservation));
        if (!alternates.isEmpty()) {
            body.put(
                    "alternatives",
                    inventoryClient
                            .suggestAlternatives(
                                    reservation.getPartNumber(),
                                    reservation.getExternalResourceId(),
                                    reservation.getCollectionLocation())
                            .stream()
                            .map(
                                    r ->
                                            Map.of(
                                                    "id", r.id(),
                                                    "partNumber",
                                                            r.partNumber() != null
                                                                    ? r.partNumber()
                                                                    : "",
                                                    "serialNumber",
                                                            r.serialNumber() != null
                                                                    ? r.serialNumber()
                                                                    : "",
                                                    "stockLocation",
                                                            r.stockLocation() != null
                                                                    ? r.stockLocation()
                                                                    : ""))
                            .toList());
        }
        body.put("reschedule_suggested", reschedule);
        return body;
    }

    /**
     * Record recovery of an on-site faulty CPE/ONT that was not previously reserved from warehouse
     * stock (equipment replacement). Creates a synthetic reservation line + custody event.
     */
    @Transactional
    public Map<String, Object> recordFaultyReturn(
            String taskId,
            String tenantId,
            String serialNumber,
            String partNumber,
            String location,
            String notes,
            String actor) {
        requireEnabled();
        if (serialNumber == null || serialNumber.isBlank()) {
            throw new BusinessRuleViolationException("serial_number is required for faulty return");
        }
        TaskInstanceDocument task = findTask(taskId, tenantId);
        Instant now = Instant.now();

        AssetReservationDocument reservation = new AssetReservationDocument();
        reservation.setId(IdGenerator.newId());
        reservation.setTenantId(tenantId != null && !tenantId.isBlank() ? tenantId : "default");
        reservation.setTaskId(taskId);
        reservation.setWorkOrderId(task.getOrderId());
        reservation.setExternalResourceId("faulty-" + serialNumber.trim());
        reservation.setResourceType("PhysicalDevice");
        reservation.setPartNumber(partNumber != null && !partNumber.isBlank() ? partNumber.trim() : "FAULTY-CPE");
        reservation.setSerialNumber(serialNumber.trim());
        reservation.setConfirmedSerialNumber(serialNumber.trim());
        reservation.setCollectionLocation(location);
        reservation.setQuantity(1);
        reservation.setStatus("faulty_returned");
        reservation.setCustodyStatus(CustodyEventType.FAULTY_RETURNED);
        reservation.setReservationNumber("FAULTY-" + IdGenerator.newId());
        reservation.setProvider(properties.normalizeProvider());
        reservation.setCreatedAt(now);
        reservation.setUpdatedAt(now);
        reservationRepository.save(reservation);

        AssetCustodyEventDocument event = new AssetCustodyEventDocument();
        event.setId(IdGenerator.newId());
        event.setTenantId(reservation.getTenantId());
        event.setReservationId(reservation.getId());
        event.setTaskId(taskId);
        event.setWorkOrderId(reservation.getWorkOrderId());
        event.setEventType(CustodyEventType.FAULTY_RETURNED);
        event.setSerialNumber(serialNumber.trim());
        event.setLocation(location);
        event.setNotes(notes != null ? notes : "Faulty equipment recovered for RMA/scrap");
        event.setActor(actor != null ? actor : "technician");
        event.setAlternateResourceIds(new ArrayList<>());
        event.setRescheduleSuggested(false);
        event.setCreatedAt(now);
        custodyEventRepository.save(event);

        log.info(
                "Faulty return recorded for task {} serial={} reservation={}",
                taskId,
                serialNumber.trim(),
                reservation.getId());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("event", toEventMap(event));
        body.put("reservation", reservationSummary(reservation));
        body.put("reschedule_suggested", false);
        return body;
    }

    public List<Map<String, Object>> listEvents(String taskId) {
        return custodyEventRepository.findByTaskIdOrderByCreatedAtDesc(taskId).stream()
                .map(AssetCustodyService::toEventMap)
                .toList();
    }

    public List<Map<String, Object>> listEventsForReservation(String reservationId) {
        return custodyEventRepository.findByReservationIdOrderByCreatedAtAsc(reservationId).stream()
                .map(AssetCustodyService::toEventMap)
                .toList();
    }

    /**
     * On task complete: mark reserved/in_custody lines as installed when evidence serials match,
     * and record custody events. Unmatched evidence serials are recorded as installed notes on the
     * task's first active reservation when present.
     */
    @Transactional
    public void syncInstalledSerialsFromEvidence(
            String taskId, String tenantId, List<String> installedSerials, String actor) {
        if (!properties.isEnabled() || installedSerials == null || installedSerials.isEmpty()) {
            return;
        }
        Set<String> serials = new LinkedHashSet<>();
        for (String s : installedSerials) {
            if (s != null && !s.isBlank()) {
                serials.add(s.trim());
            }
        }
        if (serials.isEmpty()) {
            return;
        }

        List<AssetReservationDocument> lines =
                reservationRepository.findByTaskIdOrderByCreatedAtDesc(taskId);
        Set<String> matched = new LinkedHashSet<>();
        for (AssetReservationDocument line : lines) {
            if (!isActiveForInstall(line.getStatus())) {
                continue;
            }
            String candidate =
                    firstNonBlank(line.getConfirmedSerialNumber(), line.getSerialNumber());
            if (candidate != null && containsIgnoreCase(serials, candidate)) {
                recordEvent(
                        taskId,
                        tenantId,
                        line.getId(),
                        CustodyEventType.INSTALLED,
                        candidate,
                        line.getCollectionLocation(),
                        "synced_from_evidence",
                        actor != null ? actor : "system",
                        false);
                matched.add(candidate.toLowerCase(Locale.ROOT));
            }
        }

        // Evidence serials not already on a reservation: attach install event to newest active line
        AssetReservationDocument fallback =
                lines.stream().filter(l -> isActiveForInstall(l.getStatus())).findFirst().orElse(null);
        if (fallback != null) {
            for (String serial : serials) {
                if (matched.contains(serial.toLowerCase(Locale.ROOT))) {
                    continue;
                }
                recordEvent(
                        taskId,
                        tenantId,
                        fallback.getId(),
                        CustodyEventType.INSTALLED,
                        serial,
                        fallback.getCollectionLocation(),
                        "evidence_serial_without_prior_reservation_match",
                        actor != null ? actor : "system",
                        false);
            }
        }
    }

    private static boolean isActiveForInstall(String status) {
        if (status == null) {
            return false;
        }
        String s = status.toLowerCase(Locale.ROOT);
        return "reserved".equals(s) || "in_custody".equals(s) || "collected".equals(s);
    }

    private static boolean containsIgnoreCase(Set<String> serials, String candidate) {
        String c = candidate.toLowerCase(Locale.ROOT);
        for (String s : serials) {
            if (s.equalsIgnoreCase(c)) {
                return true;
            }
        }
        return false;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        if (b != null && !b.isBlank()) {
            return b;
        }
        return null;
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw new BusinessRuleViolationException(
                    "Inventory provider is noop; enable stub or uim for custody tracking");
        }
    }

    private TaskInstanceDocument findTask(String taskId, String tenantId) {
        String tenant = tenantId != null && !tenantId.isBlank() ? tenantId : "default";
        return taskRepository
                .findById(taskId)
                .filter(t -> tenant.equals(t.getTenantId()) || t.getTenantId() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Task instance not found"));
    }

    /** Allow custody updates on reservations reserved under sibling tasks of the same work order. */
    private boolean sameWorkScope(String taskId, String tenantId, AssetReservationDocument reservation) {
        if (taskId.equals(reservation.getTaskId())) {
            return true;
        }
        TaskInstanceDocument task = findTask(taskId, tenantId);
        String orderId = task.getOrderId();
        return orderId != null
                && !orderId.isBlank()
                && orderId.equals(reservation.getWorkOrderId());
    }

    private static Map<String, Object> toEventMap(AssetCustodyEventDocument e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("reservation_id", e.getReservationId());
        m.put("task_id", e.getTaskId());
        m.put("event_type", e.getEventType());
        m.put("serial_number", e.getSerialNumber());
        m.put("location", e.getLocation());
        m.put("notes", e.getNotes());
        m.put("actor", e.getActor());
        m.put("alternate_resource_ids", e.getAlternateResourceIds());
        m.put("reschedule_suggested", e.isRescheduleSuggested());
        m.put("created_at", e.getCreatedAt());
        return m;
    }

    private static Map<String, Object> reservationSummary(AssetReservationDocument row) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.getId());
        m.put("status", row.getStatus());
        m.put("custody_status", row.getCustodyStatus());
        m.put("serial_number", row.getSerialNumber());
        m.put("confirmed_serial_number", row.getConfirmedSerialNumber());
        m.put("external_resource_id", row.getExternalResourceId());
        return m;
    }
}
