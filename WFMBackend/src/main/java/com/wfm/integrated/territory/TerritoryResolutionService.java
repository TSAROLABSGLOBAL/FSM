package com.wfm.integrated.territory;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Resolves WFM territory hierarchy from lat/lng using PostGIS boundaries. */
@Service
public class TerritoryResolutionService {

    private static final Logger log = LoggerFactory.getLogger(TerritoryResolutionService.class);

    private final JdbcTemplate jdbcTemplate;

    public TerritoryResolutionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ResolvedTerritory> resolve(String tenantId, double lat, double lng) {
        String tenant = tenantId == null || tenantId.isBlank() ? "default" : tenantId.trim();
        try {
            Builder builder = new Builder();
            queryCountry(tenant, lng, lat).ifPresent(builder::countryCode);
            queryState(tenant, lng, lat).ifPresent(builder::stateCode);
            queryCity(tenant, lng, lat).ifPresent(builder::cityName);
            queryBranch(tenant, lng, lat).ifPresent(builder::branchCode);
            queryArea(tenant, lng, lat).ifPresent(builder::areaCode);
            ResolvedTerritory resolved = builder.build();
            return resolved.isEmpty() ? Optional.empty() : Optional.of(resolved);
        } catch (DataAccessException ex) {
            log.warn("Territory resolution failed for tenant {} at {},{}: {}", tenant, lat, lng, ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<String> queryCountry(String tenantId, double lng, double lat) {
        List<String> rows =
                jdbcTemplate.query(
                        """
                        SELECT country_code
                        FROM territory_countries
                        WHERE tenant_id = ?
                          AND boundary IS NOT NULL
                          AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                        ORDER BY ST_Area(boundary) ASC
                        LIMIT 1
                        """,
                        (rs, rowNum) -> rs.getString("country_code"),
                        tenantId,
                        lng,
                        lat);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private Optional<String> queryState(String tenantId, double lng, double lat) {
        List<String> rows =
                jdbcTemplate.query(
                        """
                        SELECT state_code
                        FROM territory_states
                        WHERE tenant_id = ?
                          AND boundary IS NOT NULL
                          AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                        ORDER BY ST_Area(boundary) ASC
                        LIMIT 1
                        """,
                        (rs, rowNum) -> rs.getString("state_code"),
                        tenantId,
                        lng,
                        lat);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private Optional<String> queryCity(String tenantId, double lng, double lat) {
        List<String> rows =
                jdbcTemplate.query(
                        """
                        SELECT name
                        FROM territory_cities
                        WHERE tenant_id = ?
                          AND boundary IS NOT NULL
                          AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                        ORDER BY ST_Area(boundary) ASC
                        LIMIT 1
                        """,
                        (rs, rowNum) -> rs.getString("name"),
                        tenantId,
                        lng,
                        lat);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private Optional<String> queryBranch(String tenantId, double lng, double lat) {
        List<String> rows =
                jdbcTemplate.query(
                        """
                        SELECT branch_code
                        FROM territory_branches
                        WHERE tenant_id = ?
                          AND boundary IS NOT NULL
                          AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                        ORDER BY ST_Area(boundary) ASC
                        LIMIT 1
                        """,
                        (rs, rowNum) -> rs.getString("branch_code"),
                        tenantId,
                        lng,
                        lat);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private Optional<String> queryArea(String tenantId, double lng, double lat) {
        List<String> rows =
                jdbcTemplate.query(
                        """
                        SELECT area_code
                        FROM territory_areas
                        WHERE tenant_id = ?
                          AND boundary IS NOT NULL
                          AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(?, ?), 4326))
                        ORDER BY ST_Area(boundary) ASC
                        LIMIT 1
                        """,
                        (rs, rowNum) -> rs.getString("area_code"),
                        tenantId,
                        lng,
                        lat);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    static final class Builder {
        private String countryCode;
        private String stateCode;
        private String cityName;
        private String branchCode;
        private String areaCode;

        void countryCode(String value) {
            this.countryCode = value;
        }

        void stateCode(String value) {
            this.stateCode = value;
        }

        void cityName(String value) {
            this.cityName = value;
        }

        void branchCode(String value) {
            this.branchCode = value;
        }

        void areaCode(String value) {
            this.areaCode = value;
        }

        ResolvedTerritory build() {
            return new ResolvedTerritory(countryCode, stateCode, cityName, branchCode, areaCode);
        }
    }
}
