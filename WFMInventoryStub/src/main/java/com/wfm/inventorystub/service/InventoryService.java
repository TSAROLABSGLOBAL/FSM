package com.wfm.inventorystub.service;

import com.wfm.inventorystub.domain.FaultEvidenceRefs;
import com.wfm.inventorystub.domain.FaultSeverity;
import com.wfm.inventorystub.domain.FaultStatus;
import com.wfm.inventorystub.domain.LifecycleState;
import com.wfm.inventorystub.domain.PlaceEntity;
import com.wfm.inventorystub.domain.ResourceEntity;
import com.wfm.inventorystub.repository.PlaceRepository;
import com.wfm.inventorystub.repository.ResourceRepository;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Read/search/update operations over UIM resources. */
@Service
public class InventoryService {

    /** UIM resourceStatus of a device that is in service at a customer premise. */
    private static final String STATUS_INSTALLED = "Installed";
    /** Warehouse stock that can still be reserved. */
    private static final String STATUS_AVAILABLE = "Available";
    /** Faulty stock — excluded from availability searches. */
    private static final String STATUS_ALARM = "Alarm";

    /**
     * Fault attributes a PATCH may set, either as top-level fields or as
     * {@code resourceCharacteristic} entries. Replacement and disposition fields stay on their
     * own endpoints.
     */
    private static final Set<String> FAULT_FIELDS = Set.of(
            "faultStatus", "faultCode", "faultSeverity", "faultReason", "faultDescription",
            "faultTicketId", "faultReportedBy", "faultClearedBy", "faultTaskId",
            "faultWorkOrderId", "faultReportId", "faultEvidenceRefs");

    private final ResourceRepository resourceRepository;
    private final PlaceRepository placeRepository;
    private final FaultEventRecorder faultEvents;

    public InventoryService(ResourceRepository resourceRepository, PlaceRepository placeRepository,
                            FaultEventRecorder faultEvents) {
        this.resourceRepository = resourceRepository;
        this.placeRepository = placeRepository;
        this.faultEvents = faultEvents;
    }

    /**
     * A resource together with the place it sits at and its great-circle distance (km) from a
     * query origin. Used by the location-scoped "devices nearby" search.
     */
    public record NearbyMatch(ResourceEntity resource, PlaceEntity place, double distanceKm) {
    }

    /**
     * Finds resources whose assigned place falls within {@code radiusKm} of the origin, ordered by
     * ascending distance. Resources with no place, or a place lacking coordinates, are skipped.
     */
    @Transactional(readOnly = true)
    public List<NearbyMatch> searchNearby(NearbyCriteria c) {
        if (c.lat() == null || c.lon() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "lat and lng are required");
        }
        double radiusKm = c.radiusKm() != null && c.radiusKm() > 0 ? c.radiusKm() : 50.0;
        int limit = c.limit() <= 0 ? 200 : c.limit();

        return resourceRepository.findAll().stream()
                .filter(r -> c.type() == null || c.type().isBlank() || c.type().equalsIgnoreCase(r.getType()))
                .filter(r -> c.resourceStatus() == null || c.resourceStatus().isBlank()
                        || c.resourceStatus().equalsIgnoreCase(r.getResourceStatus()))
                .filter(r -> r.getPlace() != null && !r.getPlace().isBlank())
                .map(r -> {
                    PlaceEntity place = placeRepository.findById(r.getPlace()).orElse(null);
                    if (place == null || place.getLatitude() == null || place.getLongitude() == null) {
                        return null;
                    }
                    if (c.countryCode() != null && !c.countryCode().isBlank()
                            && !c.countryCode().equalsIgnoreCase(place.getCountryCode())) {
                        return null;
                    }
                    Double km = GeoUtils.haversineKm(c.lat(), c.lon(), place.getLatitude(), place.getLongitude());
                    if (km == null || km > radiusKm) {
                        return null;
                    }
                    return new NearbyMatch(r, place, km);
                })
                .filter(m -> m != null)
                .sorted(Comparator.comparingDouble(NearbyMatch::distanceKm))
                .limit(limit)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ResourceEntity> search(SearchCriteria c) {
        List<ResourceEntity> matches = resourceRepository.findAll().stream()
                .filter(r -> matches(r, c))
                .toList();
        int from = Math.min(c.offset(), matches.size());
        int to = Math.min(from + (c.limit() <= 0 ? 200 : c.limit()), matches.size());
        return matches.subList(from, to);
    }

