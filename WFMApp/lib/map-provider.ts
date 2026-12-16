import type { StyleSpecification } from "maplibre-gl";

export type MapProvider = "osm" | "arcgis" | "custom" | "bing" | "google";

type RasterStyleOptions = {
  sourceId: string;
  layerId: string;
  tiles: string[];
  attribution?: string;
};

const DEFAULT_ARCGIS_BASEMAP_TILE_URL =
  "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}";

const ARCGIS_BASEMAP_MAX_ZOOM = readNumber(process.env.NEXT_PUBLIC_ARCGIS_BASEMAP_MAXZOOM, 18);
const ARCGIS_MAP_MAX_ZOOM = readNumber(process.env.NEXT_PUBLIC_ARCGIS_MAP_MAXZOOM, 18);
const ARCGIS_OVERLAY_MIN_ZOOM = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OVERLAY_MINZOOM, 17.2);
const ARCGIS_OVERLAY_MAX_ZOOM = readNumber(
  process.env.NEXT_PUBLIC_ARCGIS_OVERLAY_MAXZOOM,
  ARCGIS_BASEMAP_MAX_ZOOM,
);
const ARCGIS_DISABLE_TILE_CACHE = process.env.NEXT_PUBLIC_ARCGIS_DISABLE_TILE_CACHE !== "false";

const ARCGIS_BASEMAP_SOURCE = {
  type: "raster" as const,
  tiles: [process.env.NEXT_PUBLIC_ARCGIS_BASEMAP_TILE_URL || DEFAULT_ARCGIS_BASEMAP_TILE_URL],
  tileSize: 256,
  maxzoom: ARCGIS_BASEMAP_MAX_ZOOM,
  attribution: "Esri",
};

export type ArcgisDynamicOverlayConfig = {
  sourceId: string;
  layerId: string;
  maxImageSize: number;
  opacity: number;
};

type ArcgisDynamicExportRequest = {
  west: number;
  south: number;
  east: number;
  north: number;
  width: number;
  height: number;
  tolerance?: number;
};

export type ArcgisIdentifyConfig = {
  tolerance: number;
};

export type ArcgisFeatureOverlayLayerConfig = {
  layerId: number;
  sourceId: string;
  layerPrefix: string;
  label: string;
  color: string;
  outlineColor: string;
  icon: ArcgisObjectIcon;
  pointSize: number;
  lineWidth: number;
  opacity: number;
  maxFeatures: number;
  minZoom: number;
  maxZoom: number;
};

export type ArcgisObjectIcon =
  | "pin"
  | "circle"
  | "square"
  | "building"
  | "manhole"
  | "pole"
  | "cabinet"
  | "cable"
  | "node"
  | "location";

export type ArcgisFeatureOverlayConfig = {
  refreshDelayMs: number;
  queryBatchSize: number;
  layers: ArcgisFeatureOverlayLayerConfig[];
};

type ArcgisIdentifyRequest = {
  lng: number;
  lat: number;
  west: number;
  south: number;
  east: number;
  north: number;
  width: number;
  height: number;
  tolerance?: number;
};

type ArcgisFeatureQueryRequest = {
  layerId: number;
  west: number;
  south: number;
  east: number;
  north: number;
  maxFeatures: number;
};

function trimTrailingSlash(value: string) {
  return value.replace(/\/+$/, "");
}

function readNumber(value: string | undefined, fallback: number) {
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : fallback;
}

function arcgisLayerListForIdentify(value?: string) {
  if (!value) return process.env.NEXT_PUBLIC_ARCGIS_IDENTIFY_LAYERS || "all";

  if (value.startsWith("show:")) {
    return `all:${value.slice("show:".length)}`;
  }

  return value;
}

function normalizeMapLibreTileTemplate(value: string) {
  return value.replace(/%7Bbbox-epsg-3857%7D/gi, "{bbox-epsg-3857}");
}

function parseLayerIds(value?: string) {
  if (!value) return [];

  const normalized = value.includes(":") ? value.slice(value.indexOf(":") + 1) : value;
  return normalized
    .split(",")
    .map((entry) => Number(entry.trim()))
    .filter((entry) => Number.isInteger(entry) && entry >= 0);
}

function parseArcgisObjectLayerStyles(value?: string) {
  const styles = new Map<number, Partial<ArcgisFeatureOverlayLayerConfig>>();
  if (!value) return styles;

  value.split(";").forEach((entry) => {
    const [layerIdValue, icon, color, outlineColor, pointSize, lineWidth] = entry
      .split(":")
      .map((part) => part.trim());
    const layerId = Number(layerIdValue);
    if (!Number.isInteger(layerId) || layerId < 0) return;

    styles.set(layerId, {
      icon: normalizeArcgisObjectIcon(icon),
      color: color || undefined,
      outlineColor: outlineColor || undefined,
      pointSize: pointSize ? readNumber(pointSize, 18) : undefined,
      lineWidth: lineWidth ? readNumber(lineWidth, 2) : undefined,
    });
  });

  return styles;
}

