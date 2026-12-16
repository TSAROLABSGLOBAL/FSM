-- Remove generated fallback city rows once a state has real city choices.
-- This keeps legacy fallback data only for states where no richer city data exists.

DELETE FROM territory_cities city
USING territory_states state, territory_countries country
WHERE city.state_id = state.id
  AND state.country_id = country.id
  AND country.country_code IN ('IN', 'US', 'GB', 'CA', 'AU', 'DE', 'FR', 'SG')
  AND (
    city.name = state.name
    OR city.name = state.name || ' Service City'
  )
  AND EXISTS (
    SELECT 1
    FROM territory_cities real_city
    WHERE real_city.state_id = state.id
      AND real_city.id <> city.id
      AND real_city.name <> state.name
      AND real_city.name <> state.name || ' Service City'
  );
