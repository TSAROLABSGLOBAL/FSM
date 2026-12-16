package com.wfm.integrated.integration.inventory;

import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.integration.inventory.config.InventoryProperties;
import com.wfm.integrated.integration.inventory.dto.BulkReservationRequest;
import com.wfm.integrated.integration.inventory.dto.NearbyResourceDto;
import com.wfm.integrated.integration.inventory.dto.PlaceDto;
import com.wfm.integrated.integration.inventory.dto.ReservationDeviceRequest;
import com.wfm.integrated.integration.inventory.dto.ReservationDto;
import com.wfm.integrated.integration.inventory.dto.ReserveResourceRequest;
import com.wfm.integrated.integration.inventory.dto.ReplacementResultDto;
import com.wfm.integrated.integration.inventory.dto.ResourceDto;
import com.wfm.integrated.integration.inventory.dto.ResourceRef;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchQuery;
import com.wfm.integrated.integration.inventory.dto.ResourceSearchResult;
import com.wfm.integrated.integration.inventory.dto.UnreserveResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;

/**
 * Typed client for every business endpoint exposed by the WFM Inventory Stub (UIM resource
 * inventory management v4). Configure the target via {@code wfm.integration.inventory.base-url},
 * which must already include the {@code /Inventory/RSOpenAPI/resourceInventoryManagement/v4} path.
 *
 * <p>Downstream failures (4xx/5xx or transport errors) are surfaced as {@link
 * DownstreamServiceException} carrying the HTTP status code so callers can translate them.
 */
@Component
public class InventoryStubClient {

    private static final Logger log = LoggerFactory.getLogger(InventoryStubClient.class);

    private static final String PHYSICAL_DEVICE = "/physicalDevice";
    private static final String EQUIPMENT = "/equipment";
    private static final String LOGICAL_DEVICE = "/logicalDevice";
    private static final String RESOURCE = "/resource";
    private static final String PLACE = "/place";
    private static final String RESERVATION = "/resourceReservation";

    private static final ParameterizedTypeReference<List<ResourceDto>> RESOURCE_LIST =
            new ParameterizedTypeReference<>() {};

    private static final ParameterizedTypeReference<List<NearbyResourceDto>> NEARBY_LIST =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;

    public InventoryStubClient(InventoryProperties properties, RestClient.Builder builder) {
        String base = properties.baseUrl() != null ? properties.baseUrl() : "";
        this.restClient = builder.baseUrl(base.replaceAll("/$", "")).build();
    }

    // ------------------------------------------------------------------
    // Physical devices
    // ------------------------------------------------------------------

    public ResourceSearchResult searchPhysicalDevices(ResourceSearchQuery query) {
        return search(PHYSICAL_DEVICE, query);
    }

    public ResourceDto getPhysicalDevice(String id) {
        return getById(PHYSICAL_DEVICE, id);
    }

    public ResourceDto patchPhysicalDevice(String id, Map<String, Object> patch) {
        return patch(PHYSICAL_DEVICE, id, patch);
    }

    // ------------------------------------------------------------------
    // Equipment
    // ------------------------------------------------------------------

    public ResourceSearchResult searchEquipment(ResourceSearchQuery query) {
        return search(EQUIPMENT, query);
    }

    public ResourceDto getEquipment(String id) {
        return getById(EQUIPMENT, id);
    }

    public ResourceDto patchEquipment(String id, Map<String, Object> patch) {
        return patch(EQUIPMENT, id, patch);
    }

    // ------------------------------------------------------------------
    // Logical devices
    // ------------------------------------------------------------------

    public ResourceSearchResult searchLogicalDevices(ResourceSearchQuery query) {
        return search(LOGICAL_DEVICE, query);
    }

    public ResourceDto getLogicalDevice(String id) {
        return getById(LOGICAL_DEVICE, id);
    }

    public ResourceDto patchLogicalDevice(String id, Map<String, Object> patch) {
        return patch(LOGICAL_DEVICE, id, patch);
    }

    // ------------------------------------------------------------------
    // Generic resource
    // ------------------------------------------------------------------

    public ResourceSearchResult searchResources(ResourceSearchQuery query) {
        return search(RESOURCE, query);
    }

    /** {@code GET /resource/installed} — in-service devices at a customer premise. */
    public ResourceSearchResult searchInstalled(ResourceSearchQuery query) {
        return search(RESOURCE + "/installed", query);
    }

    /** {@code POST /resource/{id}/reportFault}. */
    public ResourceDto reportFault(String id, Map<String, Object> body) {
        return postResource(RESOURCE + "/" + id + "/reportFault", body, ResourceDto.class);
    }

    /** {@code POST /resource/{id}/clearFault} — restores the lifecycle state from before the fault. */
    public ResourceDto clearFault(String id, Map<String, Object> body) {
        return postResource(RESOURCE + "/" + id + "/clearFault", body, ResourceDto.class);
    }

    /** {@code POST /resource/{id}/replace}. */
    public ReplacementResultDto replaceResource(String id, Map<String, Object> body) {
        return postResource(RESOURCE + "/" + id + "/replace", body, ReplacementResultDto.class);
    }

