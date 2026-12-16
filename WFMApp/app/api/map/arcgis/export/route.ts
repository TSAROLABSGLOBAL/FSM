import { NextRequest } from "next/server";

const FORWARDED_PARAMS = [
  "bbox",
  "bboxSR",
  "imageSR",
  "size",
  "format",
  "transparent",
  "layers",
  "f",
  "dpi",
  "layerDefs",
  "time",
  "dynamicLayers",
  "_ts",
];

function trimTrailingSlash(value: string) {
  return value.replace(/\/+$/, "");
}

export async function GET(request: NextRequest) {
  const mapServerUrl = process.env.ARCGIS_MAPSERVER_URL || process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;

  if (!mapServerUrl) {
    return new Response("ArcGIS MapServer URL is not configured", { status: 500 });
  }

  const inboundParams = request.nextUrl.searchParams;
  const upstreamParams = new URLSearchParams();

  for (const key of FORWARDED_PARAMS) {
    const value = inboundParams.get(key);
    if (value) {
      upstreamParams.set(key, value);
    }
  }

  upstreamParams.set("f", inboundParams.get("f") || "image");

  if (!upstreamParams.has("format")) {
    upstreamParams.set("format", "png32");
  }

  if (!upstreamParams.has("transparent")) {
    upstreamParams.set("transparent", "true");
  }

  const upstreamUrl = `${trimTrailingSlash(mapServerUrl)}/export?${upstreamParams.toString()}`;

  try {
    const upstreamResponse = await fetch(upstreamUrl, { cache: "no-store" });
    const body = await upstreamResponse.arrayBuffer();

    return new Response(body, {
      status: upstreamResponse.status,
      headers: {
        "content-type": upstreamResponse.headers.get("content-type") || "image/png",
        "cache-control": "no-store, max-age=0",
      },
    });
  } catch (error) {
    return Response.json(
      {
        error: "ArcGIS export request failed",
        detail: error instanceof Error ? error.message : String(error),
      },
      { status: 502 },
    );
  }
}
