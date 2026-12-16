-- Expand territory dropdown data with practical city and area choices.
-- Keeps the existing hierarchy intact while removing generated state-name fallback
-- cities wherever richer city data is available.

WITH city_seed(country_code, state_name, city_name) AS (
  VALUES
    ('IN', 'Andhra Pradesh', 'Visakhapatnam'),
    ('IN', 'Andhra Pradesh', 'Vijayawada'),
    ('IN', 'Andhra Pradesh', 'Guntur'),
    ('IN', 'Andhra Pradesh', 'Tirupati'),
    ('IN', 'Andhra Pradesh', 'Kurnool'),
    ('IN', 'Karnataka', 'Bengaluru'),
    ('IN', 'Karnataka', 'Mysuru'),
    ('IN', 'Karnataka', 'Mangaluru'),
    ('IN', 'Karnataka', 'Hubballi'),
    ('IN', 'Karnataka', 'Belagavi'),
    ('IN', 'Telangana', 'Hyderabad'),
    ('IN', 'Telangana', 'Warangal'),
    ('IN', 'Telangana', 'Nizamabad'),
    ('IN', 'Telangana', 'Karimnagar'),
    ('IN', 'Telangana', 'Khammam'),
    ('IN', 'Tamil Nadu', 'Chennai'),
    ('IN', 'Tamil Nadu', 'Coimbatore'),
    ('IN', 'Tamil Nadu', 'Madurai'),
    ('IN', 'Tamil Nadu', 'Tiruchirappalli'),
    ('IN', 'Tamil Nadu', 'Salem'),
    ('IN', 'Maharashtra', 'Mumbai'),
    ('IN', 'Maharashtra', 'Pune'),
    ('IN', 'Maharashtra', 'Nagpur'),
    ('IN', 'Maharashtra', 'Nashik'),
    ('IN', 'Maharashtra', 'Aurangabad'),
    ('IN', 'Delhi', 'New Delhi'),
    ('IN', 'Delhi', 'Dwarka'),
    ('IN', 'Delhi', 'Rohini'),
    ('IN', 'Delhi', 'Saket'),
    ('IN', 'Gujarat', 'Ahmedabad'),
    ('IN', 'Gujarat', 'Surat'),
    ('IN', 'Gujarat', 'Vadodara'),
    ('IN', 'Gujarat', 'Rajkot'),
    ('IN', 'Rajasthan', 'Jaipur'),
    ('IN', 'Rajasthan', 'Jodhpur'),
    ('IN', 'Rajasthan', 'Udaipur'),
    ('IN', 'Rajasthan', 'Kota'),
    ('IN', 'Kerala', 'Kochi'),
    ('IN', 'Kerala', 'Thiruvananthapuram'),
    ('IN', 'Kerala', 'Kozhikode'),
    ('IN', 'Kerala', 'Thrissur'),
    ('IN', 'West Bengal', 'Kolkata'),
    ('IN', 'West Bengal', 'Howrah'),
    ('IN', 'West Bengal', 'Durgapur'),
    ('IN', 'West Bengal', 'Siliguri'),
    ('IN', 'Uttar Pradesh', 'Lucknow'),
    ('IN', 'Uttar Pradesh', 'Kanpur'),
    ('IN', 'Uttar Pradesh', 'Noida'),
    ('IN', 'Uttar Pradesh', 'Varanasi'),
    ('IN', 'Uttar Pradesh', 'Agra'),
    ('IN', 'Madhya Pradesh', 'Bhopal'),
    ('IN', 'Madhya Pradesh', 'Indore'),
    ('IN', 'Madhya Pradesh', 'Gwalior'),
    ('IN', 'Haryana', 'Gurugram'),
    ('IN', 'Haryana', 'Faridabad'),
    ('IN', 'Punjab', 'Ludhiana'),
    ('IN', 'Punjab', 'Amritsar'),
    ('IN', 'Bihar', 'Patna'),
    ('IN', 'Odisha', 'Bhubaneswar'),
    ('IN', 'Assam', 'Guwahati'),
    ('US', 'Illinois', 'Chicago'),
    ('US', 'Illinois', 'Springfield'),
    ('US', 'Illinois', 'Naperville'),
    ('US', 'Illinois', 'Peoria'),
    ('US', 'California', 'Los Angeles'),
    ('US', 'California', 'San Francisco'),
    ('US', 'California', 'San Diego'),
    ('US', 'California', 'San Jose'),
    ('US', 'California', 'Sacramento'),
    ('US', 'Texas', 'Houston'),
    ('US', 'Texas', 'Dallas'),
    ('US', 'Texas', 'Austin'),
    ('US', 'Texas', 'San Antonio'),
    ('US', 'New York', 'New York City'),
    ('US', 'New York', 'Buffalo'),
    ('US', 'New York', 'Albany'),
    ('US', 'New York', 'Rochester'),
    ('US', 'Florida', 'Miami'),
    ('US', 'Florida', 'Orlando'),
    ('US', 'Florida', 'Tampa'),
    ('US', 'Florida', 'Jacksonville'),
    ('US', 'Washington', 'Seattle'),
    ('US', 'Washington', 'Spokane'),
    ('US', 'Georgia', 'Atlanta'),
    ('US', 'Arizona', 'Phoenix'),
    ('US', 'Colorado', 'Denver'),
    ('US', 'Massachusetts', 'Boston'),
    ('US', 'Nevada', 'Las Vegas'),
    ('US', 'Pennsylvania', 'Philadelphia'),
    ('GB', 'England', 'London'),
    ('GB', 'England', 'Manchester'),
    ('GB', 'England', 'Birmingham'),
    ('GB', 'England', 'Leeds'),
    ('GB', 'Scotland', 'Edinburgh'),
    ('GB', 'Scotland', 'Glasgow'),
    ('GB', 'Wales', 'Cardiff'),
    ('GB', 'Northern Ireland', 'Belfast'),
    ('CA', 'Ontario', 'Toronto'),
    ('CA', 'Ontario', 'Ottawa'),
    ('CA', 'Ontario', 'Mississauga'),
    ('CA', 'Quebec', 'Montreal'),
    ('CA', 'Quebec', 'Quebec City'),
    ('CA', 'British Columbia', 'Vancouver'),
    ('CA', 'British Columbia', 'Victoria'),
    ('CA', 'Alberta', 'Calgary'),
    ('CA', 'Alberta', 'Edmonton'),
    ('AU', 'New South Wales', 'Sydney'),
    ('AU', 'New South Wales', 'Newcastle'),
    ('AU', 'Victoria', 'Melbourne'),
    ('AU', 'Victoria', 'Geelong'),
    ('AU', 'Queensland', 'Brisbane'),
    ('AU', 'Queensland', 'Gold Coast'),
    ('AU', 'Western Australia', 'Perth'),
    ('AU', 'South Australia', 'Adelaide'),
    ('DE', 'Bavaria', 'Munich'),
    ('DE', 'Bavaria', 'Nuremberg'),
    ('DE', 'Berlin', 'Berlin'),
    ('DE', 'Hamburg', 'Hamburg'),
    ('DE', 'Hesse', 'Frankfurt'),
    ('DE', 'North Rhine-Westphalia', 'Cologne'),
    ('DE', 'North Rhine-Westphalia', 'Dusseldorf'),
    ('FR', 'Ile-de-France', 'Paris'),
    ('FR', 'Provence-Alpes-Cote d''Azur', 'Marseille'),
    ('FR', 'Auvergne-Rhone-Alpes', 'Lyon'),
    ('FR', 'Occitanie', 'Toulouse'),
    ('FR', 'Nouvelle-Aquitaine', 'Bordeaux'),
    ('FR', 'Hauts-de-France', 'Lille'),
    ('SG', 'Central Region', 'Downtown Core'),
    ('SG', 'Central Region', 'Orchard'),
    ('SG', 'East Region', 'Tampines'),
    ('SG', 'North-East Region', 'Punggol'),
    ('SG', 'West Region', 'Jurong East')
),
matched_cities AS (
  SELECT
    substring(md5('city:' || s.id || ':' || seed.city_name) from 1 for 24) AS id,
    s.tenant_id,
    s.id AS state_id,
    seed.city_name,
    s.boundary
  FROM city_seed seed
  JOIN territory_countries c ON c.country_code = seed.country_code
  JOIN territory_states s ON s.country_id = c.id AND s.name = seed.state_name
)
INSERT INTO territory_cities (id, tenant_id, state_id, name, boundary, metadata)
SELECT id, tenant_id, state_id, city_name, boundary, jsonb_build_object('seed', 'major-city')
FROM matched_cities
ON CONFLICT (tenant_id, state_id, name) DO NOTHING;