    /** {@code POST /resource/{id}/disposition}. */
    public ResourceDto recordDisposition(String id, Map<String, Object> body) {
        return postResource(RESOURCE + "/" + id + "/disposition", body, ResourceDto.class);
    }

    public ResourceDto getResource(String id) {
        return getResource(id, null, null);
    }

    /**
     * {@code GET /resource/{id}}. {@code expand}/{@code depth} are accepted for UIM API
     * compatibility but currently ignored by the stub.
     */
    public ResourceDto getResource(String id, String expand, Integer depth) {
        try {
            return restClient
                    .get()
                    .uri(
                            uri -> {
                                UriBuilder b = uri.path(RESOURCE + "/{id}");
                                if (expand != null) {
                                    b.queryParam("expand", expand);
                                }
                                if (depth != null) {
                                    b.queryParam("depth", depth);
                                }
                                return b.build(id);
                            })
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ResourceDto.class);
        } catch (RestClientException ex) {
            throw transport("GET " + RESOURCE + "/" + id, ex);
        }
    }

    public ResourceDto patchResource(String id, Map<String, Object> patch) {
        return patch(RESOURCE, id, patch);
    }

    /**
     * {@code GET /resource/nearby} — devices whose assigned place is within {@code radiusKm} of the
     * given origin, ordered by ascending distance. {@code type}, {@code resourceStatus} and
     * {@code countryCode} are optional filters.
     */
    public List<NearbyResourceDto> searchNearby(
            double lat,
            double lng,
            double radiusKm,
            String type,
            String resourceStatus,
            String countryCode,
            Integer limit) {
        try {
            List<NearbyResourceDto> body =
                    restClient
                            .get()
                            .uri(
                                    uri -> {
                                        UriBuilder b = uri.path(RESOURCE + "/nearby")
                                                .queryParam("lat", lat)
                                                .queryParam("lng", lng)
                                                .queryParam("radiusKm", radiusKm);
                                        if (type != null && !type.isBlank()) {
                                            b.queryParam("@type", type);
                                        }
                                        if (resourceStatus != null && !resourceStatus.isBlank()) {
                                            b.queryParam("resourceStatus", resourceStatus);
                                        }
                                        if (countryCode != null && !countryCode.isBlank()) {
                                            b.queryParam("countryCode", countryCode);
                                        }
                                        if (limit != null) {
                                            b.queryParam("limit", limit);
                                        }
                                        return b.build();
                                    })
                            .retrieve()
                            .onStatus(HttpStatusCode::isError, this::raise)
                            .body(NEARBY_LIST);
            return body != null ? body : List.of();
        } catch (RestClientException ex) {
            throw transport("GET " + RESOURCE + "/nearby", ex);
        }
    }

    // ------------------------------------------------------------------
    // Places (GeographicSite)
    // ------------------------------------------------------------------

    /**
     * {@code GET /place/{id}} — the UIM place (GeographicSite) a device is assigned to, carrying the
     * coordinates, postal code and country code the device inherits from its location.
     */
    public PlaceDto getPlace(String id) {
        try {
            return restClient
                    .get()
                    .uri(PLACE + "/{id}", id)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(PlaceDto.class);
        } catch (RestClientException ex) {
            throw transport("GET " + PLACE + "/" + id, ex);
        }
    }

    // ------------------------------------------------------------------
    // Reservations
    // ------------------------------------------------------------------

    /** {@code POST /resourceReservation} — bulk reserve. Returns the created reservation. */
    public ReservationDto reserveBulk(BulkReservationRequest request) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATION)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATION, ex);
        }
    }

    /**
     * {@code POST /resourceReservation/{reservationNumber}/reserveResource} — reserve a single
     * resource, creating the reservation if it does not yet exist.
     */
    public ReservationDto reserveResource(
            String reservationNumber, ReserveResourceRequest request) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATION + "/{reservationNumber}/reserveResource", reservationNumber)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATION + "/" + reservationNumber + "/reserveResource", ex);
        }
    }

    /**
     * {@code POST /resourceReservation/{reservationNumber}/installResource} — Reserved → Installed.
     */
    public ResourceDto installResource(String reservationNumber, ReservationDeviceRequest request) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATION + "/{reservationNumber}/installResource", reservationNumber)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ResourceDto.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATION + "/" + reservationNumber + "/installResource", ex);
        }
    }

    /**
     * {@code POST /resourceReservation/{reservationNumber}/uninstallResource} — Installed → Reserved.
     */
    public ResourceDto uninstallResource(String reservationNumber, ReservationDeviceRequest request) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATION + "/{reservationNumber}/uninstallResource", reservationNumber)
                    .body(request)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ResourceDto.class);
        } catch (RestClientException ex) {
            throw transport(
                    "POST " + RESERVATION + "/" + reservationNumber + "/uninstallResource", ex);
        }
    }

    /**
     * {@code POST /resourceReservation/unreserveResources} — release the given resources. Unknown
     * ids are silently skipped by the stub.
     */
    public UnreserveResponse unreserveResources(List<ResourceRef> resources) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATION + "/unreserveResources")
                    .body(resources)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(UnreserveResponse.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATION + "/unreserveResources", ex);
        }
    }

    /** {@code GET /resourceReservation/{reservationNumber}}. */
    public ReservationDto getReservation(String reservationNumber) {
        try {
            return restClient
                    .get()
                    .uri(RESERVATION + "/{reservationNumber}", reservationNumber)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("GET " + RESERVATION + "/" + reservationNumber, ex);
        }
    }

    /** {@code GET /resourceReservation/resource/id/{resourceId}} — reservation holding a resource. */
    public ReservationDto getReservationByResource(String resourceId) {
        try {
            return restClient
                    .get()
                    .uri(RESERVATION + "/resource/id/{resourceId}", resourceId)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("GET " + RESERVATION + "/resource/id/" + resourceId, ex);
        }
    }

    /** {@code DELETE /resourceReservation/{reservationNumber}}. */
    public void deleteReservation(String reservationNumber) {
        try {
            restClient
                    .delete()
                    .uri(RESERVATION + "/{reservationNumber}", reservationNumber)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw transport("DELETE " + RESERVATION + "/" + reservationNumber, ex);
        }
    }

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    private ResourceSearchResult search(String path, ResourceSearchQuery query) {
        try {
            ResponseEntity<List<ResourceDto>> response =
                    restClient
                            .get()
                            .uri(uri -> uri.path(path).queryParams(toParams(query)).build())
                            .retrieve()
                            .onStatus(HttpStatusCode::isError, this::raise)
                            .toEntity(RESOURCE_LIST);
            List<ResourceDto> body =
                    response.getBody() != null ? response.getBody() : List.of();
            long total = totalCount(response, body.size());
            return new ResourceSearchResult(body, total);
        } catch (RestClientException ex) {
            throw transport("GET " + path, ex);
        }
    }

    private ResourceDto getById(String path, String id) {
        try {
            return restClient
                    .get()
                    .uri(path + "/{id}", id)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ResourceDto.class);
        } catch (RestClientException ex) {
            throw transport("GET " + path + "/" + id, ex);
        }
    }

    private <T> T postResource(String path, Map<String, Object> body, Class<T> type) {
        try {
            return restClient
                    .post()
                    .uri(path)
                    .body(body != null ? body : Map.of())
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(type);
        } catch (RestClientException ex) {
            throw transport("POST " + path, ex);
        }
    }

    private ResourceDto patch(String path, String id, Map<String, Object> patch) {
        try {
            return restClient
                    .patch()
                    .uri(path + "/{id}", id)
                    .body(patch)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(ResourceDto.class);
        } catch (RestClientException ex) {
            throw transport("PATCH " + path + "/" + id, ex);
        }
    }

    private static MultiValueMap<String, String> toParams(ResourceSearchQuery q) {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        if (q == null) {
            return params;
        }
        addParam(params, "@type", q.type());
        addParam(params, "partNumber", q.partNumber());
        addParam(params, "serialNumber", q.serialNumber());
        addParam(params, "resourceStatus", q.resourceStatus());
        addParam(params, "lifecycleState", q.lifecycleState());
        addParam(params, "lifecycleSubState", q.lifecycleSubState());
        addParam(params, "networkLocation", q.networkLocation());
        addParam(params, "resourceCharacteristic.stockLocation", q.stockLocation());
        addParam(params, "resourceCharacteristic.partNumber", q.charPartNumber());
        addParam(params, "name", q.name());
        addParam(params, "q", q.q());
        addParam(params, "city", q.city());
        addParam(params, "faultStatus", q.faultStatus());
        addParam(params, "macId", q.macId());
        addParam(params, "assetTag", q.assetTag());
        addParam(params, "modelNumber", q.modelNumber());
        if (q.limit() != null) {
            params.add("limit", String.valueOf(q.limit()));
        }
        if (q.offset() != null) {
            params.add("offset", String.valueOf(q.offset()));
        }
        return params;
    }

    private static void addParam(MultiValueMap<String, String> params, String name, String value) {
        if (value != null && !value.isBlank()) {
            params.add(name, value);
        }
    }

    private static long totalCount(ResponseEntity<?> response, int fallback) {
        String header = response.getHeaders().getFirst("X-TOTAL-COUNT");
        if (header != null && !header.isBlank()) {
            try {
                return Long.parseLong(header.trim());
            } catch (NumberFormatException ignored) {
                // fall through to page size
            }
        }
        return fallback;
    }

    /** Turns a downstream 4xx/5xx into a {@link DownstreamServiceException} preserving the status. */
    private void raise(HttpRequest request, ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        String bodyText = new String(response.getBody().readAllBytes());
        log.warn("Inventory stub responded {} for {} - {}", status, request.getURI(), bodyText);
        throw new DownstreamServiceException(
                "Inventory stub request failed (" + status + "): " + bodyText, status);
    }

    private DownstreamServiceException transport(String call, RestClientException ex) {
        log.warn("Inventory stub call {} failed: {}", call, ex.getMessage());
        return new DownstreamServiceException(
                "Inventory stub unavailable for " + call + ": " + ex.getMessage(), 502);
    }
}
