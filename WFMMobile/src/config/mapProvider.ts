import type { StyleSpecification } from '@maplibre/maplibre-react-native';

export type MapProvider = 'osm' | 'arcgis' | 'custom' | 'bing' | 'google';
export type ArcgisMobileObjectIcon =
    | 'pin'
    | 'circle'
    | 'square'
    | 'building'
    | 'manhole'
    | 'pole'
    | 'cabinet'
    | 'cable'
    | 'node'
    | 'location';

type RasterStyleOptions = {
    sourceId: string;
    layerId: string;
    tiles: string[];
    attribution?: string;
};

export type ArcgisMobileFeatureLayerConfig = {
    layerId: number;
    sourceId: string;
    layerPrefix: string;
    icon: ArcgisMobileObjectIcon;
    color: string;
    outlineColor: string;
    pointRadius: number;
    lineWidth: number;
    opacity: number;
    maxFeatures: number;
    minZoom: number;
    maxZoom: number;
};

export type ArcgisMobileFeatureOverlayConfig = {
    refreshDelayMs: number;
    layers: ArcgisMobileFeatureLayerConfig[];
};

const DEFAULT_ARCGIS_BASEMAP_TILE_URL =
    'https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}';

const ARCGIS_BASEMAP_MAX_ZOOM = Number(process.env.EXPO_PUBLIC_ARCGIS_BASEMAP_MAXZOOM || 18);
const ARCGIS_OVERLAY_MIN_ZOOM = Number(process.env.EXPO_PUBLIC_ARCGIS_OVERLAY_MINZOOM || 13);
const ARCGIS_OVERLAY_MAX_ZOOM = Number(process.env.EXPO_PUBLIC_ARCGIS_OVERLAY_MAXZOOM || ARCGIS_BASEMAP_MAX_ZOOM || 18);
const ARCGIS_DISABLE_TILE_CACHE = process.env.EXPO_PUBLIC_ARCGIS_DISABLE_TILE_CACHE !== 'false';
const ARCGIS_SHOW_MAPSERVER_OVERLAY = process.env.EXPO_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY === 'true';
const ARCGIS_FEATURE_OBJECTS = process.env.EXPO_PUBLIC_ARCGIS_FEATURE_OBJECTS !== 'false';

const ARCGIS_BASEMAP_SOURCE = {
    type: 'raster' as const,
    tiles: [process.env.EXPO_PUBLIC_ARCGIS_BASEMAP_TILE_URL || DEFAULT_ARCGIS_BASEMAP_TILE_URL],
    tileSize: 256,
    maxzoom: Number.isFinite(ARCGIS_BASEMAP_MAX_ZOOM) ? ARCGIS_BASEMAP_MAX_ZOOM : 18,
    attribution: 'Esri',
};

function trimTrailingSlash(value: string) {
    return value.replace(/\/+$/, '');
}

function readNumber(value: string | undefined, fallback: number) {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : fallback;
}

function parseLayerIds(value?: string) {
    if (!value) return [];

    const normalized = value.includes(':') ? value.slice(value.indexOf(':') + 1) : value;
    return normalized
        .split(',')
        .map((entry) => Number(entry.trim()))
        .filter((entry) => Number.isInteger(entry) && entry >= 0);
}

function normalizeArcgisObjectIcon(value?: string): ArcgisMobileObjectIcon | null {
    const normalized = value?.trim().toLowerCase();

    if (
        normalized === 'pin' ||
        normalized === 'circle' ||
        normalized === 'square' ||
        normalized === 'building' ||
        normalized === 'manhole' ||
        normalized === 'pole' ||
        normalized === 'cabinet' ||
        normalized === 'cable' ||
        normalized === 'node' ||
        normalized === 'location'
    ) {
        return normalized;
    }

    return null;
}

function parseArcgisObjectLayerStyles(value?: string) {
    const styles = new Map<number, Partial<ArcgisMobileFeatureLayerConfig>>();
    if (!value) return styles;

    value.split(';').forEach((entry) => {
        const [layerIdText, iconText, color, outlineColor, pointRadiusText, lineWidthText] = entry
            .split(':')
            .map((part) => part.trim());
        const layerId = Number(layerIdText);

        if (!Number.isInteger(layerId) || layerId < 0) return;

        const icon = normalizeArcgisObjectIcon(iconText);
        const pointRadius = Number(pointRadiusText);
        const lineWidth = Number(lineWidthText);
        const layerStyle: Partial<ArcgisMobileFeatureLayerConfig> = {};

        if (icon) layerStyle.icon = icon;
        if (color) layerStyle.color = color;
        if (outlineColor) layerStyle.outlineColor = outlineColor;
        if (Number.isFinite(pointRadius)) layerStyle.pointRadius = pointRadius;
        if (Number.isFinite(lineWidth)) layerStyle.lineWidth = lineWidth;

        styles.set(layerId, layerStyle);
    });

    return styles;
}

