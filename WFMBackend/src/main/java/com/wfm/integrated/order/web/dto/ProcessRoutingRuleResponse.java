package com.wfm.integrated.order.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;

public record ProcessRoutingRuleResponse(
        String id,
        @JsonProperty("order_type") String orderType,
        @JsonProperty("process_key") String processKey,
        List<String> categories,
        @JsonProperty("service_types") List<String> serviceTypes,
        List<String> subtypes,
        boolean enabled,
        @JsonProperty("created_at") Instant createdAt,
        @JsonProperty("updated_at") Instant updatedAt) {}
