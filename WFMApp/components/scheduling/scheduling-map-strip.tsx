"use client";

import React, { useMemo, useState } from "react";
import { Button } from "@/components/ui/button";
import { MapPin } from "lucide-react";
import type { SuggestionResponse } from "@/lib/scheduling-service";
import { cn } from "@/lib/utils";

type Props = {
  jobLat: number;
  jobLon: number;
  suggestions: SuggestionResponse[];
  /** Technician id -> { lat, lon } from listTechnicians when available */
  techLocations?: Record<string, { lat: number; lon: number }>;
  className?: string;
  defaultOpen?: boolean;
};

/** OSM embed bbox around center with ~15km span */
function bboxForPoints(
  points: { lat: number; lon: number }[]
): [number, number, number, number] | null {
  if (points.length === 0) return null;
  let minLon = points[0].lon;
  let minLat = points[0].lat;
  let maxLon = points[0].lon;
  let maxLat = points[0].lat;
  for (const p of points) {
    minLon = Math.min(minLon, p.lon);
    maxLon = Math.max(maxLon, p.lon);
    minLat = Math.min(minLat, p.lat);
    maxLat = Math.max(maxLat, p.lat);
  }
  const pad = 0.02;
  return [minLon - pad, minLat - pad, maxLon + pad, maxLat + pad];
}

export function SchedulingMapStrip({
  jobLat,
  jobLon,
  suggestions,
  techLocations = {},
  className,
  defaultOpen = false,
}: Props) {
  const [open, setOpen] = useState(defaultOpen);

  const embedUrl = useMemo(() => {
    const pts = [{ lat: jobLat, lon: jobLon }];
    for (const s of suggestions) {
      const loc = techLocations[s.technicianId];
      if (loc) pts.push(loc);
    }
    const bb = bboxForPoints(pts);
    if (!bb) return null;
    const [left, bottom, right, top] = bb;
    // OSM embed: bbox = minLon,minLat,maxLon,maxLat
    return `https://www.openstreetmap.org/export/embed.html?bbox=${left}%2C${bottom}%2C${right}%2C${top}&layer=mapnik&marker=${jobLat}%2C${jobLon}`;
  }, [jobLat, jobLon, suggestions, techLocations]);

  return (
    <div className={cn("rounded-lg border bg-muted/20", className)}>
      <Button
        type="button"
        variant="ghost"
        className="w-full justify-between px-4 py-3 h-auto rounded-none"
        onClick={() => setOpen((o) => !o)}
      >
        <span className="flex items-center gap-2 font-medium">
          <MapPin className="w-4 h-4" />
          Map
        </span>
        <span className="text-xs text-muted-foreground">{open ? "Hide" : "Show"}</span>
      </Button>
      {open && embedUrl && (
        <div className="px-3 pb-3">
          <p className="text-xs text-muted-foreground mb-2">
            Job location (marker). Add technician coordinates from directory for full routing in a later release.
          </p>
          <iframe
            title="Job map"
            className="w-full h-[220px] rounded-md border bg-background"
            src={embedUrl}
            loading="lazy"
          />
        </div>
      )}
      {open && !embedUrl && (
        <p className="px-4 pb-3 text-sm text-muted-foreground">Unable to load map.</p>
      )}
    </div>
  );
}
