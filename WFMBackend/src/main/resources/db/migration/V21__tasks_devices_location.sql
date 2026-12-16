-- Store the geographic location of an assigned inventory (UIM) device on its task snapshot.
-- The values are inherited from the device's assigned UIM place (GeographicSite) at assign time:
-- latitude/longitude coordinates plus the postal code and ISO alpha-2 country code.

ALTER TABLE tasks_devices ADD COLUMN IF NOT EXISTS latitude     DOUBLE PRECISION;
ALTER TABLE tasks_devices ADD COLUMN IF NOT EXISTS longitude    DOUBLE PRECISION;
ALTER TABLE tasks_devices ADD COLUMN IF NOT EXISTS postal_code  VARCHAR(32);
ALTER TABLE tasks_devices ADD COLUMN IF NOT EXISTS country_code VARCHAR(8);
