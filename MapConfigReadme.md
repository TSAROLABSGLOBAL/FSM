# Map Configuration README

This project uses MapLibre in the FSM web app. The active map provider is controlled by environment variables, so provider changes should normally be done in `.env.local`, not by changing UI code.

## Files To Know

- `WFMApp/.env.local`
  Local runtime configuration. Change map provider values here for testing.

- `WFMMobile/.env.local`
  Mobile runtime configuration. Change mobile map provider values here for emulator/device testing.

- `WFMApp/.env.local.example`
  Template for other developers. Add shared/default examples here.

- `WFMMobile/.env.example`
  Mobile template for other developers.

- `WFMApp/lib/map-provider.ts`
  Central map provider configuration logic. It reads env variables and returns the MapLibre style/config.

- `WFMMobile/src/config/mapProvider.ts`
  Mobile map provider configuration logic. It reads `EXPO_PUBLIC_*` env variables and returns MapLibre Native styles.

- `WFMApp/app/dispatch-map/page.tsx`
  FSM Activity Map page. It uses `getWebMapStyle()` and `getWebMapMaxZoom()` from `map-provider.ts`.

- `WFMMobile/src/presentation/screens/technician/TaskMapScreen.tsx`
  Mobile technician task map screen. It uses `getMobileMapStyles()` from `WFMMobile/src/config/mapProvider.ts`.

After changing `.env.local`, restart the web app:

```powershell
cd D:\MyWork\GIS_FSM\GIS_FSM_App\wfmIntegrated\WFMApp
npx next dev -p 3000
```

If port `3000` is already in use, stop the old process first or use a different port.

For mobile changes, restart Expo/dev build:

```powershell
cd D:\MyWork\GIS_FSM\GIS_FSM_App\wfmIntegrated\WFMMobile
npm run android
```

## Default OSM / MapLibre / OpenStreetMap

Use this when no licensed map is configured. This is the safe default.

```env
NEXT_PUBLIC_MAP_PROVIDER=osm
EXPO_PUBLIC_MAP_PROVIDER=osm
```

When provider is `osm`, the app uses the default OpenFreeMap style:

```text
https://tiles.openfreemap.org/styles/liberty
```

No ArcGIS, Google, or Bing URL is required.

## Esri / ArcGIS

Use this when the ArcGIS server is reachable from the web app machine.

```env
NEXT_PUBLIC_MAP_PROVIDER=arcgis
NEXT_PUBLIC_ARCGIS_MAPSERVER_URL=http://192.168.108.156:6080/arcgis/rest/services/sunvizion/Inventory_Desktop_new/MapServer
```

For mobile:

```env
EXPO_PUBLIC_MAP_PROVIDER=arcgis
EXPO_PUBLIC_ARCGIS_MAPSERVER_URL=http://192.168.108.156:6080/arcgis/rest/services/sunvizion/Inventory_Desktop_new/MapServer
```

Optional Esri basemap:

```env
NEXT_PUBLIC_ARCGIS_BASEMAP_TILE_URL=https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}
NEXT_PUBLIC_ARCGIS_BASEMAP_MAXZOOM=18
NEXT_PUBLIC_ARCGIS_MAP_MAXZOOM=18
```

Mobile optional Esri basemap:

```env
EXPO_PUBLIC_ARCGIS_BASEMAP_TILE_URL=https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}
EXPO_PUBLIC_ARCGIS_BASEMAP_MAXZOOM=18
```

### ArcGIS Feature Objects

To show ArcGIS objects inside the FSM map window:

```env
NEXT_PUBLIC_ARCGIS_FEATURE_OBJECTS=true
NEXT_PUBLIC_ARCGIS_OBJECT_LAYERS=6,10,11,12,15,17,29
NEXT_PUBLIC_ARCGIS_OBJECT_MINZOOM=17.2
NEXT_PUBLIC_ARCGIS_OBJECT_MAXZOOM=18
NEXT_PUBLIC_ARCGIS_OBJECT_MAX_FEATURES=120
NEXT_PUBLIC_ARCGIS_OBJECT_QUERY_BATCH_SIZE=2
NEXT_PUBLIC_ARCGIS_OBJECT_REFRESH_DELAY_MS=1000
```

Layer styles use this format:

```text
layerId:icon:color:outlineColor:pointSize:lineWidth
```

Example:

```env
NEXT_PUBLIC_ARCGIS_OBJECT_LAYER_STYLES=6:cable:#0f766e:#ffffff:16:3;10:building:#facc15:#ffffff:22:2;11:building:#facc15:#ffffff:22:2;15:manhole:#64748b:#ffffff:20:2
```

Supported icons:

```text
pin, circle, square, building, manhole, pole, cabinet, cable, node, location
```

Current code also classifies ArcGIS features from returned attributes. For example, address-point/building data is shown with the `building` icon.

### ArcGIS Identify Popup

To allow click-to-view ArcGIS attributes:

```env
NEXT_PUBLIC_ARCGIS_IDENTIFY_LAYERS=all
NEXT_PUBLIC_ARCGIS_IDENTIFY_TOLERANCE=8
```

To disable identify:

```env
NEXT_PUBLIC_ARCGIS_ENABLE_IDENTIFY=false
```

### ArcGIS Raster Overlay

The raster MapServer overlay is optional. Keep it off when FeatureServer objects are enabled, because loading both can make the map slow.