function getFeatureServerUrl() {
    const explicitFeatureServerUrl = process.env.EXPO_PUBLIC_ARCGIS_FEATURESERVER_URL;
    if (explicitFeatureServerUrl) return trimTrailingSlash(explicitFeatureServerUrl);

    const mapServerUrl = process.env.EXPO_PUBLIC_ARCGIS_MAPSERVER_URL;
    if (!mapServerUrl) return '';

    return trimTrailingSlash(mapServerUrl).replace(/\/MapServer$/i, '/FeatureServer');
}

function getDefaultArcgisObjectStyle(layerId: number) {
    switch (layerId) {
        case 0:
        case 4:
        case 6:
        case 8:
        case 16:
        case 18:
        case 25:
            return { icon: 'cable' as const, color: '#0f766e', lineWidth: 3, pointRadius: 5 };
        case 1:
        case 5:
        case 7:
        case 17:
            return { icon: 'node' as const, color: '#0891b2', pointRadius: 6 };
        case 9:
            return { icon: 'pole' as const, color: '#92400e', pointRadius: 6 };
        case 10:
        case 11:
            return { icon: 'building' as const, color: '#facc15', outlineColor: '#111827', pointRadius: 7 };
        case 12:
            return { icon: 'cabinet' as const, color: '#2563eb', pointRadius: 6 };
        case 15:
            return { icon: 'manhole' as const, color: '#64748b', pointRadius: 7 };
        case 29:
            return { icon: 'location' as const, color: '#f97316', pointRadius: 6 };
        default:
            return {};
    }
}

function rasterStyle({ sourceId, layerId, tiles, attribution }: RasterStyleOptions): StyleSpecification {
    return {
        version: 8,
        sources: {
            [sourceId]: {
                type: 'raster',
                tiles,
                tileSize: 256,
                attribution,
            },
        },
        layers: [{ id: layerId, type: 'raster', source: sourceId }],
    } as StyleSpecification;
}

export function getMobileArcgisFeatureOverlayConfig(): ArcgisMobileFeatureOverlayConfig | null {
    const provider = getConfiguredMapProvider();
    if (provider !== 'arcgis' || !process.env.EXPO_PUBLIC_ARCGIS_MAPSERVER_URL || !ARCGIS_FEATURE_OBJECTS) {
        return null;
    }

    const configuredLayerIds = parseLayerIds(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_LAYERS);
    const layerIds = configuredLayerIds.length > 0
        ? configuredLayerIds
        : parseLayerIds(process.env.EXPO_PUBLIC_ARCGIS_LAYERS);

    if (layerIds.length === 0) return null;

    const defaultColor = process.env.EXPO_PUBLIC_ARCGIS_OBJECT_COLOR || '#0f766e';
    const defaultOutlineColor = process.env.EXPO_PUBLIC_ARCGIS_OBJECT_OUTLINE_COLOR || '#ffffff';
    const defaultIcon = normalizeArcgisObjectIcon(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_ICON) || 'pin';
    const defaultPointRadius = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_POINT_RADIUS, 6);
    const defaultLineWidth = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_LINE_WIDTH, 3);
    const defaultOpacity = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_OPACITY, 0.9);
    const defaultMaxFeatures = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_MAX_FEATURES, 120);
    const defaultMinZoom = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_MINZOOM, 16.5);
    const defaultMaxZoom = readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_MAXZOOM, 18);
    const configuredStyles = parseArcgisObjectLayerStyles(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_LAYER_STYLES);

    return {
        refreshDelayMs: readNumber(process.env.EXPO_PUBLIC_ARCGIS_OBJECT_REFRESH_DELAY_MS, 900),
        layers: Array.from(new Set(layerIds)).map((layerId) => {
            const style = {
                ...getDefaultArcgisObjectStyle(layerId),
                ...configuredStyles.get(layerId),
            };
            return {
                layerId,
                sourceId: `mobile-arcgis-feature-layer-${layerId}`,
                layerPrefix: `mobile-arcgis-feature-layer-${layerId}`,
                icon: style.icon || defaultIcon,
                color: style.color || defaultColor,
                outlineColor: style.outlineColor || defaultOutlineColor,
                pointRadius: style.pointRadius || defaultPointRadius,
                lineWidth: style.lineWidth || defaultLineWidth,
                opacity: defaultOpacity,
                maxFeatures: defaultMaxFeatures,
                minZoom: defaultMinZoom,
                maxZoom: defaultMaxZoom,
            };
        }),
    };
}

export function buildMobileArcgisFeatureQueryUrl({
    layerId,
    west,
    south,
    east,
    north,
    maxFeatures,
}: {
    layerId: number;
    west: number;
    south: number;
    east: number;
    north: number;
    maxFeatures: number;
}) {
    const featureServerUrl = getFeatureServerUrl();
    if (!featureServerUrl) return null;

    const params = new URLSearchParams({
        where: '1=1',
        outFields: '*',
        returnGeometry: 'true',
        geometry: `${west},${south},${east},${north}`,
        geometryType: 'esriGeometryEnvelope',
        inSR: '4326',
        outSR: '4326',
        spatialRel: 'esriSpatialRelIntersects',
        f: 'geojson',
        resultRecordCount: String(Math.max(1, Math.min(maxFeatures, 2000))),
    });

    return `${featureServerUrl}/${layerId}/query?${params.toString()}`;
}

