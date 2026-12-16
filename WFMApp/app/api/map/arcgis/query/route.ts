const FORWARDED_PARAMS = [
  "where",
  "outFields",
  "returnGeometry",
  "geometry",
  "geometryType",
  "inSR",
  "outSR",
  "spatialRel",
  "f",
  "resultRecordCount",
  "orderByFields",
];

function trimTrailingSlash(value: string) {
  return value.replace(/\/+$/, "");
}

function getFeatureServerUrl() {
  const explicitFeatureServerUrl = process.env.ARCGIS_FEATURESERVER_URL || process.env.NEXT_PUBLIC_ARCGIS_FEATURESERVER_URL;
  if (explicitFeatureServerUrl) return trimTrailingSlash(explicitFeatureServerUrl);

  const mapServerUrl = process.env.ARCGIS_MAPSERVER_URL || process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;
  if (!mapServerUrl) return "";

  return trimTrailingSlash(mapServerUrl).replace(/\/MapServer$/i, "/FeatureServer");
}

function readNumber(value: string | null, fallback: number) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : fallback;
}

export async function GET(request: Request) {
  const featureServerUrl = getFeatureServerUrl();
  if (!featureServerUrl) {
    return Response.json({ error: "ArcGIS FeatureServer URL is not configured" }, { status: 500 });
  }

  const url = new URL(request.url);
  const layerId = readNumber(url.searchParams.get("layerId"), -1);
  if (!Number.isInteger(layerId) || layerId < 0) {
    return Response.json({ error: "A valid ArcGIS layerId is required" }, { status: 400 });
  }

  const west = readNumber(url.searchParams.get("west"), Number.NaN);
  const south = readNumber(url.searchParams.get("south"), Number.NaN);
  const east = readNumber(url.searchParams.get("east"), Number.NaN);
  const north = readNumber(url.searchParams.get("north"), Number.NaN);
  const hasBounds = [west, south, east, north].every(Number.isFinite);

  const upstreamParams = new URLSearchParams({
    where: "1=1",
    outFields: "*",
    returnGeometry: "true",
    geometryType: "esriGeometryEnvelope",
    inSR: "4326",
    outSR: "4326",
    spatialRel: "esriSpatialRelIntersects",
    f: "geojson",
    resultRecordCount: String(Math.max(1, Math.min(readNumber(url.searchParams.get("maxFeatures"), 500), 2000))),
  });

  if (hasBounds) {
    upstreamParams.set("geometry", `${west},${south},${east},${north}`);
  }

  FORWARDED_PARAMS.forEach((paramName) => {
    const value = url.searchParams.get(paramName);
    if (value !== null) upstreamParams.set(paramName, value);
  });

  const upstreamUrl = `${featureServerUrl}/${layerId}/query?${upstreamParams.toString()}`;

  try {
    const upstreamResponse = await fetch(upstreamUrl, { cache: "no-store" });
    const contentType = upstreamResponse.headers.get("content-type") || "application/json";
    const body = await upstreamResponse.text();

    return new Response(body, {
      status: upstreamResponse.status,
      headers: {
        "content-type": contentType,
        "cache-control": "no-store",
      },
    });
  } catch (error) {
    return Response.json(
      {
        error: "ArcGIS feature query failed",
        detail: error instanceof Error ? error.message : String(error),
      },
      { status: 502 },
    );
  }
}
