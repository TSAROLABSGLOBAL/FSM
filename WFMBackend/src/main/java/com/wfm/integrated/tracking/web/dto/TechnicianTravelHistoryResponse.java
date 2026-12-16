package com.wfm.integrated.tracking.web.dto;

import java.time.Instant;

public record TechnicianTravelHistoryResponse(
        double latitude,
        double longitude,
        Instant timestamp) {}
