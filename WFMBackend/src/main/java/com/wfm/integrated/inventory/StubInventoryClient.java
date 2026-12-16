package com.wfm.integrated.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory demo inventory for local / WireMock-free testing. */
public final class StubInventoryClient implements InventoryClient {

    private static final List<InventoryResource> CATALOG =
            List.of(
                    new InventoryResource(
                            "stub-ont-001",
                            "PhysicalDevice",
                            "ONT-GPON",
                            "ONT-3200",
                            "SN-STUB-001",
                            "WAREHOUSE-CENTRAL",
                            "Available",
                            Map.of("vendor", "Nokia")),
                    new InventoryResource(
                            "stub-ont-002",
                            "PhysicalDevice",
                            "ONT-GPON",
                            "ONT-3200",
                            "SN-STUB-002",
                            "VAN-TECH-1",
                            "Available",
                            Map.of("vendor", "Nokia")),
                    new InventoryResource(
                            "stub-splitter-01",
                            "Equipment",
                            "1x8 Splitter",
                            "SPL-1X8",
                            "SN-SPL-01",
                            "REGIONAL-STORE-N",
                            "Available",
                            Map.of()));

    private final Map<String, String> reserved = new ConcurrentHashMap<>();
    private final java.util.Set<String> installed = ConcurrentHashMap.newKeySet();
    private final java.util.Set<String> faultyReturned = ConcurrentHashMap.newKeySet();

    @Override
    public List<InventoryResource> search(InventorySearchQuery query) {
        String q = lower(query.q());
        String part = lower(query.partNumber());
        String serial = lower(query.serialNumber());
        String resourceId = query.resourceId();
        String location = lower(query.location());
        int limit = query.limit() > 0 ? query.limit() : 20;

        List<InventoryResource> out = new ArrayList<>();
        for (InventoryResource r : CATALOG) {
            if (reserved.containsKey(r.id()) && query.availableOnly()) {
                continue;
            }
            if (resourceId != null && !resourceId.isBlank() && !resourceId.equals(r.id())) {
                continue;
            }
            if (part != null && !part.isBlank() && !lower(r.partNumber()).contains(part)) {
                continue;
            }
            if (serial != null && !serial.isBlank() && !lower(r.serialNumber()).contains(serial)) {
                continue;
            }
            if (location != null
                    && !location.isBlank()
                    && !lower(r.stockLocation()).contains(location)) {
                continue;
            }
            if (q != null
                    && !q.isBlank()
                    && !(lower(r.partNumber()).contains(q)
                            || lower(r.serialNumber()).contains(q)
                            || lower(r.name()).contains(q)
                            || lower(r.id()).contains(q))) {
                continue;
            }
            out.add(r);
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    @Override
    public InventoryReservationResult reserve(InventoryReserveRequest request) {
        String resourceId = request.externalResourceId();
        if (resourceId == null || resourceId.isBlank()) {
            throw new IllegalArgumentException("externalResourceId is required");
        }
        InventoryResource match =
                CATALOG.stream()
                        .filter(r -> r.id().equals(resourceId))
                        .findFirst()
                        .orElse(
                                new InventoryResource(
                                        resourceId,
                                        request.resourceType(),
                                        request.partNumber(),
                                        request.partNumber(),
                                        request.serialNumber(),
                                        request.collectionLocation(),
                                        "Available",
                                        Map.of()));
        if (reserved.containsKey(resourceId)) {
            throw new com.wfm.integrated.common.exception.BusinessRuleViolationException(
                    "Resource already reserved: " + resourceId);
        }
        String reservationNumber =
                "WFM-STUB-"
                        + (request.workOrderId() != null ? request.workOrderId() : "wo")
                        + "-"
                        + UUID.randomUUID().toString().substring(0, 8);
        reserved.put(resourceId, reservationNumber);
        String location =
                request.collectionLocation() != null && !request.collectionLocation().isBlank()
                        ? request.collectionLocation()
                        : match.stockLocation();
        return new InventoryReservationResult(reservationNumber, resourceId, "reserved", location);
    }

    @Override
    public void unreserve(String reservationNumber, String externalResourceId) {
        if (externalResourceId != null) {
            reserved.remove(externalResourceId);
        }
    }

    @Override
    public List<InventoryResource> suggestAlternatives(
            String partNumber, String excludeResourceId, String preferredLocation) {
        String part = lower(partNumber);
        List<InventoryResource> out = new ArrayList<>();
        for (InventoryResource r : CATALOG) {
            if (excludeResourceId != null && excludeResourceId.equals(r.id())) {
                continue;
            }
            if (reserved.containsKey(r.id())) {
                continue;
            }
            if (part != null && !part.isBlank() && !lower(r.partNumber()).contains(part)) {
                continue;
            }
            out.add(r);
        }
        // Prefer same location family first
        if (preferredLocation != null && !preferredLocation.isBlank()) {
            String pref = lower(preferredLocation);
            out.sort(
                    (a, b) -> {
                        boolean aMatch = lower(a.stockLocation()).contains(pref);
                        boolean bMatch = lower(b.stockLocation()).contains(pref);
                        if (aMatch == bMatch) {
                            return 0;
                        }
                        return aMatch ? -1 : 1;
                    });
        }
        return out;
    }

    @Override
    public void consumeInstall(InventoryConsumeRequest request) {
        if (request.externalResourceId() != null) {
            reserved.remove(request.externalResourceId());
            installed.add(request.externalResourceId());
        }
    }

    @Override
    public void returnUnused(String reservationNumber, String externalResourceId) {
        unreserve(reservationNumber, externalResourceId);
    }

    @Override
    public void returnFaulty(InventoryFaultyReturnRequest request) {
        if (request != null && request.externalResourceId() != null) {
            reserved.remove(request.externalResourceId());
            faultyReturned.add(request.externalResourceId());
        }
    }

    /** Test helper: whether a resource was consumed/installed via stub. */
    public boolean wasInstalled(String resourceId) {
        return installed.contains(resourceId);
    }

    /** Test helper: whether a faulty return was recorded via stub. */
    public boolean wasFaultyReturned(String resourceId) {
        return faultyReturned.contains(resourceId);
    }

    private static String lower(String s) {
        return s == null ? null : s.toLowerCase(Locale.ROOT);
    }
}
