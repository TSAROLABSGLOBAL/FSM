package com.wfm.integrated.order.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record ProcessRoutingRuleRequest(
        @NotBlank @JsonProperty("order_type") String orderType,
        @JsonProperty("process_key") String processKey,
        @NotEmpty List<String> categories,
        @NotEmpty @JsonProperty("service_types") List<String> serviceTypes,
        @NotEmpty List<String> subtypes,
        Boolean enabled) {}
