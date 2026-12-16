package com.wfm.integrated.territory.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TerritoryController {

    private static final Logger log = LoggerFactory.getLogger(TerritoryController.class);

    private final JdbcTemplate jdbcTemplate;

    public TerritoryController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping({"/territories/countries", "/countries"})
    public List<Map<String, Object>> countries(@RequestParam(defaultValue = "default") String tenantId) {
        return jdbcTemplate.queryForList(
                """
                SELECT
                    id,
                    country_code AS code,
                    name,
                    ST_XMin(boundary::box3d) AS min_lng,
                    ST_YMin(boundary::box3d) AS min_lat,
                    ST_XMax(boundary::box3d) AS max_lng,
                    ST_YMax(boundary::box3d) AS max_lat
                FROM territory_countries
                WHERE tenant_id = ?
                ORDER BY name
                """,
                tenantId);
    }

    @GetMapping({"/territories/states", "/states"})
    public List<Map<String, Object>> states(
            @RequestParam String countryId, @RequestParam(defaultValue = "default") String tenantId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT
                    id,
                    state_code AS code,
                    name,
                    country_id,
                    ST_XMin(boundary::box3d) AS min_lng,
                    ST_YMin(boundary::box3d) AS min_lat,
                    ST_XMax(boundary::box3d) AS max_lng,
                    ST_YMax(boundary::box3d) AS max_lat
                FROM territory_states
                WHERE tenant_id = ? AND country_id = ?
                ORDER BY name
                """,
                tenantId,
                countryId);
        log.info("Territory states lookup returned {} row(s) for countryId={} tenantId={}",
                rows.size(),
                countryId,
                tenantId);
        return rows;
    }

    @GetMapping({"/territories/cities", "/cities"})
    public List<Map<String, Object>> cities(
            @RequestParam String stateId, @RequestParam(defaultValue = "default") String tenantId) {
        return jdbcTemplate.queryForList(
                """
                SELECT
                    id,
                    name,
                    state_id,
                    ST_XMin(boundary::box3d) AS min_lng,
                    ST_YMin(boundary::box3d) AS min_lat,
                    ST_XMax(boundary::box3d) AS max_lng,
                    ST_YMax(boundary::box3d) AS max_lat
                FROM territory_cities
                WHERE tenant_id = ? AND state_id = ?
                ORDER BY name
                """,
                tenantId,
                stateId);
    }

    @GetMapping("/territories/branches")
    public List<Map<String, Object>> branches(
            @RequestParam String cityId, @RequestParam(defaultValue = "default") String tenantId) {
        return jdbcTemplate.queryForList(
                """
                SELECT
                    id,
                    branch_code AS code,
                    name,
                    city_id,
                    ST_XMin(boundary::box3d) AS min_lng,
                    ST_YMin(boundary::box3d) AS min_lat,
                    ST_XMax(boundary::box3d) AS max_lng,
                    ST_YMax(boundary::box3d) AS max_lat
                FROM territory_branches
                WHERE tenant_id = ? AND city_id = ?
                ORDER BY name
                """,
                tenantId,
                cityId);
    }

    @GetMapping({"/territories/areas", "/areas"})
    public List<Map<String, Object>> areas(
            @RequestParam(required = false) String branchId,
            @RequestParam(required = false) String cityId,
            @RequestParam(defaultValue = "default") String tenantId) {
        if (cityId != null && !cityId.isBlank()) {
            return jdbcTemplate.queryForList(
                    """
                    SELECT
                        a.id,
                        a.area_code AS code,
                        a.name,
                        a.branch_id,
                        b.city_id,
                        ST_XMin(a.boundary::box3d) AS min_lng,
                        ST_YMin(a.boundary::box3d) AS min_lat,
                        ST_XMax(a.boundary::box3d) AS max_lng,
                        ST_YMax(a.boundary::box3d) AS max_lat,
                        ST_AsGeoJSON(a.boundary) AS boundary_geojson
                    FROM territory_areas a
                    JOIN territory_branches b ON b.id = a.branch_id
                    WHERE a.tenant_id = ? AND b.city_id = ?
                    ORDER BY a.name
                    """,
                    tenantId,
                    cityId);
        }

        return jdbcTemplate.queryForList(
                """
                SELECT
                    id,
                    area_code AS code,
                    name,
                    branch_id,
                    ST_XMin(boundary::box3d) AS min_lng,
                    ST_YMin(boundary::box3d) AS min_lat,
                    ST_XMax(boundary::box3d) AS max_lng,
                    ST_YMax(boundary::box3d) AS max_lat,
                    ST_AsGeoJSON(boundary) AS boundary_geojson
                FROM territory_areas
                WHERE tenant_id = ? AND branch_id = ?
                ORDER BY name
                """,
                tenantId,
                branchId);
    }

    @GetMapping("/territories/selection")
    public Map<String, Object> getSelection(
            @RequestParam(defaultValue = "default") String tenantId,
            @RequestParam(defaultValue = "dispatch-map") String userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                """
                SELECT country_id, state_id, city_id, area_id
                FROM territory_selections
                WHERE tenant_id = ? AND user_id = ?
                LIMIT 1
                """,
                tenantId,
                userId);
        return rows.isEmpty() ? new HashMap<>() : rows.get(0);
    }

    @PutMapping("/territories/selection")
    public Map<String, Object> saveSelection(
            @RequestParam(defaultValue = "default") String tenantId,
            @RequestParam(defaultValue = "dispatch-map") String userId,
            @RequestBody Map<String, String> selection) {
        jdbcTemplate.update(
                """
                INSERT INTO territory_selections
                    (tenant_id, user_id, country_id, state_id, city_id, area_id, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id, user_id) DO UPDATE SET
                    country_id = EXCLUDED.country_id,
                    state_id = EXCLUDED.state_id,
                    city_id = EXCLUDED.city_id,
                    area_id = EXCLUDED.area_id,
                    updated_at = NOW()
                """,
                tenantId,
                userId,
                emptyToNull(selection.get("countryId")),
                emptyToNull(selection.get("stateId")),
                emptyToNull(selection.get("cityId")),
                emptyToNull(selection.get("areaId")));
        return getSelection(tenantId, userId);
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
