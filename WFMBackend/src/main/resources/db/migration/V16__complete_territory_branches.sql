INSERT INTO territory_branches (id, tenant_id, city_id, branch_code, name, boundary, metadata)
SELECT
    'terr_br_' || substr(md5(c.id), 1, 16),
    c.tenant_id,
    c.id,
    LEFT(upper(regexp_replace(c.name, '[^A-Za-z0-9]+', '-', 'g')), 32),
    replace(c.name, ' Service City', '') || ' Central Branch',
    ST_Multi(ST_Envelope(c.boundary)),
    '{"seeded": true, "default_child": true}'::jsonb
FROM territory_cities c
WHERE NOT EXISTS (
    SELECT 1 FROM territory_branches b
    WHERE b.tenant_id = c.tenant_id AND b.city_id = c.id
)
ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING;

INSERT INTO territory_areas (id, tenant_id, branch_id, area_code, name, boundary, metadata)
SELECT
    'terr_area_' || substr(md5(b.id), 1, 14),
    b.tenant_id,
    b.id,
    LEFT(upper(regexp_replace(b.name, '[^A-Za-z0-9]+', '-', 'g')), 32),
    replace(b.name, ' Central Branch', '') || ' Metro Area',
    ST_Multi(ST_Envelope(b.boundary)),
    '{"seeded": true, "default_child": true}'::jsonb
FROM territory_branches b
WHERE NOT EXISTS (
    SELECT 1 FROM territory_areas a
    WHERE a.tenant_id = b.tenant_id AND a.branch_id = b.id
)
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;