function arcgisExportTileUrl(mapServerUrl: string) {
    const baseUrl = trimTrailingSlash(mapServerUrl);
    const layers = process.env.EXPO_PUBLIC_ARCGIS_LAYERS;
    const layerParam = layers ? `&layers=${encodeURIComponent(layers)}` : '';
    const cacheParam = ARCGIS_DISABLE_TILE_CACHE ? `&_ts=${Date.now()}` : '';

    return `${baseUrl}/export?bbox={bbox-epsg-3857}&bboxSR=3857&imageSR=3857&size=256,256&format=png32&transparent=true${layerParam}${cacheParam}&f=image`;
}

function arcgisOverlayStyle(mapServerUrl: string): StyleSpecification {
    const sources: StyleSpecification['sources'] = {
        'arcgis-basemap': ARCGIS_BASEMAP_SOURCE,
    };
    const layers: StyleSpecification['layers'] = [
        { id: 'arcgis-basemap', type: 'raster', source: 'arcgis-basemap' },
    ];

    if (!ARCGIS_SHOW_MAPSERVER_OVERLAY) {
        return {
            version: 8,
            sources,
            layers,
        } as StyleSpecification;
    }

    sources['arcgis-mapserver'] = {
        type: 'raster',
        tiles: [arcgisExportTileUrl(mapServerUrl)],
        tileSize: 256,
        minzoom: Number.isFinite(ARCGIS_OVERLAY_MIN_ZOOM) ? ARCGIS_OVERLAY_MIN_ZOOM : 13,
        maxzoom: Number.isFinite(ARCGIS_OVERLAY_MAX_ZOOM) ? ARCGIS_OVERLAY_MAX_ZOOM : 18,
        attribution: 'ArcGIS',
    };
    layers.push({
        id: 'arcgis-mapserver-raster',
        type: 'raster',
        source: 'arcgis-mapserver',
        minzoom: Number.isFinite(ARCGIS_OVERLAY_MIN_ZOOM) ? ARCGIS_OVERLAY_MIN_ZOOM : 13,
        maxzoom: Number.isFinite(ARCGIS_OVERLAY_MAX_ZOOM) ? ARCGIS_OVERLAY_MAX_ZOOM : 18,
    });

    return {
        version: 8,
        sources,
        layers,
    } as StyleSpecification;
}

export function getConfiguredMapProvider(): MapProvider {
    const provider = (process.env.EXPO_PUBLIC_MAP_PROVIDER || 'osm').toLowerCase();

    if (provider === 'arcgis' || provider === 'custom' || provider === 'bing' || provider === 'google') {
        return provider;
    }

    return 'osm';
}

export function getMobileMapStyles() {
    const provider = getConfiguredMapProvider();
    const arcgisMapServerUrl = process.env.EXPO_PUBLIC_ARCGIS_MAPSERVER_URL;

    if (provider === 'arcgis' && arcgisMapServerUrl) {
        return {
            streets: {
                label: 'ArcGIS',
                style: arcgisOverlayStyle(arcgisMapServerUrl),
            },
        };
    }

    const customTileUrl = process.env.EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL;
    if ((provider === 'custom' || provider === 'bing' || provider === 'google') && customTileUrl) {
        return {
            streets: {
                label: getMapProviderLabel(),
                style: rasterStyle({
                    sourceId: `${provider}-raster`,
                    layerId: `${provider}-raster-layer`,
                    tiles: [customTileUrl],
                    attribution: process.env.EXPO_PUBLIC_CUSTOM_RASTER_ATTRIBUTION || getMapProviderLabel(),
                }),
            },
        };
    }

    return {
        streets: {
            label: 'Streets',
            style: rasterStyle({
                sourceId: 'osm',
                layerId: 'osm-base',
                tiles: ['https://tile.openstreetmap.org/{z}/{x}/{y}.png'],
                attribution: 'OpenStreetMap contributors',
            }),
        },
        humanitarian: {
            label: 'Humanitarian',
            style: rasterStyle({
                sourceId: 'hot',
                layerId: 'hot-base',
                tiles: ['https://a.tile.openstreetmap.fr/hot/{z}/{x}/{y}.png'],
                attribution: 'OpenStreetMap contributors, HOT',
            }),
        },
        topo: {
            label: 'Topo',
            style: rasterStyle({
                sourceId: 'opentopo',
                layerId: 'topo-base',
                tiles: ['https://a.tile.opentopomap.org/{z}/{x}/{y}.png'],
                attribution: 'OpenTopoMap contributors',
            }),
        },
    };
}

function getMapProviderLabel() {
    const provider = getConfiguredMapProvider();

    if (provider === 'custom' && process.env.EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL) {
        return process.env.EXPO_PUBLIC_CUSTOM_RASTER_ATTRIBUTION || 'Custom Map';
    }

    if ((provider === 'bing' || provider === 'google') && process.env.EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL) {
        return provider === 'bing' ? 'Bing' : 'Google';
    }

    return 'OSM';
}
