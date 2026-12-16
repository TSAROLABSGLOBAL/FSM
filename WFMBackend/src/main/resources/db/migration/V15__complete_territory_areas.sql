WITH branches_without_area AS (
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
