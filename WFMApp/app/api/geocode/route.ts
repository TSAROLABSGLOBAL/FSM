import { NextRequest, NextResponse } from "next/server";

/** Proxy Nominatim search (respect OSM usage policy: identify app via User-Agent). */
export async function POST(req: NextRequest) {
  try {
    const body = await req.json().catch(() => ({}));
    const q = typeof body.q === "string" ? body.q.trim() : "";
    if (!q || q.length < 3) {
      return NextResponse.json({ error: "Query too short" }, { status: 400 });
    }
    const url = new URL("https://nominatim.openstreetmap.org/search");
    url.searchParams.set("format", "json");
    url.searchParams.set("limit", "1");
    url.searchParams.set("q", q);

    const res = await fetch(url.toString(), {
      headers: {
        Accept: "application/json",
        "User-Agent": "wfmUnified-scheduling/1.0 (dispatcher geocode; contact: support@example.com)",
      },
      next: { revalidate: 0 },
    });
    if (!res.ok) {
      return NextResponse.json({ error: "Geocoding failed" }, { status: 502 });
    }
    const data = (await res.json()) as { lat?: string; lon?: string; display_name?: string }[];
    const first = data[0];
    if (!first?.lat || !first?.lon) {
      return NextResponse.json({ error: "No results" }, { status: 404 });
    }
    return NextResponse.json({
      lat: parseFloat(first.lat),
      lon: parseFloat(first.lon),
      label: first.display_name ?? q,
    });
  } catch {
    return NextResponse.json({ error: "Bad request" }, { status: 400 });
  }
}
