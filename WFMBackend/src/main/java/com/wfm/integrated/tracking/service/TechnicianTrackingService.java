package com.wfm.integrated.tracking.service;

import com.wfm.integrated.tracking.web.dto.TechnicianLocationRequest;
import com.wfm.integrated.tracking.web.dto.TechnicianLocationResponse;
import com.wfm.integrated.tracking.web.dto.TechnicianTravelHistoryResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TechnicianTrackingService {

    private static final long TRAVEL_HISTORY_MIN_INTERVAL_SECONDS = 10;
    private static final double TRAVEL_HISTORY_MIN_DISTANCE_METERS = 10.0;
    private static final int TRAVEL_HISTORY_MAX_LIMIT = 5000;

    private final JdbcTemplate jdbcTemplate;
    private final SimpMessagingTemplate messagingTemplate;

    public TechnicianTrackingService(JdbcTemplate jdbcTemplate, SimpMessagingTemplate messagingTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.messagingTemplate = messagingTemplate;
    }

    @Transactional
    public TechnicianLocationResponse captureLocation(String technicianId, TechnicianLocationRequest request) {
        String tenantId = findTenantId(technicianId);
        Instant recordedAt = request.timestamp() != null ? request.timestamp() : Instant.now();
        String status = normalizeStatus(request.status());
        String source = normalizeSource(request.source());
        String id = UUID.randomUUID().toString();

        jdbcTemplate.update(
                """
                INSERT INTO technician_location_updates
                    (id, tenant_id, technician_id, latitude, longitude, recorded_at, status, location)
                VALUES (?, ?, ?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)
                """,
                id,
                tenantId,
                technicianId,
                request.latitude(),
                request.longitude(),
                Timestamp.from(recordedAt),
                status,
                request.longitude(),
                request.latitude());

        storeTravelHistorySample(
                technicianId,
                request.latitude(),
                request.longitude(),
                recordedAt,
                source);

        jdbcTemplate.update(
                """
                INSERT INTO technician_live_locations
                    (technician_id, tenant_id, latitude, longitude, recorded_at, status, location, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, NOW())
                ON CONFLICT (technician_id) DO UPDATE SET
                    tenant_id = EXCLUDED.tenant_id,
                    latitude = EXCLUDED.latitude,
                    longitude = EXCLUDED.longitude,
                    recorded_at = EXCLUDED.recorded_at,
                    status = EXCLUDED.status,
                    location = EXCLUDED.location,
                    updated_at = NOW()
                """,
                technicianId,
                tenantId,
                request.latitude(),
                request.longitude(),
                Timestamp.from(recordedAt),
                status,
                request.longitude(),
                request.latitude());

        jdbcTemplate.update(
                """
                UPDATE technicians
                SET updated_at = NOW(),
                    location = jsonb_build_object(
                        'lat', ?,
                        'lng', ?,
                        'latitude', ?,
                        'longitude', ?,
                        'timestamp', ?,
                        'status', ?
                    )
                WHERE id = ?
                """,
                request.latitude(),
                request.longitude(),
                request.latitude(),
                request.longitude(),
                recordedAt.toString(),
                status,
                technicianId);

        TechnicianLocationResponse response = new TechnicianLocationResponse(
                id,
                technicianId,
                tenantId,
                request.latitude(),
                request.longitude(),
                recordedAt,
                status);
        messagingTemplate.convertAndSend("/topic/technicians/" + technicianId + "/location", response);
        messagingTemplate.convertAndSend("/topic/technicians/locations", response);
        return response;
    }

    public TechnicianLocationResponse getLatestLocation(String technicianId) {
        return jdbcTemplate.query(
                        """
                        SELECT technician_id, tenant_id, latitude, longitude, recorded_at, status
                        FROM technician_live_locations
                        WHERE technician_id = ?
                        """,
                        (rs, rowNum) -> new TechnicianLocationResponse(
                                null,
                                rs.getString("technician_id"),
                                rs.getString("tenant_id"),
                                rs.getDouble("latitude"),
                                rs.getDouble("longitude"),
                                rs.getTimestamp("recorded_at").toInstant(),
                                rs.getString("status")),
                        technicianId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No location found for technician " + technicianId));
    }

    public List<TechnicianLocationResponse> listLocationHistory(String technicianId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 500));
        return jdbcTemplate.query(
                """
                SELECT id, technician_id, tenant_id, latitude, longitude, recorded_at, status
                FROM technician_location_updates
                WHERE technician_id = ?
                ORDER BY recorded_at DESC
                LIMIT ?
                """,
                (rs, rowNum) -> new TechnicianLocationResponse(
                        rs.getString("id"),
                        rs.getString("technician_id"),
                        rs.getString("tenant_id"),
                        rs.getDouble("latitude"),
                        rs.getDouble("longitude"),
                        rs.getTimestamp("recorded_at").toInstant(),
                        rs.getString("status")),
                technicianId,
                safeLimit);
    }

    public List<TechnicianTravelHistoryResponse> getTravelHistory(
            String technicianId,
            Instant startTime,
            Instant endTime,
            int limit) {
        findTenantId(technicianId);
        int safeLimit = Math.max(1, Math.min(limit, TRAVEL_HISTORY_MAX_LIMIT));
        Instant safeStart = startTime != null ? startTime : Instant.EPOCH;
        Instant safeEnd = endTime != null ? endTime : Instant.now().plusSeconds(60);

        if (safeStart.isAfter(safeEnd)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "startTime must be before endTime");
        }

        try {
            return jdbcTemplate.query(
                    """
                    SELECT latitude, longitude, recorded_at
                    FROM technician_travel_history
                    WHERE technician_id = ?
                      AND recorded_at >= ?
                      AND recorded_at <= ?
                    ORDER BY recorded_at ASC
                    LIMIT ?
                    """,
                    (rs, rowNum) -> new TechnicianTravelHistoryResponse(
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            rs.getTimestamp("recorded_at").toInstant()),
                    technicianId,
                    Timestamp.from(safeStart),
                    Timestamp.from(safeEnd),
                    safeLimit);
        } catch (DataAccessException ex) {
            return List.of();
        }
    }

    private void storeTravelHistorySample(
            String technicianId,
            double latitude,
            double longitude,
            Instant recordedAt,
            String source) {
        if (!shouldStoreTravelHistorySample(technicianId, latitude, longitude, recordedAt)) {
            return;
        }

        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO technician_travel_history
                        (technician_id, latitude, longitude, recorded_at, source, location)
                    VALUES (?, ?, ?, ?, ?, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)
                    ON CONFLICT DO NOTHING
                    """,
                    technicianId,
                    latitude,
                    longitude,
                    Timestamp.from(recordedAt),
                    source,
                    longitude,
                    latitude);
        } catch (DataAccessException ignored) {
            // Travel history is optional; live tracking must continue even if the history table is not migrated yet.
        }
    }

    private boolean shouldStoreTravelHistorySample(
            String technicianId,
            double latitude,
            double longitude,
            Instant recordedAt) {
        List<LastTravelPoint> latestPoints;
        try {
            latestPoints = jdbcTemplate.query(
                    """
                    SELECT latitude,
                           longitude,
                           recorded_at,
                           ST_Distance(location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) AS distance_meters
                    FROM technician_travel_history
                    WHERE technician_id = ?
                    ORDER BY recorded_at DESC
                    LIMIT 1
                    """,
                    (rs, rowNum) -> new LastTravelPoint(
                            rs.getDouble("latitude"),
                            rs.getDouble("longitude"),
                            rs.getTimestamp("recorded_at").toInstant(),
                            rs.getDouble("distance_meters")),
                    longitude,
                    latitude,
                    technicianId);
        } catch (DataAccessException ex) {
            return false;
        }

        if (latestPoints.isEmpty()) {
            return true;
        }

        LastTravelPoint latest = latestPoints.get(0);
        long secondsSinceLast = Math.abs(recordedAt.getEpochSecond() - latest.recordedAt().getEpochSecond());
        return secondsSinceLast >= TRAVEL_HISTORY_MIN_INTERVAL_SECONDS
                && latest.distanceMeters() >= TRAVEL_HISTORY_MIN_DISTANCE_METERS;
    }

    private String findTenantId(String technicianId) {
        List<String> tenantIds = jdbcTemplate.query(
                "SELECT tenant_id FROM technicians WHERE id = ?",
                (rs, rowNum) -> rs.getString("tenant_id"),
                technicianId);
        if (tenantIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Technician not found: " + technicianId);
        }
        return tenantIds.get(0);
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return "available";
        }
        return status.trim().toLowerCase();
    }

    private static String normalizeSource(String source) {
        if (source == null || source.isBlank()) {
            return "GPS";
        }
        String normalized = source.trim();
        if ("manual".equalsIgnoreCase(normalized)) {
            return "manual";
        }
        if ("system".equalsIgnoreCase(normalized)) {
            return "system";
        }
        return "GPS";
    }

    private record LastTravelPoint(
            double latitude,
            double longitude,
            Instant recordedAt,
            double distanceMeters) {}

    public Map<String, String> websocketTopics(String technicianId) {
        return Map.of(
                "technicianTopic", "/topic/technicians/" + technicianId + "/location",
                "allTechniciansTopic", "/topic/technicians/locations",
                "endpoint", "/ws");
    }
}
