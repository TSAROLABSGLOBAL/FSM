import { NextRequest } from "next/server";

const FORWARDED_PARAMS = [
  "geometry",
  "geometryType",
  "sr",
  "mapExtent",
  "imageDisplay",
  "tolerance",
  "returnGeometry",
  "layers",
  "layerDefs",
  "time",
  "dynamicLayers",
  "f",
];

function trimTrailingSlash(value: string) {
  return value.replace(/\/+$/, "");
}

export async function GET(request: NextRequest) {
  const mapServerUrl = process.env.ARCGIS_MAPSERVER_URL || process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;

  if (!mapServerUrl) {
    return Response.json({ error: "ArcGIS MapServer URL is not configured" }, { status: 500 });
  }

  const inboundParams = request.nextUrl.searchParams;
  const upstreamParams = new URLSearchParams();

  for (const key of FORWARDED_PARAMS) {
    const value = inboundParams.get(key);
    if (value) {
      upstreamParams.set(key, value);
    }
  }

  upstreamParams.set("f", inboundParams.get("f") || "json");
  if (!upstreamParams.has("returnGeometry")) {
    upstreamParams.set("returnGeometry", "false");
  }

  const upstreamUrl = `${trimTrailingSlash(mapServerUrl)}/identify?${upstreamParams.toString()}`;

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
        error: "ArcGIS identify request failed",
        detail: error instanceof Error ? error.message : String(error),
      },
      { status: 502 },
    );
  }
}
