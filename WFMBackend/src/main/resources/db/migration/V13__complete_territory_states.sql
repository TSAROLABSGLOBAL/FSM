WITH state_seed(country_code, state_code, name) AS (
    VALUES
    ('US','AL','Alabama'),('US','AK','Alaska'),('US','AZ','Arizona'),('US','AR','Arkansas'),
    ('US','CA','California'),('US','CO','Colorado'),('US','CT','Connecticut'),('US','DE','Delaware'),
    ('US','DC','District of Columbia'),('US','FL','Florida'),('US','GA','Georgia'),('US','HI','Hawaii'),
    ('US','ID','Idaho'),('US','IL','Illinois'),('US','IN','Indiana'),('US','IA','Iowa'),
    ('US','KS','Kansas'),('US','KY','Kentucky'),('US','LA','Louisiana'),('US','ME','Maine'),
    ('US','MD','Maryland'),('US','MA','Massachusetts'),('US','MI','Michigan'),('US','MN','Minnesota'),
    ('US','MS','Mississippi'),('US','MO','Missouri'),('US','MT','Montana'),('US','NE','Nebraska'),
    ('US','NV','Nevada'),('US','NH','New Hampshire'),('US','NJ','New Jersey'),('US','NM','New Mexico'),
    ('US','NY','New York'),('US','NC','North Carolina'),('US','ND','North Dakota'),('US','OH','Ohio'),
    ('US','OK','Oklahoma'),('US','OR','Oregon'),('US','PA','Pennsylvania'),('US','RI','Rhode Island'),
    ('US','SC','South Carolina'),('US','SD','South Dakota'),('US','TN','Tennessee'),('US','TX','Texas'),
    ('US','UT','Utah'),('US','VT','Vermont'),('US','VA','Virginia'),('US','WA','Washington'),
    ('US','WV','West Virginia'),('US','WI','Wisconsin'),('US','WY','Wyoming'),
    ('IN','AP','Andhra Pradesh'),('IN','AR','Arunachal Pradesh'),('IN','AS','Assam'),('IN','BR','Bihar'),
    ('IN','CT','Chhattisgarh'),('IN','GA','Goa'),('IN','GJ','Gujarat'),('IN','HR','Haryana'),
    ('IN','HP','Himachal Pradesh'),('IN','JH','Jharkhand'),('IN','KA','Karnataka'),('IN','KL','Kerala'),
    ('IN','MP','Madhya Pradesh'),('IN','MH','Maharashtra'),('IN','MN','Manipur'),('IN','ML','Meghalaya'),
    ('IN','MZ','Mizoram'),('IN','NL','Nagaland'),('IN','OD','Odisha'),('IN','PB','Punjab'),
    ('IN','RJ','Rajasthan'),('IN','SK','Sikkim'),('IN','TN','Tamil Nadu'),('IN','TG','Telangana'),
    ('IN','TR','Tripura'),('IN','UP','Uttar Pradesh'),('IN','UT','Uttarakhand'),('IN','WB','West Bengal'),
    ('IN','AN','Andaman and Nicobar Islands'),('IN','CH','Chandigarh'),('IN','DN','Dadra and Nagar Haveli and Daman and Diu'),
    ('IN','DL','Delhi'),('IN','JK','Jammu and Kashmir'),('IN','LA','Ladakh'),('IN','LD','Lakshadweep'),('IN','PY','Puducherry'),
    ('GB','ENG','England'),('GB','SCT','Scotland'),('GB','WLS','Wales'),('GB','NIR','Northern Ireland'),
    ('CA','AB','Alberta'),('CA','BC','British Columbia'),('CA','MB','Manitoba'),('CA','NB','New Brunswick'),
    ('CA','NL','Newfoundland and Labrador'),('CA','NS','Nova Scotia'),('CA','NT','Northwest Territories'),('CA','NU','Nunavut'),
    ('CA','ON','Ontario'),('CA','PE','Prince Edward Island'),('CA','QC','Quebec'),('CA','SK','Saskatchewan'),('CA','YT','Yukon'),
    ('AU','ACT','Australian Capital Territory'),('AU','NSW','New South Wales'),('AU','NT','Northern Territory'),('AU','QLD','Queensland'),
    ('AU','SA','South Australia'),('AU','TAS','Tasmania'),('AU','VIC','Victoria'),('AU','WA','Western Australia'),
    ('DE','BW','Baden-Wurttemberg'),('DE','BY','Bavaria'),('DE','BE','Berlin'),('DE','BB','Brandenburg'),
    ('DE','HB','Bremen'),('DE','HH','Hamburg'),('DE','HE','Hesse'),('DE','MV','Mecklenburg-Vorpommern'),
    ('DE','NI','Lower Saxony'),('DE','NW','North Rhine-Westphalia'),('DE','RP','Rhineland-Palatinate'),('DE','SL','Saarland'),
    ('DE','SN','Saxony'),('DE','ST','Saxony-Anhalt'),('DE','SH','Schleswig-Holstein'),('DE','TH','Thuringia'),
    ('FR','ARA','Auvergne-Rhone-Alpes'),('FR','BFC','Bourgogne-Franche-Comte'),('FR','BRE','Brittany'),('FR','CVL','Centre-Val de Loire'),
    ('FR','COR','Corsica'),('FR','GES','Grand Est'),('FR','HDF','Hauts-de-France'),('FR','IDF','Ile-de-France'),
    ('FR','NOR','Normandy'),('FR','NAQ','Nouvelle-Aquitaine'),('FR','OCC','Occitanie'),('FR','PDL','Pays de la Loire'),
    ('FR','PAC','Provence-Alpes-Cote d Azur'),('FR','GP','Guadeloupe'),('FR','MQ','Martinique'),('FR','GF','French Guiana'),
    ('FR','RE','Reunion'),('FR','YT','Mayotte'),
    ('SG','CEN','Central Region'),('SG','EAS','East Region'),('SG','NOR','North Region'),('SG','NE','North-East Region'),('SG','WES','West Region')
),
inserted_states AS (
    INSERT INTO territory_states (id, country_id, state_code, name, boundary, metadata)
    SELECT
        LEFT('terr_state_' || lower(ss.country_code) || '_' || lower(ss.state_code), 24),
        c.id,
        ss.state_code,
        ss.name,
        ST_Multi(ST_Envelope(c.boundary)),
        '{"seeded": true, "fallback_boundary": true}'::jsonb
    FROM state_seed ss
    JOIN territory_countries c ON c.country_code = ss.country_code AND c.tenant_id = 'default'
    ON CONFLICT (tenant_id, country_id, state_code) DO NOTHING
    RETURNING id
),
states_without_city AS (
    SELECT s.id, s.tenant_id, s.state_code, s.name, s.boundary
    FROM territory_states s
    WHERE NOT EXISTS (
        SELECT 1 FROM territory_cities c
        WHERE c.tenant_id = s.tenant_id AND c.state_id = s.id
    )
),
inserted_cities AS (
    INSERT INTO territory_cities (id, tenant_id, state_id, name, boundary, metadata)
    SELECT
        'terr_city_' || substr(md5(s.id), 1, 14),
        s.tenant_id,
        s.id,
        s.name || ' Service City',
        ST_Multi(ST_Envelope(s.boundary)),
        '{"seeded": true, "default_child": true}'::jsonb
    FROM states_without_city s
    ON CONFLICT (tenant_id, state_id, name) DO NOTHING
    RETURNING id, tenant_id, name, boundary
),
inserted_branches AS (
    INSERT INTO territory_branches (id, tenant_id, city_id, branch_code, name, boundary, metadata)
    SELECT
        'terr_br_' || substr(md5(c.id), 1, 16),
        c.tenant_id,
        c.id,
        LEFT(upper(replace(c.name, ' ', '-')), 32),
        replace(c.name, ' Service City', '') || ' Central Branch',
        ST_Multi(ST_Envelope(c.boundary)),
        '{"seeded": true, "default_child": true}'::jsonb
    FROM inserted_cities c
    ON CONFLICT (tenant_id, city_id, branch_code) DO NOTHING
    RETURNING id, tenant_id, name, boundary
)
INSERT INTO territory_areas (id, tenant_id, branch_id, area_code, name, boundary, metadata)
SELECT
    'terr_area_' || substr(md5(b.id), 1, 14),
    b.tenant_id,
    b.id,
    LEFT(upper(replace(b.name, ' ', '-')), 32),
    replace(b.name, ' Central Branch', '') || ' Metro Area',
    ST_Multi(ST_Envelope(b.boundary)),
    '{"seeded": true, "default_child": true}'::jsonb
FROM inserted_branches b
ON CONFLICT (tenant_id, branch_id, area_code) DO NOTHING;

DELETE FROM territory_areas a
WHERE NOT EXISTS (SELECT 1 FROM territory_branches b WHERE b.id = a.branch_id);

DELETE FROM territory_branches b
WHERE NOT EXISTS (SELECT 1 FROM territory_cities c WHERE c.id = b.city_id);

DELETE FROM territory_cities c
WHERE NOT EXISTS (SELECT 1 FROM territory_states s WHERE s.id = c.state_id);

DELETE FROM territory_states s
WHERE NOT EXISTS (SELECT 1 FROM territory_countries c WHERE c.id = s.country_id);
