package com.wfm.integrated.inventory;

import com.wfm.integrated.config.InventoryIntegrationProperties;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/** Oracle UIM HTTP adapter (resource inventory v4). */
public final class UimInventoryClient implements InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(UimInventoryClient.class);

    private final InventoryIntegrationProperties.Uim uim;
    private final RestClient restClient;

    public UimInventoryClient(InventoryIntegrationProperties.Uim uim, RestClient.Builder builder) {
        this.uim =
                uim != null
                        ? uim
                        : new InventoryIntegrationProperties.Uim(
                                null, null, null, "/Inventory/RSOpenAPI/resourceInventoryManagement/v4");
        this.restClient = builder.build();
    }

    @Override
    public List<InventoryResource> search(InventorySearchQuery query) {
        String base = apiBase();
        if (base == null) {
            log.warn("UIM base-url not configured; search returns empty");
            return List.of();
        }
        if (query.resourceId() != null && !query.resourceId().isBlank()) {
            return List.of(fetchById(base, query.resourceId()));
        }
        UriComponentsBuilder uri =
                UriComponentsBuilder.fromUriString(base + "/physicalDevice")
                        .queryParam("limit", query.limit() > 0 ? query.limit() : 20)
                        .queryParam("offset", Math.max(query.offset(), 0));
        if (query.partNumber() != null && !query.partNumber().isBlank()) {
            uri.queryParam("partNumber", query.partNumber());
        }
        if (query.serialNumber() != null && !query.serialNumber().isBlank()) {
            uri.queryParam("serialNumber", query.serialNumber());
        }
        if (query.availableOnly()) {
            uri.queryParam("resourceStatus", "Available");
        }
        if (query.location() != null && !query.location().isBlank()) {
            uri.queryParam("resourceCharacteristic.stockLocation", query.location());
        }
        if (query.q() != null && !query.q().isBlank() && (query.partNumber() == null || query.partNumber().isBlank())) {
            uri.queryParam("partNumber", query.q());
        }
        try {
            List<Map<String, Object>> body =
                    restClient
                            .get()
                            .uri(uri.toUriString())
                            .headers(this::auth)
                            .retrieve()
                            .body(new ParameterizedTypeReference<>() {});
            if (body == null) {
                return List.of();
            }
            List<InventoryResource> out = new ArrayList<>();
            for (Map<String, Object> item : body) {
                out.add(mapResource(item));
            }
            return out;
        } catch (RestClientException ex) {
            log.error("UIM search failed: {}", ex.getMessage());
            throw ex;
        }
    }

    @Override
    public InventoryReservationResult reserve(InventoryReserveRequest request) {
        String base = apiBase();
        String reservationNumber =
                "WFM-"
                        + (request.tenantId() != null ? request.tenantId() : "default")
                        + "-"
                        + (request.workOrderId() != null ? request.workOrderId() : "wo")
                        + "-"
                        + (request.taskId() != null ? request.taskId() : UUID.randomUUID().toString().substring(0, 8));
        if (base == null) {
            log.warn("UIM base-url not configured; returning synthetic reservation {}", reservationNumber);
            return new InventoryReservationResult(
                    reservationNumber,
                    request.externalResourceId(),
                    "reserved",
                    request.collectionLocation());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resourceId", request.externalResourceId());
        body.put("reservedForType", "Order");
        body.put("reservedFor", request.workOrderId());
        body.put("reason", "WFM task " + request.taskId());
        if (request.collectionLocation() != null) {
            body.put("stockLocation", request.collectionLocation());
        }
        try {
            restClient
                    .post()
                    .uri(base + "/resourceReservation/" + reservationNumber + "/reserveResource")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(this::auth)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return new InventoryReservationResult(
                    reservationNumber,
                    request.externalResourceId(),
                    "reserved",
                    request.collectionLocation());
        } catch (RestClientException ex) {
            log.error("UIM reserve failed: {}", ex.getMessage());
            throw ex;
        }
    }

    @Override
    public void unreserve(String reservationNumber, String externalResourceId) {
        String base = apiBase();
        if (base == null || reservationNumber == null || reservationNumber.isBlank()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("resourceId", externalResourceId);
        try {
            restClient
                    .post()
                    .uri(base + "/resourceReservation/" + reservationNumber + "/unreserveResources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(this::auth)
                    .body(List.of(body))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.error("UIM unreserve failed: {}", ex.getMessage());
            throw ex;
        }
    }

    @Override
    public void consumeInstall(InventoryConsumeRequest request) {
        String base = apiBase();
        String resourceId = request.externalResourceId();
        if (base == null || resourceId == null || resourceId.isBlank()) {
            log.warn("UIM consume skipped (missing base-url or resourceId)");
            return;
        }
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put("lifecycleState", "INSTALLED");
        patch.put("lifecycleSubState", "ASSIGNED");
        if (request.serialNumber() != null && !request.serialNumber().isBlank()) {
            patch.put("serialNumber", request.serialNumber());
        }
        if (request.workOrderId() != null) {
            patch.put("relatedOrderId", request.workOrderId());
        }
        try {
            restClient
                    .patch()
                    .uri(base + "/physicalDevice/" + resourceId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(this::auth)
                    .body(patch)
                    .retrieve()
                    .toBodilessEntity();
            // Clear short-term reservation after install (tenant default)
            if (request.reservationNumber() != null && !request.reservationNumber().isBlank()) {
                try {
                    unreserve(request.reservationNumber(), resourceId);
                } catch (RuntimeException ex) {
                    log.warn(
                            "UIM post-install unreserve failed for {}: {}",
                            resourceId,
                            ex.getMessage());
                }
            }
        } catch (RestClientException ex) {
            log.error("UIM consume/install failed: {}", ex.getMessage());
            throw ex;
        }
    }

    @Override
    public void returnUnused(String reservationNumber, String externalResourceId) {
        unreserve(reservationNumber, externalResourceId);
    }

    @Override
    public void returnFaulty(InventoryFaultyReturnRequest request) {
        if (request == null) {
            return;
        }
        log.info(
                "UIM returnFaulty (POC no-op) task={} serial={} resourceId={}",
                request.taskId(),
                request.serialNumber(),
                request.externalResourceId());
    }

    private InventoryResource fetchById(String base, String id) {
        @SuppressWarnings("unchecked")
        Map<String, Object> item =
                restClient
                        .get()
                        .uri(base + "/physicalDevice/" + id)
                        .headers(this::auth)
                        .retrieve()
                        .body(Map.class);
        return mapResource(item != null ? item : Map.of("id", id));
    }

    private void auth(HttpHeaders headers) {
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        if (uim.username() != null && !uim.username().isBlank()) {
            String token =
                    Base64.getEncoder()
                            .encodeToString(
                                    (uim.username() + ":" + (uim.password() != null ? uim.password() : ""))
                                            .getBytes(StandardCharsets.UTF_8));
            headers.set(HttpHeaders.AUTHORIZATION, "Basic " + token);
        }
    }

    private String apiBase() {
        if (uim.baseUrl() == null || uim.baseUrl().isBlank()) {
            return null;
        }
        String root = uim.baseUrl().replaceAll("/$", "");
        String path =
                uim.apiPath() != null && !uim.apiPath().isBlank()
                        ? uim.apiPath()
                        : "/Inventory/RSOpenAPI/resourceInventoryManagement/v4";
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        return root + path.replaceAll("/$", "");
    }

    @SuppressWarnings("unchecked")
    private static InventoryResource mapResource(Map<String, Object> item) {
        String stockLocation = null;
        Object chars = item.get("resourceCharacteristic");
        if (chars instanceof List<?> list) {
            for (Object c : list) {
                if (c instanceof Map<?, ?> m
                        && "stockLocation".equals(String.valueOf(m.get("name")))) {
                    stockLocation = String.valueOf(m.get("value"));
                }
            }
        }
        if (stockLocation == null && item.get("stockLocation") != null) {
            stockLocation = String.valueOf(item.get("stockLocation"));
        }
        return new InventoryResource(
                String.valueOf(item.getOrDefault("id", "")),
                String.valueOf(item.getOrDefault("@type", item.getOrDefault("type", "PhysicalDevice"))),
                item.get("name") != null ? String.valueOf(item.get("name")) : null,
                item.get("partNumber") != null ? String.valueOf(item.get("partNumber")) : null,
                item.get("serialNumber") != null ? String.valueOf(item.get("serialNumber")) : null,
                stockLocation,
                item.get("resourceStatus") != null
                        ? String.valueOf(item.get("resourceStatus"))
                        : "Available",
                new LinkedHashMap<>(item));
    }
}