```env
NEXT_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=false
EXPO_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=false
```

To enable it:

```env
NEXT_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=true
NEXT_PUBLIC_ARCGIS_OVERLAY_MINZOOM=17.2
NEXT_PUBLIC_ARCGIS_OVERLAY_MAXZOOM=18
NEXT_PUBLIC_ARCGIS_OVERLAY_OPACITY=0.9
```

For mobile, keep the MapServer raster overlay disabled unless it is specifically needed. Android MapLibre Native can become slow or hard to move when `MapServer/export` tiles timeout:

```env
EXPO_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=false
```

Mobile ArcGIS FeatureServer objects support the same per-layer object icon configuration. Use smaller point sizes than web because these render inside the native mobile map:

```env
EXPO_PUBLIC_ARCGIS_FEATURE_OBJECTS=true
EXPO_PUBLIC_ARCGIS_OBJECT_LAYERS=6,10,11,12,15,17,29
EXPO_PUBLIC_ARCGIS_OBJECT_LAYER_STYLES=6:cable:#0f766e:#ffffff:5:3;10:building:#facc15:#111827:7:2;11:building:#facc15:#111827:7:2;12:cabinet:#2563eb:#ffffff:6:2;15:manhole:#64748b:#ffffff:7:2;17:node:#0891b2:#ffffff:6:2;29:location:#f97316:#ffffff:6:2
```

To enable mobile ArcGIS raster overlay:

```env
EXPO_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=true
EXPO_PUBLIC_ARCGIS_LAYERS=show:10,29
EXPO_PUBLIC_ARCGIS_OVERLAY_MINZOOM=17
EXPO_PUBLIC_ARCGIS_OVERLAY_MAXZOOM=18
EXPO_PUBLIC_ARCGIS_DISABLE_TILE_CACHE=false
```

## Google Maps Raster Tiles

The current app does not use the Google Maps JavaScript SDK directly. It supports Google-style raster/XYZ tiles through the generic custom raster path.

```env
NEXT_PUBLIC_MAP_PROVIDER=google
NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-google-approved-tile-template/{z}/{x}/{y}.png?key=YOUR_KEY
NEXT_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Google
```

For mobile:

```env
EXPO_PUBLIC_MAP_PROVIDER=google
EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-google-approved-tile-template/{z}/{x}/{y}.png?key=YOUR_KEY
EXPO_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Google
```

Use only a tile URL/template allowed by your Google license.

## Bing Maps Raster Tiles

Bing is also configured through the generic custom raster tile path.

```env
NEXT_PUBLIC_MAP_PROVIDER=bing
NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-bing-approved-tile-template/{z}/{x}/{y}.jpeg?key=YOUR_KEY
NEXT_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Bing
```

For mobile:

```env
EXPO_PUBLIC_MAP_PROVIDER=bing
EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-bing-approved-tile-template/{z}/{x}/{y}.jpeg?key=YOUR_KEY
EXPO_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Bing
```

Use only a tile URL/template allowed by your Bing license.

## Any Other Licensed Map / Custom XYZ / WMTS

For any other provider that exposes raster tiles compatible with MapLibre:

```env
NEXT_PUBLIC_MAP_PROVIDER=custom
NEXT_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-provider-tile-template/{z}/{x}/{y}.png
NEXT_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Provider Name
NEXT_PUBLIC_MAP_MAXZOOM=22
```

For mobile:

```env
EXPO_PUBLIC_MAP_PROVIDER=custom
EXPO_PUBLIC_CUSTOM_RASTER_TILE_URL=https://your-provider-tile-template/{z}/{x}/{y}.png
EXPO_PUBLIC_CUSTOM_RASTER_ATTRIBUTION=Provider Name
```

## Switching Providers

1. Open `WFMApp/.env.local`.
2. Set `NEXT_PUBLIC_MAP_PROVIDER`.
3. Add the required URL/key variables for that provider.
4. Restart `npx next dev -p 3000`.
5. Open `http://localhost:3000/dispatch-map`.
6. Hard refresh the browser with `Ctrl + F5`.

## Switching Mobile Providers

1. Open `WFMMobile/.env.local`.
2. Set `EXPO_PUBLIC_MAP_PROVIDER`.
3. Add the required URL/key variables for that provider.
4. Restart the mobile app with `npm run android`.
5. If using a physical phone, make sure the configured URL is reachable from the phone network.
6. If using ArcGIS MapServer raster overlay, keep `EXPO_PUBLIC_ARCGIS_SHOW_MAPSERVER_OVERLAY=false` unless the overlay is required.

## Current Provider Values

Valid provider values are:

```text
osm
arcgis
custom
bing
google
```

If an invalid value is used, the app falls back to `osm`.

## Notes

- Provider configuration is currently for the web Activity Map.
- Mobile provider configuration is separate from web provider configuration.
- FSM task pins, technician pins, travel history, routes, and ArcGIS object overlays are drawn above the basemap.
- Changing the basemap provider should not require changing task or technician APIs.
- For ArcGIS object icon logic, update only `WFMApp/app/dispatch-map/page.tsx` unless a new reusable provider setting is needed.
- For new provider env variables or defaults, update `WFMApp/lib/map-provider.ts` and `WFMApp/.env.local.example`.
- For mobile map provider changes, update `WFMMobile/src/config/mapProvider.ts` and `WFMMobile/.env.example`.