    @Transactional(readOnly = true)
    public long countMatches(SearchCriteria c) {
        return resourceRepository.findAll().stream().filter(r -> matches(r, c)).count();
    }

    @Transactional(readOnly = true)
    public ResourceEntity getById(String id) {
        return resourceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Resource not found: " + id));
    }

    /**
     * Applies a UIM merge-patch style body. Supported keys: lifecycleState, lifecycleSubState,
     * resourceStatus, customerId, serviceId, place, assetTag, networkLocation, the descriptive
     * make/model fields, fault attributes ({@code faultStatus}, {@code faultCode},
     * {@code faultSeverity}, and the related fault fields), and resourceCharacteristic (array of
     * {name,value} or a flat object). Fault attributes may also arrive as characteristics.
     *
     * <p>A lifecycleState change is appended to the resource's fault history with source
     * {@code F4/PATCH}. When {@code faultStatus} actually changes, {@code resourceStatus} is
     * derived (available stock becomes {@code Alarm} while faulty, and {@code Alarm} returns to
     * {@code Available} when the fault is cleared; an in-service device stays {@code Installed})
     * and a {@code FAULT_REPORTED} or {@code FAULT_CLEARED} event is written with source
     * {@code PATCH}. An explicit {@code resourceStatus} in the same body is applied first, then
     * that derivation runs. Replacement and disposition fields stay on their own endpoints.
     */
    @Transactional
    public ResourceEntity patch(String id, Map<String, Object> body) {
        ResourceEntity r = getById(id);
        if (body == null) {
            body = Map.of();
        }
        rejectManagedFields(body);
        Map<String, Object> faultUpdates = faultUpdates(body);
        String previousLifecycleState = r.getLifecycleState();
        String previousFaultStatus = normalizedFaultStatus(r.getFaultStatus());
        String requestedLifecycleState = stringValue(body, "lifecycleState");
        String requestedFaultStatus = requestedFaultStatus(faultUpdates);
        if (requestedLifecycleState != null) {
            requireLifecycleTransitionAllowed(r, requestedLifecycleState);
        }
        boolean faultStatusChanged = requestedFaultStatus != null
                && !requestedFaultStatus.equals(previousFaultStatus);
        if (faultStatusChanged) {
            validateFaultStatusChange(r, requestedFaultStatus, requestedLifecycleState, faultUpdates);
        }
        validateFaultSeverity(faultUpdates);

        applyString(body, "lifecycleState", r::setLifecycleState);
        applyString(body, "lifecycleSubState", r::setLifecycleSubState);
        applyString(body, "resourceStatus", r::setResourceStatus);
        applyString(body, "customerId", r::setCustomerId);
        applyString(body, "serviceId", r::setServiceId);
        applyString(body, "place", r::setPlace);
        applyString(body, "manufacturer", r::setManufacturer);
        applyString(body, "modelNumber", r::setModelNumber);
        applyString(body, "operator", r::setOperator);
        applyString(body, "category", r::setCategory);
        applyString(body, "equipmentType", r::setEquipmentType);
        applyString(body, "ipAddress", r::setIpAddress);
        applyString(body, "macId", r::setMacId);
        applyString(body, "assetTag", r::setAssetTag);
        applyString(body, "networkLocation", r::setNetworkLocation);
        applyCharacteristics(body.get("resourceCharacteristic"), r);
        applyFaultUpdates(r, faultUpdates);
        if (faultStatusChanged) {
            applyFaultStatusTransition(r, previousLifecycleState, requestedFaultStatus);
        }
        r.setUpdatedAt(OffsetDateTime.now());
        ResourceEntity saved = resourceRepository.save(r);
        if (requestedLifecycleState != null && !requestedLifecycleState.equals(previousLifecycleState)) {
            faultEvents.recordLifecycleChange(saved.getId(), previousLifecycleState,
                    saved.getLifecycleState(), stringValue(body, "actor"), "PATCH /resource");
        }
        if (faultStatusChanged) {
            faultEvents.recordFaultStatusChange(saved, previousLifecycleState, stringValue(body, "actor"));
        }
        return saved;
    }

