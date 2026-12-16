package com.wfm.integrated.integration.inventory.web;

import com.wfm.integrated.integration.inventory.InventoryStubClient;
import com.wfm.integrated.integration.inventory.dto.NearbyResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchQuery;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchResult;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * WFM-facing inventory API. Proxies device searches to the UIM inventory stub and applies
 * WFM business filters (availability + free-text matching on part / model / serial number) so
 * the WFMApp task detail can search for and assign devices.
 */
@RestController
@RequestMapping("/inventory")
public class ResourceInventoryController {

    private static final Logger log = LoggerFactory.getLogger(ResourceInventoryController.class);

    /** Only warehouse-available stock may be assigned to a task. */
    private static final String AVAILABLE = "Available";

    /** In-service devices a technician can mark faulty. */
    private static final String INSTALLED = "Installed";

    private static final String ASSIGNED = "ASSIGNED";

    /** Page size requested from the inventory stub for the faulty-device search. */
    private static final int INSTALLED_SEARCH_LIMIT = 200;

    /** How many available resources to pull from UIM before applying in-memory contains filters. */
    private static final int SEARCH_POOL = 500;

    private final InventoryStubClient inventoryStubClient;

    public ResourceInventoryController(InventoryStubClient inventoryStubClient) {
        this.inventoryStubClient = inventoryStubClient;
    }

    /**
     * {@code GET /inventory/devices/search} — search assignable (Available) devices by part number,
     * model number, serial number and/or city (matched against the device's assigned place city).
     * Filters are optional and matched case-insensitively as a substring so partial input still
     * returns results.
     */
    @GetMapping("/devices/search")
    public DeviceSearchResponse searchDevices(
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String modelNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String city,
            @RequestParam(defaultValue = "50") int limit) {

        ResourceSearchQuery query =
                ResourceSearchQuery.builder()
                        .type(blankToNull(type))
                        .resourceStatus(AVAILABLE)
                        .city(blankToNull(city))
                        .limit(SEARCH_POOL)
                        .build();

        ResourceSearchResult result = inventoryStubClient.searchResources(query);
        List<ResourceDto> available = result.resources() != null ? result.resources() : List.of();

        String part = normalize(partNumber);
        String model = normalize(modelNumber);
        String serial = normalize(serialNumber);

        List<ResourceDto> matches =
                available.stream()
                        .filter(r -> AVAILABLE.equalsIgnoreCase(r.resourceStatus()))
                        .filter(r -> part == null || contains(r.partNumber(), part))
                        .filter(r -> model == null || contains(r.modelNumber(), model))
                        .filter(r -> serial == null || contains(r.serialNumber(), serial))
                        .toList();

        int cap = limit <= 0 ? matches.size() : Math.min(limit, matches.size());
        List<ResourceDto> page = matches.subList(0, cap);
        log.debug(
                "Inventory device search part={} model={} serial={} city={} -> {} match(es)",
                part, model, serial, city, matches.size());
        return new DeviceSearchResponse(page, matches.size());
    }

    /**
     * {@code GET /inventory/devices/installed/search} — search in-service devices that are still
     * assigned to a customer. The inventory stub is always queried with {@code resourceStatus=Installed},
     * {@code lifecycleSubState=ASSIGNED}, {@code limit=200} and {@code offset=0}. Part number, serial
     * number, MAC id, asset tag and model number are optional and matched case-insensitively.
     */
    @GetMapping("/devices/installed/search")
    public DeviceSearchResponse searchInstalledDevices(
            @RequestParam(required = false) String partNumber,
            @RequestParam(required = false) String serialNumber,
            @RequestParam(required = false) String macId,
            @RequestParam(required = false) String assetTag,
            @RequestParam(required = false) String modelNumber) {

        String part = normalize(partNumber);
        String serial = normalize(serialNumber);
        String mac = normalize(macId);
        String asset = normalize(assetTag);
        String model = normalize(modelNumber);

        ResourceSearchQuery.Builder narrowed = installedAssignedQuery()
                .partNumber(blankToNull(partNumber))
                .serialNumber(blankToNull(serialNumber))
                .macId(blankToNull(macId))
                .assetTag(blankToNull(assetTag))
                .modelNumber(blankToNull(modelNumber));
        List<ResourceDto> matches = installedMatches(inventoryStubClient.searchResources(narrowed.build()));
        matches = applyIdentityContains(matches, part, serial, mac, asset, model);

        boolean anyIdentity = part != null || serial != null || mac != null || asset != null || model != null;
        if (matches.isEmpty() && anyIdentity) {
            // The stub matches part/serial/MAC/asset exactly. A partial value misses, so fall back
            // to the installed+assigned pool and apply a contains match.
            matches = applyIdentityContains(
                    installedMatches(inventoryStubClient.searchResources(installedAssignedQuery().build())),
                    part, serial, mac, asset, model);
        }

        log.debug(
                "Installed device search part={} serial={} mac={} asset={} model={} -> {} match(es)",
                part, serial, mac, asset, model, matches.size());
        return new DeviceSearchResponse(matches, matches.size());
    }

