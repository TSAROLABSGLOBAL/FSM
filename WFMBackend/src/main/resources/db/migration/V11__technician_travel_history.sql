CREATE TABLE IF NOT EXISTS technician_travel_history (
    id BIGSERIAL PRIMARY KEY,
    technician_id VARCHAR(24) NOT NULL REFERENCES technicians(id) ON DELETE CASCADE,
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    recorded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    source VARCHAR(16) NOT NULL DEFAULT 'GPS' CHECK (source IN ('GPS', 'manual', 'system')),
    location GEOGRAPHY(Point, 4326) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_technician_travel_history_technician
    ON technician_travel_history (technician_id);

CREATE INDEX IF NOT EXISTS idx_technician_travel_history_recorded_at
    ON technician_travel_history (recorded_at);

CREATE INDEX IF NOT EXISTS idx_technician_travel_history_technician_recorded
    ON technician_travel_history (technician_id, recorded_at);

CREATE INDEX IF NOT EXISTS idx_technician_travel_history_location
    ON technician_travel_history USING GIST (location);

CREATE UNIQUE INDEX IF NOT EXISTS uq_technician_travel_history_exact_duplicate
    ON technician_travel_history (technician_id, latitude, longitude, recorded_at);
