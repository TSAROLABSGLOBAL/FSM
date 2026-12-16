INSERT INTO territory_countries (id, country_code, name, boundary, metadata)
VALUES
    ('terr_country_uk', 'GB', 'United Kingdom',
        ST_Multi(ST_GeomFromText('POLYGON((-8.7 49.8,1.9 49.8,1.9 60.9,-8.7 60.9,-8.7 49.8))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_ca', 'CA', 'Canada',
        ST_Multi(ST_GeomFromText('POLYGON((-141.0 41.7,-52.6 41.7,-52.6 83.2,-141.0 83.2,-141.0 41.7))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_au', 'AU', 'Australia',
        ST_Multi(ST_GeomFromText('POLYGON((112.9 -44.0,154.0 -44.0,154.0 -10.0,112.9 -10.0,112.9 -44.0))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_de', 'DE', 'Germany',
        ST_Multi(ST_GeomFromText('POLYGON((5.8 47.2,15.1 47.2,15.1 55.1,5.8 55.1,5.8 47.2))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_fr', 'FR', 'France',
        ST_Multi(ST_GeomFromText('POLYGON((-5.2 41.3,9.7 41.3,9.7 51.2,-5.2 51.2,-5.2 41.3))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_sg', 'SG', 'Singapore',
        ST_Multi(ST_GeomFromText('POLYGON((103.60 1.15,104.05 1.15,104.05 1.48,103.60 1.48,103.60 1.15))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, country_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS territory_selections (
    id BIGSERIAL PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    user_id VARCHAR(128) NOT NULL DEFAULT 'dispatch-map',
    country_id VARCHAR(24) REFERENCES territory_countries(id) ON DELETE SET NULL,
    state_id VARCHAR(24) REFERENCES territory_states(id) ON DELETE SET NULL,
    city_id VARCHAR(24) REFERENCES territory_cities(id) ON DELETE SET NULL,
    area_id VARCHAR(24) REFERENCES territory_areas(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_selections_user UNIQUE (tenant_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_territory_selections_country ON territory_selections (country_id);
CREATE INDEX IF NOT EXISTS idx_territory_selections_state ON territory_selections (state_id);
CREATE INDEX IF NOT EXISTS idx_territory_selections_city ON territory_selections (city_id);
CREATE INDEX IF NOT EXISTS idx_territory_selections_area ON territory_selections (area_id);
