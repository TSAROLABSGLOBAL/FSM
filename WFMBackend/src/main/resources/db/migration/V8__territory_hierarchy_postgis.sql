CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE territory_countries (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    country_code VARCHAR(8) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MULTIPOLYGON, 4326) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_territory_countries_code UNIQUE (tenant_id, country_code)
);

CREATE TABLE territory_states (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    country_id VARCHAR(24) NOT NULL REFERENCES territory_countries(id) ON DELETE CASCADE,
    state_code VARCHAR(16) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MULTIPOLYGON, 4326) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_territory_states_code UNIQUE (tenant_id, country_id, state_code)
);

CREATE TABLE territory_cities (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    state_id VARCHAR(24) NOT NULL REFERENCES territory_states(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MULTIPOLYGON, 4326) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_territory_cities_name UNIQUE (tenant_id, state_id, name)
);

CREATE TABLE territory_branches (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    city_id VARCHAR(24) NOT NULL REFERENCES territory_cities(id) ON DELETE CASCADE,
    branch_code VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MULTIPOLYGON, 4326) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_territory_branches_code UNIQUE (tenant_id, city_id, branch_code)
);

CREATE TABLE territory_areas (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    branch_id VARCHAR(24) NOT NULL REFERENCES territory_branches(id) ON DELETE CASCADE,
    area_code VARCHAR(32) NOT NULL,
    name VARCHAR(255) NOT NULL,
    boundary GEOMETRY(MULTIPOLYGON, 4326) NOT NULL,
    metadata JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_territory_areas_code UNIQUE (tenant_id, branch_id, area_code)
);

CREATE INDEX idx_territory_states_country ON territory_states (country_id);
CREATE INDEX idx_territory_cities_state ON territory_cities (state_id);
CREATE INDEX idx_territory_branches_city ON territory_branches (city_id);
CREATE INDEX idx_territory_areas_branch ON territory_areas (branch_id);

CREATE INDEX idx_territory_countries_boundary ON territory_countries USING GIST (boundary);
CREATE INDEX idx_territory_states_boundary ON territory_states USING GIST (boundary);
CREATE INDEX idx_territory_cities_boundary ON territory_cities USING GIST (boundary);
CREATE INDEX idx_territory_branches_boundary ON territory_branches USING GIST (boundary);
CREATE INDEX idx_territory_areas_boundary ON territory_areas USING GIST (boundary);

INSERT INTO territory_countries (id, country_code, name, boundary, metadata)
VALUES (
    'terr_country_us',
    'US',
    'United States',
    ST_Multi(ST_GeomFromText('POLYGON((-125 24,-66 24,-66 49,-125 49,-125 24))', 4326)),
    '{"seeded": true}'::jsonb
)
ON CONFLICT (tenant_id, country_code) DO NOTHING;

INSERT INTO territory_states (id, country_id, state_code, name, boundary, metadata)
VALUES (
    'terr_state_il',
    'terr_country_us',
    'IL',
    'Illinois',
    ST_Multi(ST_GeomFromText('POLYGON((-91.60 36.90,-87.00 36.90,-87.00 42.60,-91.60 42.60,-91.60 36.90))', 4326)),
    '{"seeded": true}'::jsonb
)
ON CONFLICT (tenant_id, country_id, state_code) DO NOTHING;

INSERT INTO territory_cities (id, state_id, name, boundary, metadata)
VALUES (
    'terr_city_chicago',
    'terr_state_il',
    'Chicago',
    ST_Multi(ST_GeomFromText('POLYGON((-87.91 41.70,-87.58 41.70,-87.58 42.08,-87.91 42.08,-87.91 41.70))', 4326)),
    '{"seeded": true, "dispatch_map": true}'::jsonb
)
ON CONFLICT (tenant_id, state_id, name) DO NOTHING;

INSERT INTO territory_branches (id, city_id, branch_code, name, boundary, metadata)
VALUES (
    'terr_branch_chi_central',
    'terr_city_chicago',
    'CHI-CENTRAL',
    'Chicago Central Branch',
    ST_Multi(ST_GeomFromText('POLYGON((-87.86 41.74,-87.62 41.74,-87.62 42.03,-87.86 42.03,-87.86 41.74))', 4326)),
    '{"seeded": true, "dispatch_map": true}'::jsonb
)
ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING;

INSERT INTO territory_areas (id, branch_id, area_code, name, boundary, metadata)
VALUES (
    'terr_area_chi_metro',
    'terr_branch_chi_central',
    'CHI-METRO',
    'Chicago Metro Service Area',
    ST_Multi(ST_GeomFromText('POLYGON((-87.84 41.76,-87.64 41.76,-87.64 42.01,-87.84 42.01,-87.84 41.76))', 4326)),
    '{"seeded": true, "dispatch_map": true}'::jsonb
)
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;