    /**
     * {@code GET /inventory/devices/nearby} — find assignable devices near a location, ordered by
     * distance. The origin is typically a task's service location or a technician's base/current
     * location (the caller passes its lat/lng). Optional filters: type, countryCode, and radiusKm
     * (defaults to 50km). Only {@code Available} devices are returned unless {@code resourceStatus}
     * is overridden.
     */
    @GetMapping("/devices/nearby")
    public NearbyDeviceSearchResponse searchNearbyDevices(
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "50") double radiusKm,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String countryCode,
            @RequestParam(required = false) String resourceStatus,
            @RequestParam(defaultValue = "50") int limit) {

        String status = blankToNull(resourceStatus) != null ? resourceStatus : AVAILABLE;
        List<NearbyResourceDto> matches = inventoryStubClient.searchNearby(
                lat, lng, radiusKm, blankToNull(type), status, blankToNull(countryCode), limit);

        log.debug(
                "Inventory nearby search lat={} lng={} radiusKm={} status={} -> {} match(es)",
                lat, lng, radiusKm, status, matches.size());
        return new NearbyDeviceSearchResponse(matches, matches.size());
    }

    private static ResourceSearchQuery.Builder installedAssignedQuery() {
        return ResourceSearchQuery.builder()
                .resourceStatus(INSTALLED)
                .lifecycleSubState(ASSIGNED)
                .limit(INSTALLED_SEARCH_LIMIT)
                .offset(0);
    }

    private static List<ResourceDto> installedMatches(ResourceSearchResult result) {
        List<ResourceDto> resources = result != null && result.resources() != null
                ? result.resources()
                : List.of();
        return resources.stream()
                .filter(r -> INSTALLED.equalsIgnoreCase(r.resourceStatus()))
                .filter(r -> ASSIGNED.equalsIgnoreCase(r.lifecycleSubState()))
                .toList();
    }

    private static List<ResourceDto> applyIdentityContains(
            List<ResourceDto> devices, String part, String serial, String mac, String asset, String model) {
        return devices.stream()
                .filter(r -> part == null || contains(r.partNumber(), part))
                .filter(r -> serial == null || contains(r.serialNumber(), serial))
                .filter(r -> mac == null || macContains(r.macId(), mac))
                .filter(r -> asset == null || contains(r.assetTag(), asset))
                .filter(r -> model == null || contains(r.modelNumber(), model))
                .toList();
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }

    /** MAC comparison ignores separators: {@code 00:11} matches {@code 001122}. */
    private static boolean macContains(String haystack, String needle) {
        if (haystack == null) {
            return false;
        }
        String normalizedNeedle = needle.replaceAll("[^0-9a-f]", "");
        if (normalizedNeedle.isEmpty()) {
            return contains(haystack, needle);
        }
        return haystack.replaceAll("[^0-9A-Fa-f]", "").toLowerCase(Locale.ROOT).contains(normalizedNeedle);
    }

    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Response envelope for the WFMApp device search pane. */
    public record DeviceSearchResponse(List<ResourceDto> items, long total) {}

    /** Response envelope for the "devices near a task / technician" pane. */
    public record NearbyDeviceSearchResponse(List<NearbyResourceDto> items, long total) {}
}