WITH city_seed(country_code, state_name, city_name) AS (
  VALUES
    ('IN', 'Andhra Pradesh', 'Visakhapatnam'), ('IN', 'Andhra Pradesh', 'Vijayawada'), ('IN', 'Andhra Pradesh', 'Guntur'), ('IN', 'Andhra Pradesh', 'Tirupati'), ('IN', 'Andhra Pradesh', 'Kurnool'),
    ('IN', 'Karnataka', 'Bengaluru'), ('IN', 'Karnataka', 'Mysuru'), ('IN', 'Karnataka', 'Mangaluru'), ('IN', 'Karnataka', 'Hubballi'), ('IN', 'Karnataka', 'Belagavi'),
    ('IN', 'Telangana', 'Hyderabad'), ('IN', 'Telangana', 'Warangal'), ('IN', 'Telangana', 'Nizamabad'), ('IN', 'Telangana', 'Karimnagar'), ('IN', 'Telangana', 'Khammam'),
    ('IN', 'Tamil Nadu', 'Chennai'), ('IN', 'Tamil Nadu', 'Coimbatore'), ('IN', 'Tamil Nadu', 'Madurai'), ('IN', 'Tamil Nadu', 'Tiruchirappalli'), ('IN', 'Tamil Nadu', 'Salem'),
    ('IN', 'Maharashtra', 'Mumbai'), ('IN', 'Maharashtra', 'Pune'), ('IN', 'Maharashtra', 'Nagpur'), ('IN', 'Maharashtra', 'Nashik'), ('IN', 'Maharashtra', 'Aurangabad'),
    ('IN', 'Delhi', 'New Delhi'), ('IN', 'Delhi', 'Dwarka'), ('IN', 'Delhi', 'Rohini'), ('IN', 'Delhi', 'Saket'),
    ('US', 'Illinois', 'Chicago'), ('US', 'Illinois', 'Springfield'), ('US', 'Illinois', 'Naperville'), ('US', 'Illinois', 'Peoria'),
    ('US', 'California', 'Los Angeles'), ('US', 'California', 'San Francisco'), ('US', 'California', 'San Diego'), ('US', 'California', 'San Jose'), ('US', 'California', 'Sacramento'),
    ('US', 'Texas', 'Houston'), ('US', 'Texas', 'Dallas'), ('US', 'Texas', 'Austin'), ('US', 'Texas', 'San Antonio'),
    ('US', 'New York', 'New York City'), ('US', 'New York', 'Buffalo'), ('US', 'New York', 'Albany'), ('US', 'New York', 'Rochester'),
    ('US', 'Florida', 'Miami'), ('US', 'Florida', 'Orlando'), ('US', 'Florida', 'Tampa'), ('US', 'Florida', 'Jacksonville')
)
DELETE FROM territory_cities city
USING territory_states state, territory_countries country
WHERE city.state_id = state.id
  AND state.country_id = country.id
  AND city.name = state.name
  AND country.country_code IN ('IN', 'US', 'GB', 'CA', 'AU', 'DE', 'FR', 'SG')
  AND EXISTS (
    SELECT 1
    FROM territory_cities other_city
    WHERE other_city.state_id = state.id
      AND other_city.id <> city.id
  );

INSERT INTO territory_branches (id, tenant_id, city_id, branch_code, name, boundary, metadata)
SELECT
  substring(md5('branch:' || city.id || ':main') from 1 for 24),
  city.tenant_id,
  city.id,
  'MAIN',
  city.name || ' Main Branch',
  city.boundary,
  jsonb_build_object('seed', 'major-city')
FROM territory_cities city
WHERE NOT EXISTS (
  SELECT 1 FROM territory_branches branch WHERE branch.city_id = city.id
)
ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING;

WITH area_seed(area_code, area_suffix) AS (
  VALUES
    ('CENTRAL', 'Central Area'),
    ('NORTH', 'North Area'),
    ('SOUTH', 'South Area')
)
INSERT INTO territory_areas (id, tenant_id, branch_id, area_code, name, boundary, metadata)
SELECT
  substring(md5('area:' || branch.id || ':' || seed.area_code) from 1 for 24),
  branch.tenant_id,
  branch.id,
  seed.area_code,
  city.name || ' ' || seed.area_suffix,
  branch.boundary,
  jsonb_build_object('seed', 'major-city')
FROM territory_branches branch
JOIN territory_cities city ON city.id = branch.city_id
CROSS JOIN area_seed seed
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;
