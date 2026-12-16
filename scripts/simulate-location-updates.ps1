param(
    [int]$IntervalSeconds = 5,
    [int]$Iterations = 0,
    [string]$Container = "wfm-integrated-postgres",
    [string]$Database = "wfm",
    [string]$User = "wfm",
    [string]$TenantId = "default",
    [switch]$TasksOnly,
    [switch]$TechniciansOnly
)

$ErrorActionPreference = "Stop"

$sql = @"
WITH params AS (
    SELECT
        '$TenantId'::text AS tenant_id,
        floor(random() * 1000)::int AS run_offset,
        ARRAY[
            jsonb_build_object('name','I-90 at Cumberland Ave','lat',41.984735,'lng',-87.836248),
            jsonb_build_object('name','Touhy Ave at Central Ave','lat',42.012829,'lng',-87.766984),
            jsonb_build_object('name','Dempster St at Waukegan Rd','lat',42.040826,'lng',-87.800612),
            jsonb_build_object('name','Golf Rd at Milwaukee Ave','lat',42.053502,'lng',-87.836118),
            jsonb_build_object('name','Harlem Ave at Lake St','lat',41.888507,'lng',-87.804933),
            jsonb_build_object('name','Roosevelt Rd at Cicero Ave','lat',41.865532,'lng',-87.745237),
            jsonb_build_object('name','Cermak Rd at Pulaski Rd','lat',41.851679,'lng',-87.724997),
            jsonb_build_object('name','Archer Ave at Pulaski Rd','lat',41.800742,'lng',-87.723861),
            jsonb_build_object('name','95th St at Western Ave','lat',41.720718,'lng',-87.681692),
            jsonb_build_object('name','79th St at Kedzie Ave','lat',41.749929,'lng',-87.702591),
            jsonb_build_object('name','63rd St at Western Ave','lat',41.779223,'lng',-87.684055),
            jsonb_build_object('name','55th St at Kedzie Ave','lat',41.793717,'lng',-87.704451),
            jsonb_build_object('name','I-55 at Damen Ave','lat',41.831442,'lng',-87.674219),
            jsonb_build_object('name','Grand Ave at Western Ave','lat',41.891075,'lng',-87.686867),
            jsonb_build_object('name','Fullerton Ave at California Ave','lat',41.924944,'lng',-87.697893),
            jsonb_build_object('name','Irving Park Rd at Kedzie Ave','lat',41.953846,'lng',-87.708358),
            jsonb_build_object('name','Foster Ave at Pulaski Rd','lat',41.975459,'lng',-87.728087),
            jsonb_build_object('name','Devon Ave at Western Ave','lat',41.997923,'lng',-87.689552)
        ] AS tech_sites,
        ARRAY[
            jsonb_build_object('name','Park Ridge office building','lat',42.010381,'lng',-87.828513),
            jsonb_build_object('name','Niles commercial building','lat',42.018631,'lng',-87.802171),
            jsonb_build_object('name','Skokie business center','lat',42.032486,'lng',-87.748985),
            jsonb_build_object('name','Morton Grove facility','lat',42.039991,'lng',-87.782018),
            jsonb_build_object('name','Des Plaines warehouse','lat',42.033511,'lng',-87.883694),
            jsonb_build_object('name','Rosemont office tower','lat',41.989075,'lng',-87.872016),
            jsonb_build_object('name','Norwood Park service site','lat',41.985462,'lng',-87.789804),
            jsonb_build_object('name','Jefferson Park retail site','lat',41.970442,'lng',-87.760695),
            jsonb_build_object('name','Portage Park apartment building','lat',41.956705,'lng',-87.753918),
            jsonb_build_object('name','Belmont Cragin customer building','lat',41.928311,'lng',-87.765071),
            jsonb_build_object('name','Logan Square storefront','lat',41.929047,'lng',-87.707920),
            jsonb_build_object('name','Avondale mixed-use building','lat',41.939469,'lng',-87.707389),
            jsonb_build_object('name','Humboldt Park community building','lat',41.899730,'lng',-87.720086),
            jsonb_build_object('name','West Town office building','lat',41.891846,'lng',-87.674241),
            jsonb_build_object('name','West Loop service building','lat',41.884339,'lng',-87.666617),
            jsonb_build_object('name','Oak Park customer building','lat',41.888346,'lng',-87.794418),
            jsonb_build_object('name','Forest Park commercial site','lat',41.879112,'lng',-87.811269),
            jsonb_build_object('name','Cicero municipal building','lat',41.845178,'lng',-87.753820),
            jsonb_build_object('name','Berwyn apartment building','lat',41.850459,'lng',-87.793908),
            jsonb_build_object('name','Little Village retail building','lat',41.845642,'lng',-87.709486),
            jsonb_build_object('name','Pilsen industrial office','lat',41.856719,'lng',-87.665732),
            jsonb_build_object('name','McKinley Park facility','lat',41.831896,'lng',-87.672711),
            jsonb_build_object('name','Brighton Park warehouse','lat',41.818928,'lng',-87.699089),
            jsonb_build_object('name','Gage Park customer building','lat',41.793898,'lng',-87.696664),
            jsonb_build_object('name','Chicago Lawn apartment building','lat',41.775906,'lng',-87.698029),
            jsonb_build_object('name','Ashburn commercial building','lat',41.747578,'lng',-87.707352),
            jsonb_build_object('name','Beverly clinic building','lat',41.720561,'lng',-87.677225),
            jsonb_build_object('name','Garfield Ridge service building','lat',41.793323,'lng',-87.770238),
            jsonb_build_object('name','Bridgeport customer building','lat',41.838649,'lng',-87.652964),
            jsonb_build_object('name','Back of the Yards facility','lat',41.807405,'lng',-87.665319),
            jsonb_build_object('name','Bronzeville office building','lat',41.823719,'lng',-87.625308),
            jsonb_build_object('name','Kenwood apartment building','lat',41.809339,'lng',-87.599515),
            jsonb_build_object('name','Hyde Park campus building','lat',41.790258,'lng',-87.599563),
            jsonb_build_object('name','South Shore inland building','lat',41.763395,'lng',-87.587942),
            jsonb_build_object('name','Woodlawn customer building','lat',41.780046,'lng',-87.596434),
            jsonb_build_object('name','Englewood community building','lat',41.779557,'lng',-87.644738)
        ] AS task_sites
),
tech_ranked AS (
    SELECT
        t.id,
        row_number() OVER (ORDER BY t.updated_at, t.id) AS rn
    FROM technicians t
    CROSS JOIN params p
    WHERE t.tenant_id = p.tenant_id
      AND t.status = 'active'
),
tech_coords AS (
    SELECT
        id,
        site AS anchor,
        (site->>'lat')::numeric AS lat,
        (site->>'lng')::numeric AS lng
    FROM tech_ranked r
    CROSS JOIN params p
    CROSS JOIN LATERAL (
        SELECT p.tech_sites[1 + ((r.rn + p.run_offset - 1) % array_length(p.tech_sites, 1))] AS site
    ) s
),
updated_technicians AS (
    UPDATE technicians t
    SET
        location = jsonb_build_object(
            'lat', c.lat,
            'lng', c.lng,
            'latitude', c.lat,
            'longitude', c.lng,
            'address', concat(c.anchor->>'name', ' service area, Chicago, IL'),
            'simulated', true,
            'updatedAt', to_char(now() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
        ),
        updated_at = now()
    FROM tech_coords c
    WHERE t.id = c.id
      AND c.lat BETWEEN 41.70 AND 42.08
      AND c.lng BETWEEN -87.90 AND -87.58
      AND '$TasksOnly' <> 'True'
    RETURNING t.id
),
task_ranked AS (
    SELECT
        ti.id,
        row_number() OVER (ORDER BY ti.priority DESC NULLS LAST, ti.updated_at, ti.id) AS rn
    FROM task_instances ti
    CROSS JOIN params p
    WHERE ti.tenant_id = p.tenant_id
      AND coalesce(ti.status, '') NOT IN ('completed', 'cancelled')
),
task_coords AS (
    SELECT
        id,
        site AS anchor,
        (site->>'lat')::numeric AS lat,
        (site->>'lng')::numeric AS lng
    FROM task_ranked r
    CROSS JOIN params p
    CROSS JOIN LATERAL (
        SELECT p.task_sites[1 + ((r.rn + p.run_offset - 1) % array_length(p.task_sites, 1))] AS site
    ) s
),
updated_tasks AS (
    UPDATE task_instances ti
    SET
        location = jsonb_build_object(
            'lat', c.lat,
            'lng', c.lng,
            'latitude', c.lat,
            'longitude', c.lng,
            'address', concat(c.anchor->>'name', ' job site, Chicago, IL'),
            'simulated', true,
            'updatedAt', to_char(now() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
        ),
        input_data = jsonb_set(
            coalesce(ti.input_data, '{}'::jsonb),
            '{location}',
            jsonb_build_object(
                'lat', c.lat,
                'lng', c.lng,
                'latitude', c.lat,
                'longitude', c.lng,
                'address', concat(c.anchor->>'name', ' job site, Chicago, IL'),
                'simulated', true,
                'updatedAt', to_char(now() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')
            ),
            true
        ),
        updated_at = now()
    FROM task_coords c
    WHERE ti.id = c.id
      AND c.lat BETWEEN 41.70 AND 42.08
      AND c.lng BETWEEN -87.90 AND -87.58
      AND '$TechniciansOnly' <> 'True'
    RETURNING ti.id
)
SELECT
    (SELECT count(*) FROM updated_technicians) AS technicians_updated,
    (SELECT count(*) FROM updated_tasks) AS tasks_updated,
    now() AS updated_at;
"@

$iteration = 0
do {
    $iteration++
    Write-Host "[$(Get-Date -Format 'HH:mm:ss')] Updating simulated technician/task locations..."
    $sql | docker exec -i $Container psql -U $User -d $Database -v ON_ERROR_STOP=1
    if ($Iterations -gt 0 -and $iteration -ge $Iterations) {
        break
    }
    Start-Sleep -Seconds $IntervalSeconds
} while ($true)