    /**
     * Terminal lifecycle states are one-way: a scrapped or retired device cannot come back.
     * Unknown (tenant-specific) states stay accepted so existing integrations keep working.
     */
    private void requireLifecycleTransitionAllowed(ResourceEntity r, String target) {
        String current = r.getLifecycleState();
        if (LifecycleState.isTerminal(current) && !target.equalsIgnoreCase(current)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + r.getId() + " is in terminal lifecycleState " + current
                            + " and cannot move to " + target);
        }
    }

    /** Replacement and disposition state must go through their workflow endpoints, not a blind patch. */
    private void rejectManagedFields(Map<String, Object> body) {
        for (String key : List.of("dispositionAction", "dispositionStatus", "rmaNumber")) {
            if (body.containsKey(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        key + " is managed by POST /resource/{id}/disposition");
            }
        }
        for (String key : List.of("replacedByResourceId", "replacesResourceId")) {
            if (body.containsKey(key)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        key + " is managed by POST /resource/{id}/replace");
            }
        }
    }

    private String stringValue(Map<String, Object> body, String key) {
        Object value = body.get(key);
        return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    private void applyCharacteristics(Object characteristic, ResourceEntity r) {
        if (characteristic == null) {
            return;
        }
        if (characteristic instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    Object name = m.get("name");
                    Object value = m.get("value");
                    if (name != null && value != null) {
                        setCharacteristic(r, name.toString(), value.toString());
                    }
                }
            }
        } else if (characteristic instanceof Map<?, ?> map) {
            ((Map<String, Object>) map).forEach((k, v) -> setCharacteristic(r, k, String.valueOf(v)));
        }
    }

    private void setCharacteristic(ResourceEntity r, String name, String value) {
        if (FAULT_FIELDS.contains(name)) {
            return;
        }
        switch (name) {
            case "stockLocation" -> r.setStockLocation(value);
            case "availableQuantity" -> r.setAvailableQuantity(parseDouble(value));
            default -> r.getCharacteristics().put(name, value);
        }
    }

    /**
     * Fault attributes from the body, with top-level keys overriding the same name sent as a
     * resource characteristic.
     */
    private Map<String, Object> faultUpdates(Map<String, Object> body) {
        Map<String, Object> updates = new LinkedHashMap<>();
        collectFaultCharacteristics(body.get("resourceCharacteristic"), updates);
        for (String key : FAULT_FIELDS) {
            if (body.containsKey(key)) {
                updates.put(key, body.get(key));
            }
        }
        return updates;
    }

    private void collectFaultCharacteristics(Object characteristic, Map<String, Object> into) {
        if (characteristic instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> entry) {
                    Object name = entry.get("name");
                    if (name != null && FAULT_FIELDS.contains(name.toString())) {
                        into.put(name.toString(), entry.get("value"));
                    }
                }
            }
        } else if (characteristic instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && FAULT_FIELDS.contains(entry.getKey().toString())) {
                    into.put(entry.getKey().toString(), entry.getValue());
                }
            }
        }
    }

    /** {@code null} when faultStatus was omitted. Rejects a blank or unknown value. */
    private String requestedFaultStatus(Map<String, Object> faultUpdates) {
        if (!faultUpdates.containsKey("faultStatus") || faultUpdates.get("faultStatus") == null) {
            return null;
        }
        String raw = faultUpdates.get("faultStatus").toString();
        if (raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "faultStatus must be NONE or FAULTY");
        }
        String normalized = FaultStatus.normalize(raw);
        if (!FaultStatus.NONE.equals(normalized) && !FaultStatus.FAULTY.equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown faultStatus '" + raw.trim() + "' (expected one of NONE | FAULTY)");
        }
        return normalized;
    }

    private void validateFaultSeverity(Map<String, Object> faultUpdates) {
        Object raw = faultUpdates.get("faultSeverity");
        if (raw == null || raw.toString().isBlank()) {
            return;
        }
        if (!FaultSeverity.isKnown(raw.toString())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown faultSeverity '" + raw.toString().trim() + "' (expected one of "
                            + String.join(" | ", FaultSeverity.all()) + ")");
        }
    }

    /**
     * A transition to FAULTY needs a fault code and cannot land on a scrapped or retired device.
     * Repeating FAULTY, or clearing a fault, is an update of the current episode.
     */
    private void validateFaultStatusChange(ResourceEntity r, String requestedFaultStatus,
                                           String requestedLifecycleState, Map<String, Object> faultUpdates) {
        if (!FaultStatus.FAULTY.equals(requestedFaultStatus)) {
            return;
        }
        String lifecycle = requestedLifecycleState != null && !requestedLifecycleState.isBlank()
                ? requestedLifecycleState
                : r.getLifecycleState();
        if (LifecycleState.isTerminal(r.getLifecycleState()) || LifecycleState.isTerminal(lifecycle)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Resource " + r.getId() + " is in terminal lifecycleState "
                            + LifecycleState.normalize(lifecycle)
                            + " and cannot be marked faulty");
        }
        if (blank(faultText(faultUpdates, "faultCode")) && blank(r.getFaultCode())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "faultCode is required when setting faultStatus to FAULTY");
        }
    }

    private void applyFaultUpdates(ResourceEntity r, Map<String, Object> updates) {
        applyFaultText(updates, "faultCode", r::setFaultCode);
        applyFaultText(updates, "faultReason", r::setFaultReason);
        applyFaultText(updates, "faultDescription", r::setFaultDescription);
        applyFaultText(updates, "faultTicketId", r::setFaultTicketId);
        applyFaultText(updates, "faultReportedBy", r::setFaultReportedBy);
        applyFaultText(updates, "faultClearedBy", r::setFaultClearedBy);
        applyFaultText(updates, "faultTaskId", r::setFaultTaskId);
        applyFaultText(updates, "faultWorkOrderId", r::setFaultWorkOrderId);
        applyFaultText(updates, "faultReportId", r::setFaultReportId);
        Object severity = updates.get("faultSeverity");
        if (severity != null && !severity.toString().isBlank()) {
            r.setFaultSeverity(FaultSeverity.normalize(severity.toString()));
        }
        Object evidence = updates.get("faultEvidenceRefs");
        if (evidence != null) {
            applyEvidence(evidence, r);
        }
        Object status = updates.get("faultStatus");
        if (status != null && !status.toString().isBlank()) {
            r.setFaultStatus(FaultStatus.normalize(status.toString()));
        }
    }

    private void applyFaultText(Map<String, Object> updates, String key,
                                java.util.function.Consumer<String> setter) {
        String value = faultText(updates, key);
        if (!blank(value)) {
            setter.accept(value);
        }
    }

    private String faultText(Map<String, Object> updates, String key) {
        Object value = updates.get(key);
        if (value == null || value instanceof List<?>) {
            return null;
        }
        return value.toString().trim();
    }

    private void applyEvidence(Object value, ResourceEntity r) {
        String stored;
        if (value instanceof List<?> list) {
            stored = FaultEvidenceRefs.join(list.stream()
                    .filter(item -> item != null && !item.toString().isBlank())
                    .map(item -> item.toString().trim())
                    .toList());
        } else {
            String text = value.toString().trim();
            stored = text.isEmpty() ? null : text;
        }
        if (stored != null) {
            r.setFaultEvidenceRefs(stored);
        }
    }

    /**
     * Bookkeeping for a real faultStatus transition, then the resourceStatus that follows from it.
     * Available stock becomes Alarm while faulty; Alarm returns to Available once the fault is
     * cleared. Installed, reserved, and suspended devices keep the status already on the resource.
     */
    private void applyFaultStatusTransition(ResourceEntity r, String previousLifecycle, String status) {
        if (FaultStatus.FAULTY.equals(status)) {
            r.setFaultCount((r.getFaultCount() == null ? 0 : r.getFaultCount()) + 1);
            r.setFaultReportedAt(OffsetDateTime.now());
            r.setFaultClearedBy(null);
            r.setFaultClearedAt(null);
            if (r.getPreFaultLifecycleState() == null) {
                r.setPreFaultLifecycleState(previousLifecycle);
            }
            if (blank(r.getFaultSeverity())) {
                r.setFaultSeverity(FaultSeverity.MAJOR);
            }
            if (STATUS_AVAILABLE.equalsIgnoreCase(r.getResourceStatus())) {
                r.setResourceStatus(STATUS_ALARM);
            }
            return;
        }
        r.setFaultClearedAt(OffsetDateTime.now());
        r.setPreFaultLifecycleState(null);
        if (STATUS_ALARM.equalsIgnoreCase(r.getResourceStatus())) {
            r.setResourceStatus(STATUS_AVAILABLE);
        }
    }

    private String normalizedFaultStatus(String value) {
        String normalized = FaultStatus.normalize(value);
        return normalized == null ? FaultStatus.NONE : normalized;
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private Double parseDouble(String value) {
        try {
            return Double.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void applyString(Map<String, Object> body, String key, java.util.function.Consumer<String> setter) {
        if (body.containsKey(key) && body.get(key) != null) {
            setter.accept(body.get(key).toString());
        }
    }

    private boolean matches(ResourceEntity r, SearchCriteria c) {
        if (c.type() != null && !c.type().isBlank() && !c.type().equalsIgnoreCase("all")
                && !c.type().equalsIgnoreCase(r.getType())) {
            return false;
        }
        if (c.installedOnly() && !isInstalled(r)) {
            return false;
        }
        if (notEqual(c.partNumber(), r.getPartNumber())) {
            return false;
        }
        if (notEqual(c.serialNumber(), r.getSerialNumber())) {
            return false;
        }
        if (notEqual(c.resourceStatus(), r.getResourceStatus())) {
            return false;
        }
        if (notEqual(c.lifecycleState(), r.getLifecycleState())) {
            return false;
        }
        if (notEqual(c.lifecycleSubState(), r.getLifecycleSubState())) {
            return false;
        }
        if (notEqual(c.networkLocation(), r.getNetworkLocation())) {
            return false;
        }
        if (notEqual(c.stockLocation(), r.getStockLocation())) {
            return false;
        }
        if (notEqual(c.name(), r.getName())) {
            return false;
        }
        if (notEqual(c.assetTag(), r.getAssetTag())) {
            return false;
        }
        if (notEqual(c.category(), r.getCategory())) {
            return false;
        }
        if (notEqual(c.equipmentType(), r.getEquipmentType())) {
            return false;
        }
        if (notEqual(c.place(), r.getPlace())) {
            return false;
        }
        if (notEqual(c.customerId(), r.getCustomerId())) {
            return false;
        }
        if (notEqual(c.serviceId(), r.getServiceId())) {
            return false;
        }
        if (c.macId() != null && !c.macId().isBlank() && !macEquals(c.macId(), r.getMacId())) {
            return false;
        }
        // make/model are free-text friendly: "Nokia", "DJE-24" both match.
        if (c.manufacturer() != null && !c.manufacturer().isBlank()
                && !contains(r.getManufacturer(), c.manufacturer().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (c.modelNumber() != null && !c.modelNumber().isBlank()
                && !contains(r.getModelNumber(), c.modelNumber().toLowerCase(Locale.ROOT))) {
            return false;
        }
        if (c.faultStatus() != null && !c.faultStatus().isBlank()
                && !FaultStatus.normalize(c.faultStatus()).equals(effectiveFaultStatus(r))) {
            return false;
        }
        if (c.q() != null && !c.q().isBlank() && !matchesFreeText(r, c.q())) {
            return false;
        }
        if (c.city() != null && !c.city().isBlank() && !matchesPlaceCity(r, c.city())) {
            return false;
        }
        return true;
    }

    /** A device is in service when UIM flipped its status to Installed or its lifecycle to INSTALLED. */
    private boolean isInstalled(ResourceEntity r) {
        return STATUS_INSTALLED.equalsIgnoreCase(r.getResourceStatus())
                || LifecycleState.INSTALLED.equalsIgnoreCase(r.getLifecycleState());
    }

    /** Resources that never faulted are treated as NONE so {@code faultStatus=NONE} finds them. */
    private String effectiveFaultStatus(ResourceEntity r) {
        String status = FaultStatus.normalize(r.getFaultStatus());
        return status == null ? FaultStatus.NONE : status;
    }

    /** MAC comparison ignoring separators and case: 00:11:22 == 00-11-22 == 001122. */
    private boolean macEquals(String criteria, String actual) {
        if (actual == null) {
            return false;
        }
        return normalizeMac(criteria).equals(normalizeMac(actual));
    }

    private String normalizeMac(String mac) {
        return mac.replaceAll("[^0-9A-Fa-f]", "").toLowerCase(Locale.ROOT);
    }

    /** True when the resource's assigned place has a city matching (case-insensitive substring). */
    private boolean matchesPlaceCity(ResourceEntity r, String city) {
        if (r.getPlace() == null || r.getPlace().isBlank()) {
            return false;
        }
        return placeRepository.findById(r.getPlace())
                .map(PlaceEntity::getCity)
                .map(placeCity -> contains(placeCity, city.toLowerCase(Locale.ROOT)))
                .orElse(false);
    }

    private boolean matchesFreeText(ResourceEntity r, String q) {
        String needle = q.toLowerCase(Locale.ROOT);
        return contains(r.getPartNumber(), needle)
                || contains(r.getSerialNumber(), needle)
                || contains(r.getName(), needle)
                || contains(r.getId(), needle)
                || contains(r.getManufacturer(), needle)
                || contains(r.getModelNumber(), needle)
                || contains(r.getIpAddress(), needle)
                || contains(r.getMacId(), needle)
                || contains(r.getAssetTag(), needle);
    }

    private boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }

    private boolean notEqual(String criteria, String actual) {
        return criteria != null && !criteria.isBlank() && !criteria.equalsIgnoreCase(actual);
    }
}
