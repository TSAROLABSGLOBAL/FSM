package com.wfm.integrated.scheduling.service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Input context for ConstraintBasedDispatcher.rankCandidates().
 * inMemoryBookings is non-null only in batch mode and carries synthetic calendar blocks
 * added within the current batch run to prevent double-booking before DB writes.
 */
public record DispatchRequest(
        List<String> requiredSkills,
        Map<String, Object> serviceLocation,
        Instant windowStart,
        Instant windowEnd,
        int durationMinutes,
        String priority,
        String tenantId,
        double radiusKm,
        Map<String, List<Map<String, Object>>> inMemoryBookings) {}
