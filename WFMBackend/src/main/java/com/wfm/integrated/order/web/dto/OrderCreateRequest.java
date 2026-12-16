package com.wfm.integrated.order.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import java.util.HashMap;
import java.util.Map;

public record OrderCreateRequest(
        @NotBlank @JsonProperty("external_id") String externalId,
        @NotBlank String source,
        Map<String, Object> payload,
        @JsonProperty("raw_payload") String rawPayload,
        @JsonProperty("payload_type") String payloadType,
        String priority,
        String description,
        @JsonProperty("customer_id") String customerId,
        @JsonProperty("tenant_id") String tenantId,
        String status) {

    public OrderCreateRequest {
        if (payload == null) {
            payload = new HashMap<>();
        }
    }
}
