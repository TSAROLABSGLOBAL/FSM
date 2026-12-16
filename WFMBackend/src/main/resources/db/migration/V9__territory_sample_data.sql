-- Territory hierarchy tables (DDL was missing historically; V6+ seed data depends on them).
CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE IF NOT EXISTS territory_countries (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    country_code VARCHAR(8) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MultiPolygon, 4326),
    metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_countries_tenant_code UNIQUE (tenant_id, country_code)
);

CREATE TABLE IF NOT EXISTS territory_states (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    country_id VARCHAR(24) NOT NULL REFERENCES territory_countries(id) ON DELETE CASCADE,
    state_code VARCHAR(16) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MultiPolygon, 4326),
    metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_states_tenant_country_code UNIQUE (tenant_id, country_id, state_code)
);

CREATE TABLE IF NOT EXISTS territory_cities (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    state_id VARCHAR(24) NOT NULL REFERENCES territory_states(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MultiPolygon, 4326),
    metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_cities_tenant_state_name UNIQUE (tenant_id, state_id, name)
);

CREATE TABLE IF NOT EXISTS territory_branches (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    city_id VARCHAR(24) NOT NULL REFERENCES territory_cities(id) ON DELETE CASCADE,
    branch_code VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MultiPolygon, 4326),
    metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_branches_tenant_city_code UNIQUE (tenant_id, city_id, branch_code)
);

CREATE TABLE IF NOT EXISTS territory_areas (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    branch_id VARCHAR(24) NOT NULL REFERENCES territory_branches(id) ON DELETE CASCADE,
    area_code VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MultiPolygon, 4326),
    metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_territory_areas_tenant_branch_code UNIQUE (tenant_id, branch_id, area_code)
);

CREATE INDEX IF NOT EXISTS idx_territory_countries_boundary ON territory_countries USING GIST (boundary);
CREATE INDEX IF NOT EXISTS idx_territory_states_boundary ON territory_states USING GIST (boundary);
CREATE INDEX IF NOT EXISTS idx_territory_cities_boundary ON territory_cities USING GIST (boundary);
CREATE INDEX IF NOT EXISTS idx_territory_branches_boundary ON territory_branches USING GIST (boundary);
CREATE INDEX IF NOT EXISTS idx_territory_areas_boundary ON territory_areas USING GIST (boundary);