function normalizeArcgisObjectIcon(icon?: string): ArcgisObjectIcon | undefined {
  if (
    icon === "pin"
    || icon === "circle"
    || icon === "square"
    || icon === "building"
    || icon === "manhole"
    || icon === "pole"
    || icon === "cabinet"
    || icon === "cable"
    || icon === "node"
    || icon === "location"
  ) {
    return icon;
  }

  return undefined;
}

function getDefaultArcgisObjectStyle(layerId: number): Partial<ArcgisFeatureOverlayLayerConfig> {
  switch (layerId) {
    case 0:
    case 4:
    case 6:
    case 8:
    case 16:
    case 18:
    case 25:
      return { icon: "cable", color: "#0f766e", lineWidth: 3, pointSize: 16 };
    case 1:
    case 5:
    case 7:
    case 17:
      return { icon: "node", color: "#0891b2", pointSize: 18 };
    case 9:
      return { icon: "pole", color: "#92400e", pointSize: 18 };
    case 10:
    case 29:
      return { icon: "location", color: "#f97316", pointSize: 20 };
    case 11:
      return { icon: "building", color: "#7c3aed", lineWidth: 2, pointSize: 20 };
    case 12:
      return { icon: "cabinet", color: "#2563eb", pointSize: 18 };
    case 15:
      return { icon: "manhole", color: "#64748b", pointSize: 20 };
    default:
      return {};
  }
}

function buildArcgisMapServerTileUrl() {
  const mapServerUrl = process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;
  if (!mapServerUrl || process.env.NEXT_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY !== "true") {
    return null;
  }

  const proxyEnabled = process.env.NEXT_PUBLIC_ARCGIS_USE_PROXY !== "false";
  const exportBaseUrl = proxyEnabled ? "/api/map/arcgis/export" : `${trimTrailingSlash(mapServerUrl)}/export`;
  const params = new URLSearchParams({
    bbox: "{bbox-epsg-3857}",
    bboxSR: "3857",
    imageSR: "3857",
    size: "256,256",
    format: "png32",
    transparent: "true",
    f: "image",
  });
  const layers = process.env.NEXT_PUBLIC_ARCGIS_LAYERS;
  if (layers) {
    params.set("layers", layers);
  }
  if (ARCGIS_DISABLE_TILE_CACHE) {
    params.set("_ts", String(Date.now()));
  }

  return normalizeMapLibreTileTemplate(`${exportBaseUrl}?${params.toString()}`);
}

function rasterStyle({ sourceId, layerId, tiles, attribution }: RasterStyleOptions): StyleSpecification {
  return {
    version: 8,
    sources: {
      [sourceId]: {
        type: "raster",
        tiles,
        tileSize: 256,
        attribution,
      },
    },
    layers: [
      {
        id: layerId,
        type: "raster",
        source: sourceId,
      },
    ],
  } as StyleSpecification;
}

function arcgisBasemapStyle(): StyleSpecification {
  const arcgisMapServerTileUrl = buildArcgisMapServerTileUrl();
  const sources: StyleSpecification["sources"] = {
    "arcgis-basemap": ARCGIS_BASEMAP_SOURCE,
  };
  const layers: StyleSpecification["layers"] = [
    { id: "arcgis-basemap", type: "raster", source: "arcgis-basemap" },
  ];

  if (arcgisMapServerTileUrl) {
    sources["arcgis-mapserver-overlay"] = {
      type: "raster",
      tiles: [arcgisMapServerTileUrl],
      tileSize: 256,
      minzoom: ARCGIS_OVERLAY_MIN_ZOOM,
      maxzoom: ARCGIS_OVERLAY_MAX_ZOOM,
      attribution: "SunVizion ArcGIS",
    };
    layers.push({
      id: "arcgis-mapserver-overlay",
      type: "raster",
      source: "arcgis-mapserver-overlay",
      minzoom: ARCGIS_OVERLAY_MIN_ZOOM,
      maxzoom: ARCGIS_OVERLAY_MAX_ZOOM,
      paint: {
        "raster-opacity": readNumber(process.env.NEXT_PUBLIC_ARCGIS_OVERLAY_OPACITY, 0.9),
      },
    });
  }

  return {
    version: 8,
    sources,
    layers,
  } as StyleSpecification;
}

