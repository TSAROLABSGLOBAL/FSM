package com.wfm.integrated.integration.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wfm.integrated.common.exception.DownstreamServiceException;
import com.wfm.integrated.integration.inventory.config.InventoryProperties;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialDto;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialLinesRequest;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialQuantity;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.MaterialReservationDto;
import com.wfm.integrated.integration.inventory.dto.MaterialDtos.ReserveMaterialsRequest;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriBuilder;

/**
 * Client for the inventory stub Material Inventory API at {@code {inventory base-url}/material-stock}.
 * Material quantities are owned by the stub; a 4xx carries the stub's {@code message}, which is
 * surfaced to the caller as a {@link DownstreamServiceException} with the same status.
 */
@Component
public class MaterialInventoryClient {

    private static final Logger log = LoggerFactory.getLogger(MaterialInventoryClient.class);

    private static final String MATERIALS = "/materials";
    private static final String RESERVATIONS = "/reservations";

    private static final ParameterizedTypeReference<List<MaterialDto>> MATERIAL_LIST =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public MaterialInventoryClient(
            InventoryProperties properties, RestClient.Builder builder, ObjectMapper objectMapper) {
        String base = properties.baseUrl() != null ? properties.baseUrl().replaceAll("/$", "") : "";
        this.restClient = builder.baseUrl(base + "/material-stock").build();
        this.objectMapper = objectMapper;
    }

    /**
     * {@code GET /materials} — available materials matching id, name and/or the city of their stock
     * location (all partial, case-insensitive).
     */
    public List<MaterialDto> searchMaterials(String materialId, String materialName, String city) {
        try {
            List<MaterialDto> body = restClient
                    .get()
                    .uri(uri -> {
                        UriBuilder b = uri.path(MATERIALS);
                        if (materialId != null && !materialId.isBlank()) {
                            b.queryParam("materialId", materialId.trim());
                        }
                        if (materialName != null && !materialName.isBlank()) {
                            b.queryParam("materialName", materialName.trim());
                        }
                        if (city != null && !city.isBlank()) {
                            b.queryParam("city", city.trim());
                        }
                        return b.build();
                    })
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(MATERIAL_LIST);
            return body != null ? body : List.of();
        } catch (RestClientException ex) {
            throw transport("GET " + MATERIALS, ex);
        }
    }

    /** {@code GET /reservations/{id}}; empty when the stub has no such reservation. */
    public Optional<MaterialReservationDto> getReservation(String reservationId) {
        try {
            return Optional.ofNullable(restClient
                    .get()
                    .uri(RESERVATIONS + "/{id}", reservationId)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(MaterialReservationDto.class));
        } catch (DownstreamServiceException ex) {
            if (ex.getStatusCode() == 404) {
                return Optional.empty();
            }
            throw ex;
        } catch (RestClientException ex) {
            throw transport("GET " + RESERVATIONS + "/" + reservationId, ex);
        }
    }

    /** {@code POST /reservations} — creates the reservation with the given id. */
    public MaterialReservationDto reserve(String reservationId, List<MaterialQuantity> materials) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATIONS)
                    .body(new ReserveMaterialsRequest(reservationId, materials))
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(MaterialReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATIONS, ex);
        }
    }

    /**
     * {@code PATCH /reservations/{id}} (updateReservation) — sets each material's reserved quantity
     * to the given target; a lower target unreserves the difference, zero unreserves the line.
     */
    public MaterialReservationDto updateReservation(String reservationId, List<MaterialQuantity> targets) {
        try {
            return restClient
                    .patch()
                    .uri(RESERVATIONS + "/{id}", reservationId)
                    .body(new MaterialLinesRequest(targets))
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(MaterialReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("PATCH " + RESERVATIONS + "/" + reservationId, ex);
        }
    }

    /** {@code POST /reservations/{id}/confirm} — reserved → consumed. */
    public MaterialReservationDto confirm(String reservationId, List<MaterialQuantity> materials) {
        return change(reservationId, "confirm", materials);
    }

    /** {@code POST /reservations/{id}/release} — consumed → reserved. */
    public MaterialReservationDto release(String reservationId, List<MaterialQuantity> materials) {
        return change(reservationId, "release", materials);
    }

    private MaterialReservationDto change(String reservationId, String action, List<MaterialQuantity> materials) {
        try {
            return restClient
                    .post()
                    .uri(RESERVATIONS + "/{id}/" + action, reservationId)
                    .body(new MaterialLinesRequest(materials))
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::raise)
                    .body(MaterialReservationDto.class);
        } catch (RestClientException ex) {
            throw transport("POST " + RESERVATIONS + "/" + reservationId + "/" + action, ex);
        }
    }

    private void raise(HttpRequest request, ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        String bodyText = new String(response.getBody().readAllBytes());
        log.warn("Material inventory responded {} for {} - {}", status, request.getURI(), bodyText);
        throw new DownstreamServiceException("Material inventory: " + stubMessage(bodyText, status), status);
    }

    private String stubMessage(String bodyText, int status) {
        try {
            JsonNode node = objectMapper.readTree(bodyText);
            JsonNode message = node != null ? node.get("message") : null;
            if (message != null && message.isTextual() && !message.asText().isBlank()) {
                return message.asText();
            }
        } catch (IOException ignored) {
            // not JSON; fall through
        }
        return bodyText != null && !bodyText.isBlank() ? bodyText : "request failed (" + status + ")";
    }

    private DownstreamServiceException transport(String call, RestClientException ex) {
        log.warn("Material inventory call {} failed: {}", call, ex.getMessage());
        return new DownstreamServiceException(
                "Material inventory unavailable for " + call + ": " + ex.getMessage(), 502);
    }
}