INSERT INTO territory_countries (id, country_code, name, boundary, metadata)
VALUES
    ('terr_country_us', 'US', 'United States',
        ST_Multi(ST_GeomFromText('POLYGON((-125.0 24.0,-66.0 24.0,-66.0 50.0,-125.0 50.0,-125.0 24.0))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_country_in', 'IN', 'India',
        ST_Multi(ST_GeomFromText('POLYGON((68.0 6.0,97.5 6.0,97.5 37.5,68.0 37.5,68.0 6.0))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, country_code) DO NOTHING;


INSERT INTO territory_states (id, country_id, state_code, name, boundary, metadata)
VALUES
    ('terr_state_il', 'terr_country_us', 'IL', 'Illinois',
        ST_Multi(ST_GeomFromText('POLYGON((-91.5 36.9,-87.0 36.9,-87.0 42.6,-91.5 42.6,-91.5 36.9))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_state_ca', 'terr_country_us', 'CA', 'California',
        ST_Multi(ST_GeomFromText('POLYGON((-124.5 32.5,-114.0 32.5,-114.0 42.1,-124.5 42.1,-124.5 32.5))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_state_tx', 'terr_country_us', 'TX', 'Texas',
        ST_Multi(ST_GeomFromText('POLYGON((-106.7 25.8,-93.4 25.8,-93.4 36.6,-106.7 36.6,-106.7 25.8))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_state_tg', 'terr_country_in', 'TG', 'Telangana',
        ST_Multi(ST_GeomFromText('POLYGON((77.1 15.8,81.4 15.8,81.4 19.9,77.1 19.9,77.1 15.8))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_state_ka', 'terr_country_in', 'KA', 'Karnataka',
        ST_Multi(ST_GeomFromText('POLYGON((74.0 11.5,78.6 11.5,78.6 18.6,74.0 18.6,74.0 11.5))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, country_id, state_code) DO NOTHING;

INSERT INTO territory_cities (id, state_id, name, boundary, metadata)
VALUES
    ('terr_city_chicago', 'terr_state_il', 'Chicago',
        ST_Multi(ST_GeomFromText('POLYGON((-87.95 41.64,-87.52 41.64,-87.52 42.03,-87.95 42.03,-87.95 41.64))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_springfield', 'terr_state_il', 'Springfield',
        ST_Multi(ST_GeomFromText('POLYGON((-89.78 39.70,-89.55 39.70,-89.55 39.88,-89.78 39.88,-89.78 39.70))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_la', 'terr_state_ca', 'Los Angeles',
        ST_Multi(ST_GeomFromText('POLYGON((-118.67 33.70,-118.15 33.70,-118.15 34.34,-118.67 34.34,-118.67 33.70))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_sf', 'terr_state_ca', 'San Francisco',
        ST_Multi(ST_GeomFromText('POLYGON((-122.55 37.68,-122.34 37.68,-122.34 37.84,-122.55 37.84,-122.55 37.68))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_dallas', 'terr_state_tx', 'Dallas',
        ST_Multi(ST_GeomFromText('POLYGON((-97.00 32.60,-96.55 32.60,-96.55 33.05,-97.00 33.05,-97.00 32.60))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_austin', 'terr_state_tx', 'Austin',
        ST_Multi(ST_GeomFromText('POLYGON((-97.95 30.10,-97.55 30.10,-97.55 30.50,-97.95 30.50,-97.95 30.10))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_hyd', 'terr_state_tg', 'Hyderabad',
        ST_Multi(ST_GeomFromText('POLYGON((78.20 17.20,78.70 17.20,78.70 17.60,78.20 17.60,78.20 17.20))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_city_bengaluru', 'terr_state_ka', 'Bengaluru',
        ST_Multi(ST_GeomFromText('POLYGON((77.35 12.80,77.85 12.80,77.85 13.15,77.35 13.15,77.35 12.80))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, state_id, name) DO NOTHING;

INSERT INTO territory_branches (id, city_id, branch_code, name, boundary, metadata)
VALUES
    ('terr_br_chi_north', 'terr_city_chicago', 'CHI-NORTH', 'Chicago North Branch',
        ST_Multi(ST_GeomFromText('POLYGON((-87.86 41.90,-87.62 41.90,-87.62 42.03,-87.86 42.03,-87.86 41.90))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_chi_south', 'terr_city_chicago', 'CHI-SOUTH', 'Chicago South Branch',
        ST_Multi(ST_GeomFromText('POLYGON((-87.86 41.74,-87.62 41.74,-87.62 41.90,-87.86 41.90,-87.86 41.74))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_la_west', 'terr_city_la', 'LA-WEST', 'Los Angeles West Branch',
        ST_Multi(ST_GeomFromText('POLYGON((-118.55 33.85,-118.30 33.85,-118.30 34.15,-118.55 34.15,-118.55 33.85))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_sf_central', 'terr_city_sf', 'SF-CENTRAL', 'San Francisco Central Branch',
        ST_Multi(ST_GeomFromText('POLYGON((-122.48 37.72,-122.38 37.72,-122.38 37.81,-122.48 37.81,-122.48 37.72))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_dal_north', 'terr_city_dallas', 'DAL-NORTH', 'Dallas North Branch',
        ST_Multi(ST_GeomFromText('POLYGON((-96.90 32.78,-96.65 32.78,-96.65 33.00,-96.90 33.00,-96.90 32.78))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_hyd_west', 'terr_city_hyd', 'HYD-WEST', 'Hyderabad West Branch',
        ST_Multi(ST_GeomFromText('POLYGON((78.30 17.32,78.48 17.32,78.48 17.52,78.30 17.52,78.30 17.32))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_br_blr_east', 'terr_city_bengaluru', 'BLR-EAST', 'Bengaluru East Branch',
        ST_Multi(ST_GeomFromText('POLYGON((77.55 12.88,77.78 12.88,77.78 13.08,77.55 13.08,77.55 12.88))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING;

INSERT INTO territory_areas (id, branch_id, area_code, name, boundary, metadata)
VALUES
    ('terr_area_chi_nw', 'terr_br_chi_north', 'CHI-NW', 'Chicago Northwest Area',
        ST_Multi(ST_GeomFromText('POLYGON((-87.84 41.93,-87.70 41.93,-87.70 42.01,-87.84 42.01,-87.84 41.93))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_chi_lkv', 'terr_br_chi_north', 'CHI-LKV', 'Lakeview Service Area',
        ST_Multi(ST_GeomFromText('POLYGON((-87.70 41.93,-87.62 41.93,-87.62 42.00,-87.70 42.00,-87.70 41.93))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_chi_sw', 'terr_br_chi_south', 'CHI-SW', 'Chicago Southwest Area',
        ST_Multi(ST_GeomFromText('POLYGON((-87.82 41.74,-87.68 41.74,-87.68 41.86,-87.82 41.86,-87.82 41.74))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_la_sm', 'terr_br_la_west', 'LA-SM', 'Santa Monica Area',
        ST_Multi(ST_GeomFromText('POLYGON((-118.53 33.98,-118.43 33.98,-118.43 34.08,-118.53 34.08,-118.53 33.98))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_sf_soma', 'terr_br_sf_central', 'SF-SOMA', 'SoMa Service Area',
        ST_Multi(ST_GeomFromText('POLYGON((-122.42 37.76,-122.38 37.76,-122.38 37.79,-122.42 37.79,-122.42 37.76))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_dal_plano', 'terr_br_dal_north', 'DAL-PLN', 'Plano Service Area',
        ST_Multi(ST_GeomFromText('POLYGON((-96.82 32.90,-96.68 32.90,-96.68 33.00,-96.82 33.00,-96.82 32.90))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_hyd_hitec', 'terr_br_hyd_west', 'HYD-HITEC', 'HITEC City Area',
        ST_Multi(ST_GeomFromText('POLYGON((78.34 17.42,78.40 17.42,78.40 17.48,78.34 17.48,78.34 17.42))', 4326)),
        '{"seeded": true}'::jsonb),
    ('terr_area_blr_wfd', 'terr_br_blr_east', 'BLR-WFD', 'Whitefield Area',
        ST_Multi(ST_GeomFromText('POLYGON((77.68 12.94,77.76 12.94,77.76 13.02,77.68 13.02,77.68 12.94))', 4326)),
        '{"seeded": true}'::jsonb)
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;