function toWebMercator(lng: number, lat: number) {
  const maxLatitude = 85.05112878;
  const clampedLat = Math.max(-maxLatitude, Math.min(maxLatitude, lat));
  const x = (lng * 20037508.34) / 180;
  const y = Math.log(Math.tan(((90 + clampedLat) * Math.PI) / 360)) / (Math.PI / 180);

  return {
    x,
    y: (y * 20037508.34) / 180,
  };
}

export function getConfiguredMapProvider(): MapProvider {
  const provider = (process.env.NEXT_PUBLIC_MAP_PROVIDER || "osm").toLowerCase();

  if (provider === "arcgis" || provider === "custom" || provider === "bing" || provider === "google") {
    return provider;
  }

  return "osm";
}

export function getWebMapStyle() {
  const provider = getConfiguredMapProvider();
  const arcgisMapServerUrl = process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;

  if (provider === "arcgis" && arcgisMapServerUrl) {
    return arcgisBasemapStyle();
  }

  const customTileUrl = process.env.NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL;
  if ((provider === "custom" || provider === "bing" || provider === "google") && customTileUrl) {
    return rasterStyle({
      sourceId: `${provider}-raster`,
      layerId: `${provider}-raster-layer`,
      tiles: [customTileUrl],
      attribution: process.env.NEXT_PUBLIC_CUSTOM_RASTER_ATTRIBUTION || getMapProviderLabel(),
    });
  }

  return "https://tiles.openfreemap.org/styles/liberty";
}

export function getWebArcgisDynamicOverlayConfig(): ArcgisDynamicOverlayConfig | null {
  const provider = getConfiguredMapProvider();

  if (provider !== "arcgis" || !process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL) {
    return null;
  }

  if (process.env.NEXT_PUBLIC_ARCGIS_DYNAMIC_IMAGE_OVERLAY !== "true") {
    return null;
  }

  return {
    sourceId: "arcgis-dynamic-overlay",
    layerId: "arcgis-dynamic-overlay-layer",
    maxImageSize: readNumber(process.env.NEXT_PUBLIC_ARCGIS_MAX_EXPORT_SIZE, 2048),
    opacity: readNumber(process.env.NEXT_PUBLIC_ARCGIS_OVERLAY_OPACITY, 0.9),
  };
}

export function getWebArcgisIdentifyConfig(): ArcgisIdentifyConfig | null {
  const provider = getConfiguredMapProvider();

  if (
    provider !== "arcgis"
    || !process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL
    || process.env.NEXT_PUBLIC_ARCGIS_ENABLE_IDENTIFY === "false"
  ) {
    return null;
  }

  return {
    tolerance: readNumber(process.env.NEXT_PUBLIC_ARCGIS_IDENTIFY_TOLERANCE, 8),
  };
}

export function getWebArcgisFeatureOverlayConfig(): ArcgisFeatureOverlayConfig | null {
  const provider = getConfiguredMapProvider();

  if (
    provider !== "arcgis"
    || !process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL
    || process.env.NEXT_PUBLIC_ARCGIS_FEATURE_OBJECTS === "false"
  ) {
    return null;
  }

  const configuredLayerIds =
    parseLayerIds(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_LAYERS)
    || [];
  const layerIds = configuredLayerIds.length > 0
    ? configuredLayerIds
    : parseLayerIds(process.env.NEXT_PUBLIC_ARCGIS_LAYERS);

  if (layerIds.length === 0) return null;

  const styles = parseArcgisObjectLayerStyles(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_LAYER_STYLES);
  const defaultColor = process.env.NEXT_PUBLIC_ARCGIS_OBJECT_COLOR || "#0f766e";
  const defaultOutlineColor = process.env.NEXT_PUBLIC_ARCGIS_OBJECT_OUTLINE_COLOR || "#ffffff";
  const defaultPointSize = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_POINT_SIZE, 18);
  const defaultLineWidth = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_LINE_WIDTH, 3);
  const defaultOpacity = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_OPACITY, 0.95);
  const defaultMaxFeatures = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_MAX_FEATURES, 500);
  const defaultMinZoom = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_MINZOOM, ARCGIS_OVERLAY_MIN_ZOOM);
  const defaultMaxZoom = readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_MAXZOOM, ARCGIS_OVERLAY_MAX_ZOOM);

  return {
    refreshDelayMs: readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_REFRESH_DELAY_MS, 350),
    queryBatchSize: Math.max(1, Math.round(readNumber(process.env.NEXT_PUBLIC_ARCGIS_OBJECT_QUERY_BATCH_SIZE, 4))),
    layers: Array.from(new Set(layerIds)).map((layerId) => {
      const defaultStyle = getDefaultArcgisObjectStyle(layerId);
      const style = styles.get(layerId) || {};
      return {
        layerId,
        sourceId: `arcgis-feature-layer-${layerId}`,
        layerPrefix: `arcgis-feature-layer-${layerId}`,
        label: `ArcGIS layer ${layerId}`,
        color: style.color || defaultStyle.color || defaultColor,
        outlineColor: style.outlineColor || defaultOutlineColor,
        icon: style.icon || defaultStyle.icon || "pin",
        pointSize: style.pointSize || defaultStyle.pointSize || defaultPointSize,
        lineWidth: style.lineWidth || defaultStyle.lineWidth || defaultLineWidth,
        opacity: style.opacity || defaultOpacity,
        maxFeatures: style.maxFeatures || defaultMaxFeatures,
        minZoom: style.minZoom || defaultMinZoom,
        maxZoom: style.maxZoom || defaultMaxZoom,
      };
    }),
  };
}

