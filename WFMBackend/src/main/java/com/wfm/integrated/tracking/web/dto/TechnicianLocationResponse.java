package com.wfm.integrated.tracking.web.dto;

import java.time.Instant;

public record TechnicianLocationResponse(
        String id,
        String technicianId,
        String tenantId,
        double latitude,
        double longitude,
        Instant timestamp,
        String status) {}
