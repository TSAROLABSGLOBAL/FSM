WITH states_without_city AS (
    SELECT s.id, s.tenant_id, s.state_code, s.name, s.boundary
    FROM territory_states s
    WHERE NOT EXISTS (
        SELECT 1 FROM territory_cities c
        WHERE c.tenant_id = s.tenant_id AND c.state_id = s.id
    )
),
inserted_cities AS (
    INSERT INTO territory_cities (id, tenant_id, state_id, name, boundary, metadata)
    SELECT
        'terr_city_' || substr(md5(s.id), 1, 14),
        s.tenant_id,
        s.id,
        s.name || ' Service City',
        ST_Multi(ST_Envelope(s.boundary)),
        '{"seeded": true, "default_child": true}'::jsonb
    FROM states_without_city s
    ON CONFLICT (tenant_id, state_id, name) DO NOTHING
    RETURNING id, tenant_id, name, boundary
),
cities_without_branch AS (
    SELECT c.id, c.tenant_id, c.name, c.boundary
    FROM territory_cities c
    WHERE NOT EXISTS (
        SELECT 1 FROM territory_branches b
        WHERE b.tenant_id = c.tenant_id AND b.city_id = c.id
    )
),
inserted_branches AS (
    INSERT INTO territory_branches (id, tenant_id, city_id, branch_code, name, boundary, metadata)
    SELECT
        'terr_br_' || substr(md5(c.id), 1, 16),
        c.tenant_id,
        c.id,
        LEFT(upper(regexp_replace(c.name, '[^A-Za-z0-9]+', '-', 'g')), 32),
        replace(c.name, ' Service City', '') || ' Central Branch',
        ST_Multi(ST_Envelope(c.boundary)),
        '{"seeded": true, "default_child": true}'::jsonb
    FROM cities_without_branch c
    ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING
    RETURNING id, tenant_id, name, boundary
),
branches_without_area AS (
    SELECT b.id, b.tenant_id, b.name, b.boundary
    FROM territory_branches b
    WHERE NOT EXISTS (
        SELECT 1 FROM territory_areas a
        WHERE a.tenant_id = b.tenant_id AND a.branch_id = b.id
    )
)
INSERT INTO territory_areas (id, tenant_id, branch_id, area_code, name, boundary, metadata)
SELECT
    'terr_area_' || substr(md5(b.id), 1, 14),
    b.tenant_id,
    b.id,
    LEFT(upper(regexp_replace(b.name, '[^A-Za-z0-9]+', '-', 'g')), 32),
    replace(b.name, ' Central Branch', '') || ' Metro Area',
    ST_Multi(ST_Envelope(b.boundary)),
    '{"seeded": true, "default_child": true}'::jsonb
FROM branches_without_area b
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;