export function getWebMapMaxZoom() {
  const provider = getConfiguredMapProvider();

  if (provider === "arcgis") {
    return ARCGIS_MAP_MAX_ZOOM;
  }

  return readNumber(process.env.NEXT_PUBLIC_MAP_MAXZOOM, 22);
}

export function buildWebArcgisDynamicExportUrl({
  west,
  south,
  east,
  north,
  width,
  height,
}: ArcgisDynamicExportRequest) {
  const mapServerUrl = process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL;
  if (!mapServerUrl) return null;

  const southwest = toWebMercator(west, south);
  const northeast = toWebMercator(east, north);
  const params = new URLSearchParams({
    bbox: `${southwest.x},${southwest.y},${northeast.x},${northeast.y}`,
    bboxSR: "3857",
    imageSR: "3857",
    size: `${width},${height}`,
    format: "png32",
    transparent: "true",
    f: "image",
  });
  const layers = process.env.NEXT_PUBLIC_ARCGIS_LAYERS;
  if (layers) {
    params.set("layers", layers);
  }

  const proxyEnabled = process.env.NEXT_PUBLIC_ARCGIS_USE_PROXY !== "false";
  const exportBaseUrl = proxyEnabled ? "/api/map/arcgis/export" : `${trimTrailingSlash(mapServerUrl)}/export`;
  return `${exportBaseUrl}?${params.toString()}`;
}

export function buildWebArcgisIdentifyUrl({
  lng,
  lat,
  west,
  south,
  east,
  north,
  width,
  height,
  tolerance,
}: ArcgisIdentifyRequest) {
  if (!process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL) return null;

  const point = toWebMercator(lng, lat);
  const southwest = toWebMercator(west, south);
  const northeast = toWebMercator(east, north);
  const layers = arcgisLayerListForIdentify(
    process.env.NEXT_PUBLIC_ARCGIS_IDENTIFY_LAYERS || process.env.NEXT_PUBLIC_ARCGIS_LAYERS,
  );
  const params = new URLSearchParams({
    geometry: `${point.x},${point.y}`,
    geometryType: "esriGeometryPoint",
    sr: "3857",
    mapExtent: `${southwest.x},${southwest.y},${northeast.x},${northeast.y}`,
    imageDisplay: `${width},${height},96`,
    tolerance: String(tolerance ?? readNumber(process.env.NEXT_PUBLIC_ARCGIS_IDENTIFY_TOLERANCE, 8)),
    returnGeometry: "false",
    f: "json",
    layers,
  });

  return `/api/map/arcgis/identify?${params.toString()}`;
}

export function buildWebArcgisFeatureQueryUrl({
  layerId,
  west,
  south,
  east,
  north,
  maxFeatures,
}: ArcgisFeatureQueryRequest) {
  if (!process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL) return null;

  const params = new URLSearchParams({
    layerId: String(layerId),
    west: String(west),
    south: String(south),
    east: String(east),
    north: String(north),
    maxFeatures: String(maxFeatures),
  });

  return `/api/map/arcgis/query?${params.toString()}`;
}

export function getMapProviderLabel() {
  const provider = getConfiguredMapProvider();

  if (provider === "arcgis" && process.env.NEXT_PUBLIC_ARCGIS_MAPSERVER_URL) {
    return "ArcGIS";
  }

  if (provider === "custom" && process.env.NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL) {
    return process.env.NEXT_PUBLIC_CUSTOM_RASTER_ATTRIBUTION || "Custom Map";
  }

  if ((provider === "bing" || provider === "google") && process.env.NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL) {
    return provider === "bing" ? "Bing" : "Google";
  }

  return "OSM";
}
