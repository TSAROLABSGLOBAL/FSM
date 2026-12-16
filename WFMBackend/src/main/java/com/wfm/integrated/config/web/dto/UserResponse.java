package com.wfm.integrated.config.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record UserResponse(
        String id,
        String username,
        String email,
        @JsonProperty("first_name") String firstName,
        @JsonProperty("last_name") String lastName,
        List<String> roles) {}
