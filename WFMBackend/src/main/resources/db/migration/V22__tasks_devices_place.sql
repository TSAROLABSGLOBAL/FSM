-- Persist the UIM place (GeographicSite) associated with an assigned inventory device.
-- Captured at assign time so install can move lat/long to the task site and uninstall
-- can restore lat/long from this place snapshot without re-fetching inventory.

ALTER TABLE tasks_devices ADD COLUMN IF NOT EXISTS place JSONB;
