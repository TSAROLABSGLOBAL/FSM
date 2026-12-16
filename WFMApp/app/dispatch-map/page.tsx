"use client"

import { useState, useEffect, useRef, useCallback, useMemo } from "react"
import { createPortal } from "react-dom"
import type { Map as MapLibreMap, Marker as MapLibreMarker } from "maplibre-gl"
import { ProtectedRoute } from "@/components/protected-route"
import AppShell from "@/components/app-shell"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Avatar, AvatarFallback } from "@/components/ui/avatar"
import { Search, Filter, RefreshCw, MapPin, AlertTriangle, ChevronDown, Check, Loader2, X, Radio, ClipboardList, Clock3, BarChart3, Phone } from "lucide-react"
import { processService } from "@/lib/process-service"
import { vendorService, type TechnicianTravelHistoryPoint } from "@/lib/vendor-service"
import { territoryService, type TerritoryOption } from "@/lib/territory-service"
import { API_CONFIG } from "@/lib/api"
import {
  buildWebArcgisDynamicExportUrl,
  buildWebArcgisFeatureQueryUrl,
  buildWebArcgisIdentifyUrl,
  getWebArcgisDynamicOverlayConfig,
  getWebArcgisFeatureOverlayConfig,
  getWebArcgisIdentifyConfig,
  getWebMapStyle,
  getWebMapMaxZoom,
  type ArcgisFeatureOverlayLayerConfig,
  type ArcgisObjectIcon,
} from "@/lib/map-provider"
import {
  computeSlaStatus,
  slaStatusBadgeClass,
  slaStatusLabel,
} from "@/lib/sla-utils"

const DEFAULT_MAP_CENTER: [number, number] = [-87.72, 41.88]
const DEFAULT_MAP_ZOOM = 10
const MARKER_PANEL_Z_INDEX = "80"
const DEFAULT_TRAVEL_SPEED_KMH = 35
const SLA_WARNING_MINUTES = 45
const TRAVEL_HISTORY_LOOKBACK_HOURS = 24
type TravelHistoryRange = "24h" | "week" | "month" | "custom"

type Coordinates = { lat: number; lng: number }
type RightPanelMode = "Tasks Overview" | "Technician History"
type DispatchMapActionTab = "Live" | "Dispatch" | "Timeline" | "Analyze" | "Phones"
type TechnicianHistoryAction =
  | "View Travel History"
  | "View Task History"
  | "View Work Logs"
  | "View Location Map"
  | "View Attendance"
  | "View Performance Summary"
  | "View Activity Timeline"

const TECHNICIAN_HISTORY_ACTIONS: TechnicianHistoryAction[] = [
  "View Travel History",
  "View Task History",
  "View Work Logs",
  "View Location Map",
  "View Attendance",
  "View Performance Summary",
  "View Activity Timeline",
]

const DISPATCH_MAP_ACTION_TABS: Array<{
  label: DispatchMapActionTab
  icon: typeof Radio
}> = [
  { label: "Live", icon: Radio },
  { label: "Dispatch", icon: ClipboardList },
  { label: "Timeline", icon: Clock3 },
  { label: "Analyze", icon: BarChart3 },
  { label: "Phones", icon: Phone },
]

type TaskRelationshipDetails = {
  taskId: string
  technicianName: string
  previousTechnicianName?: string
  distanceKm: number | null
  etaMinutes: number | null
  assignmentStatus: "Assigned" | "Unassigned" | "Reassigned"
  routeCoordinates: [number, number][]
  routeSource: "map-api" | "estimated" | "none"
}

type ArcgisIdentifyResult = {
  layerName?: string
  displayFieldName?: string
  value?: string | number
  attributes?: Record<string, unknown>
}

const ARCGIS_OBJECT_ICONS: ArcgisObjectIcon[] = [
  "pin",
  "circle",
  "square",
  "building",
  "manhole",
  "pole",
  "cabinet",
  "cable",
  "node",
  "location",
]
const ARCGIS_OBJECT_ICON_VERSION = "v2"

const ARCGIS_SEMANTIC_ICON_STYLES: Record<ArcgisObjectIcon, { color?: string; pointSize?: number }> = {
  pin: {},
  circle: {},
  square: {},
  building: { color: "#facc15", pointSize: 22 },
  manhole: { color: "#475569", pointSize: 20 },
  pole: { color: "#92400e", pointSize: 18 },
  cabinet: { color: "#2563eb", pointSize: 18 },
  cable: { color: "#0f766e", pointSize: 16 },
  node: { color: "#0891b2", pointSize: 18 },
  location: { color: "#f97316", pointSize: 20 },
}

function collectArcgisFeatureText(feature: any) {
  const properties = feature?.properties || {}
  return Object.values(properties)
    .filter((value) => value !== null && value !== undefined)
    .map((value) => String(value).toLowerCase())
    .join(" ")
}

function classifyArcgisFeatureIcon(
  layerConfig: ArcgisFeatureOverlayLayerConfig,
  feature: any,
): ArcgisObjectIcon {
  const text = collectArcgisFeatureText(feature)
  const layerId = layerConfig.layerId

  if (/\b(manhole|handhole|hand hole|mh)\b/.test(text) || layerId === 15) return "manhole"
  if (/\b(cabinet|fdh|fiber distribution hub)\b/.test(text) || layerId === 12) return "cabinet"
  if (/\b(pole|aerial support)\b/.test(text) || layerId === 9) return "pole"
  if (/\b(building|address point|building address|bap)\b/.test(text) || [10, 11].includes(layerId)) return "building"
  if (/\b(node|optical node|fiber node)\b/.test(text) || [1, 2, 5, 7, 17].includes(layerId)) return "node"
  if (/\b(coax|copper|fiber|fibre|optical|cable|core|line)\b/.test(text)
    || [0, 3, 4, 6, 8, 16, 18, 20, 21, 25, 26].includes(layerId)) {
    return "cable"
  }
  if (/\b(location|address|site)\b/.test(text) || [13, 29].includes(layerId)) return "location"

  return layerConfig.icon
}

function getArcgisFeatureIconStyle(
  icon: ArcgisObjectIcon,
  layerConfig: ArcgisFeatureOverlayLayerConfig,
) {
  const semanticStyle = ARCGIS_SEMANTIC_ICON_STYLES[icon]
  return {
    color: semanticStyle.color || layerConfig.color,
    pointSize: semanticStyle.pointSize || layerConfig.pointSize,
  }
}

function decorateArcgisFeature(feature: any, layerConfig: ArcgisFeatureOverlayLayerConfig) {
  const icon = classifyArcgisFeatureIcon(layerConfig, feature)
  const iconStyle = getArcgisFeatureIconStyle(icon, layerConfig)

  return {
    ...feature,
    properties: {
      ...(feature?.properties || {}),
      _fsmArcgisIcon: icon,
      _fsmArcgisColor: iconStyle.color,
      _fsmArcgisOutlineColor: layerConfig.outlineColor,
      _fsmArcgisPointSize: iconStyle.pointSize,
    },
  }
}

function getArcgisIconImageId(layerPrefix: string, icon: ArcgisObjectIcon) {
  return `${layerPrefix}-icon-${icon}-${ARCGIS_OBJECT_ICON_VERSION}`
}

function stableMarkerHash(value: string) {
  let hash = 0
  for (let i = 0; i < value.length; i += 1) {
    hash = Math.imul(31, hash) + value.charCodeAt(i) | 0
  }
  return Math.abs(hash)
}

function getDisplayCoordinates(
  coords: Coordinates,
  seed: string,
  index: number,
  meters = 75,
) {
  const hash = stableMarkerHash(`${seed}:${index}`)
  const angle = ((hash % 360) * Math.PI) / 180
  const ring = 1 + (hash % 3)
  const km = (meters * ring) / 1000
  const latOffset = (km * Math.sin(angle)) / 111
  const lngScale = Math.max(0.25, Math.cos((coords.lat * Math.PI) / 180))
  const lngOffset = (km * Math.cos(angle)) / (111 * lngScale)

  return {
    lat: coords.lat + latOffset,
    lng: coords.lng + lngOffset,
  }
}

function calculateDistanceKm(from: Coordinates, to: Coordinates) {
  const earthRadiusKm = 6371
  const dLat = ((to.lat - from.lat) * Math.PI) / 180
  const dLng = ((to.lng - from.lng) * Math.PI) / 180
  const fromLat = (from.lat * Math.PI) / 180
  const toLat = (to.lat * Math.PI) / 180
  const a = Math.sin(dLat / 2) ** 2
    + Math.cos(fromLat) * Math.cos(toLat) * Math.sin(dLng / 2) ** 2
  return earthRadiusKm * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
}

function estimateTravelMinutes(distanceKm: number) {
  return Math.max(1, Math.round((distanceKm / DEFAULT_TRAVEL_SPEED_KMH) * 60))
}

function formatHistoryTime(timestamp?: string) {
  if (!timestamp) return "-"
  const date = new Date(timestamp)
  if (Number.isNaN(date.getTime())) return "-"
  return date.toLocaleString([], {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  })
}

function formatDateInput(date: Date) {
  return date.toISOString().slice(0, 10)
}

function getTravelHistoryRangeBounds(
  range: TravelHistoryRange,
  customStartDate: string,
  customEndDate: string,
) {
  const endTime = new Date()
  const startTime = new Date(endTime)

  if (range === "week") {
    startTime.setDate(endTime.getDate() - 7)
  } else if (range === "month") {
    startTime.setMonth(endTime.getMonth() - 1)
  } else if (range === "custom") {
    const customStart = customStartDate ? new Date(`${customStartDate}T00:00:00`) : startTime
    const customEnd = customEndDate ? new Date(`${customEndDate}T23:59:59.999`) : endTime
    return {
      startTime: Number.isNaN(customStart.getTime()) ? startTime : customStart,
      endTime: Number.isNaN(customEnd.getTime()) ? endTime : customEnd,
    }
  } else {
    startTime.setHours(endTime.getHours() - TRAVEL_HISTORY_LOOKBACK_HOURS)
  }

  return { startTime, endTime }
}

function getTravelHistoryRangeLabel(range: TravelHistoryRange) {
  if (range === "week") return "Last week"
  if (range === "month") return "Last month"
  if (range === "custom") return "Custom"
  return "Last 24h"
}

function connectRouteToMarkers(
  routeCoordinates: [number, number][],
  from: Coordinates,
  to: Coordinates,
) {
  if (routeCoordinates.length === 0) {
    return [
      [from.lng, from.lat],
      [to.lng, to.lat],
    ] as [number, number][]
  }

  const connectedRoute = [...routeCoordinates]
  connectedRoute[0] = [from.lng, from.lat]
  connectedRoute[connectedRoute.length - 1] = [to.lng, to.lat]
  return connectedRoute
}

async function fetchRouteDetails(from: Coordinates, to: Coordinates) {
  const mapboxToken = process.env.NEXT_PUBLIC_MAPBOX_TOKEN
  const routeUrl = mapboxToken
    ? `https://api.mapbox.com/directions/v5/mapbox/driving/${from.lng},${from.lat};${to.lng},${to.lat}?geometries=geojson&overview=full&access_token=${mapboxToken}`
    : `https://router.project-osrm.org/route/v1/driving/${from.lng},${from.lat};${to.lng},${to.lat}?overview=full&geometries=geojson`

  const response = await fetch(routeUrl)
  if (!response.ok) {
    throw new Error(`Route request failed with ${response.status}`)
  }

  const data = await response.json()
  const route = data.routes?.[0]
  if (!route?.geometry?.coordinates?.length) {
    throw new Error("Route response did not include geometry")
  }

  return {
    distanceKm: Number(route.distance) / 1000,
    etaMinutes: Math.max(1, Math.round(Number(route.duration) / 60)),
    routeCoordinates: route.geometry.coordinates as [number, number][],
  }
}

function buildTrackingWebSocketUrl() {
  const explicitUrl = process.env.NEXT_PUBLIC_TECHNICIAN_TRACKING_WS_URL
  if (explicitUrl) return explicitUrl

  const baseUrl = API_CONFIG.API_GATEWAY.startsWith("http")
    ? API_CONFIG.API_GATEWAY
    : `${window.location.origin}${API_CONFIG.API_GATEWAY}`
  const url = new URL(baseUrl)
  url.protocol = url.protocol === "https:" ? "wss:" : "ws:"
  url.pathname = "/ws"
  url.search = ""
  return url.toString()
}

function escapePopupHtml(value: unknown) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#039;")
}

function formatArcgisFieldName(fieldName: string) {
  return fieldName
    .replace(/_/g, " ")
    .replace(/([a-z])([A-Z])/g, "$1 $2")
    .trim()
}

function buildArcgisIdentifyPopupHtml(results: ArcgisIdentifyResult[]) {
  if (results.length === 0) {
    return `
      <div class="max-w-[320px] p-1 text-sm">
        <div class="font-semibold text-slate-950">ArcGIS data</div>
        <div class="mt-1 text-xs text-slate-600">No SunVizion feature found at this location.</div>
      </div>
    `
  }

  const content = results.slice(0, 4).map((result) => {
    const attributes = result.attributes || {}
    const attributeRows = Object.entries(attributes)
      .filter(([, value]) => value !== null && value !== undefined && String(value).trim() !== "")
      .slice(0, 6)
      .map(([key, value]) => `
        <div class="grid grid-cols-[96px_minmax(0,1fr)] gap-2 border-t border-slate-100 py-1">
          <dt class="truncate text-slate-500">${escapePopupHtml(formatArcgisFieldName(key))}</dt>
          <dd class="break-words font-medium text-slate-800">${escapePopupHtml(value)}</dd>
        </div>
      `)
      .join("")
    const title =
      result.value
      || (result.displayFieldName ? attributes[result.displayFieldName] : null)
      || result.layerName
      || "Feature"

    return `
      <div class="border-b border-slate-100 py-2 last:border-b-0">
        <div class="text-xs font-semibold uppercase tracking-wide text-orange-700">${escapePopupHtml(result.layerName || "ArcGIS layer")}</div>
        <div class="mt-0.5 break-words text-sm font-semibold text-slate-950">${escapePopupHtml(title)}</div>
        ${attributeRows ? `<dl class="mt-2 text-xs">${attributeRows}</dl>` : ""}
      </div>
    `
  }).join("")

  return `
    <div class="max-h-[360px] max-w-[360px] overflow-y-auto p-1">
      <div class="mb-1 text-sm font-semibold text-slate-950">ArcGIS data</div>
      ${content}
    </div>
  `
}

function buildArcgisMarkerSvg(color: string, outlineColor: string, icon: ArcgisObjectIcon) {
  const iconBody = (() => {
    if (icon === "building") {
      return `
        <path d="M7 16 16 8l9 8" fill="${color}" stroke="#111827" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
        <path d="M10 15.5v10h12v-10" fill="${color}" stroke="#111827" stroke-width="3" stroke-linejoin="round"/>
        <path d="M14 25.5v-5h4v5" fill="${outlineColor}" stroke="#111827" stroke-width="2" stroke-linejoin="round"/>
      `
    }

    if (icon === "manhole") {
      return `
        <circle cx="16" cy="16" r="11" fill="${color}" stroke="${outlineColor}" stroke-width="3"/>
        <circle cx="16" cy="16" r="6" fill="none" stroke="${outlineColor}" stroke-width="2"/>
        <path d="M6 16h20M16 6v20" stroke="${outlineColor}" stroke-width="1.8" stroke-linecap="round"/>
      `
    }

    if (icon === "pole") {
      return `
        <circle cx="16" cy="16" r="11" fill="${outlineColor}" stroke="${color}" stroke-width="3"/>
        <path d="M16 8v16M10 13h12M12 20h8" stroke="${color}" stroke-width="3" stroke-linecap="round"/>
      `
    }

    if (icon === "cabinet") {
      return `
        <rect x="9" y="6" width="14" height="22" rx="2" fill="${color}" stroke="${outlineColor}" stroke-width="2"/>
        <path d="M13 11h6M13 16h6M13 21h6" stroke="${outlineColor}" stroke-width="2" stroke-linecap="round"/>
        <circle cx="20" cy="17" r="1.4" fill="${outlineColor}"/>
      `
    }

    if (icon === "node") {
      return `
        <circle cx="16" cy="16" r="10" fill="${color}" stroke="${outlineColor}" stroke-width="3"/>
        <circle cx="16" cy="16" r="3" fill="${outlineColor}"/>
        <path d="M16 3v6M16 23v6M3 16h6M23 16h6" stroke="${color}" stroke-width="3" stroke-linecap="round"/>
      `
    }

    if (icon === "location") {
      return `
        <path d="M16 30s10-11.3 10-20A10 10 0 0 0 6 10c0 8.7 10 20 10 20Z" fill="${color}" stroke="${outlineColor}" stroke-width="2.5"/>
        <circle cx="16" cy="10" r="3.5" fill="${outlineColor}"/>
      `
    }

    if (icon === "cable") {
      return `
        <circle cx="16" cy="16" r="11" fill="${outlineColor}" stroke="${color}" stroke-width="3"/>
        <path d="M8 18c3-7 13 3 16-4M8 23c3-7 13 3 16-4" stroke="${color}" stroke-width="2.7" fill="none" stroke-linecap="round"/>
      `
    }

    return ""
  })()

  if (iconBody) {
    return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
      `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32" viewBox="0 0 32 32">${iconBody}</svg>`,
    )}`
  }

  if (icon === "circle") {
    return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
      `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32" viewBox="0 0 32 32"><circle cx="16" cy="16" r="10" fill="${color}" stroke="${outlineColor}" stroke-width="3"/></svg>`,
    )}`
  }

  if (icon === "square") {
    return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
      `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32" viewBox="0 0 32 32"><rect x="8" y="8" width="16" height="16" rx="4" fill="${color}" stroke="${outlineColor}" stroke-width="3"/></svg>`,
    )}`
  }

  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="40" viewBox="0 0 32 40"><path d="M16 38s12-13.6 12-24A12 12 0 0 0 4 14c0 10.4 12 24 12 24Z" fill="${color}" stroke="${outlineColor}" stroke-width="3"/><circle cx="16" cy="14" r="4.5" fill="${outlineColor}"/></svg>`,
  )}`
}

function buildArcgisMarkerCanvas(color: string, outlineColor: string, icon: ArcgisObjectIcon): ImageData {
  const canvas = document.createElement("canvas")
  canvas.width = 64
  canvas.height = icon === "pin" || icon === "location" ? 80 : 64
  const ctx = canvas.getContext("2d")
  if (!ctx) return new ImageData(1, 1)
  const imageData = () => ctx.getImageData(0, 0, canvas.width, canvas.height)

  ctx.lineCap = "round"
  ctx.lineJoin = "round"

  const stroke = icon === "building" ? "#111827" : outlineColor

  if (icon === "building") {
    ctx.fillStyle = color
    ctx.strokeStyle = "#111827"
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.moveTo(14, 31)
    ctx.lineTo(32, 14)
    ctx.lineTo(50, 31)
    ctx.closePath()
    ctx.fill()
    ctx.stroke()

    ctx.beginPath()
    ctx.rect(20, 30, 24, 20)
    ctx.fill()
    ctx.stroke()

    ctx.fillStyle = outlineColor
    ctx.lineWidth = 4
    ctx.beginPath()
    ctx.rect(28, 39, 8, 11)
    ctx.fill()
    ctx.stroke()
    return imageData()
  }

  if (icon === "manhole") {
    ctx.fillStyle = color
    ctx.strokeStyle = stroke
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.arc(32, 32, 21, 0, Math.PI * 2)
    ctx.fill()
    ctx.stroke()
    ctx.lineWidth = 4
    ctx.beginPath()
    ctx.arc(32, 32, 11, 0, Math.PI * 2)
    ctx.stroke()
    ctx.beginPath()
    ctx.moveTo(13, 32)
    ctx.lineTo(51, 32)
    ctx.moveTo(32, 13)
    ctx.lineTo(32, 51)
    ctx.stroke()
    return imageData()
  }

  if (icon === "cabinet") {
    ctx.fillStyle = color
    ctx.strokeStyle = stroke
    ctx.lineWidth = 5
    ctx.beginPath()
    ctx.roundRect(20, 10, 24, 44, 4)
    ctx.fill()
    ctx.stroke()
    ctx.strokeStyle = outlineColor
    ctx.lineWidth = 4
    ;[21, 31, 41].forEach((y) => {
      ctx.beginPath()
      ctx.moveTo(27, y)
      ctx.lineTo(38, y)
      ctx.stroke()
    })
    return imageData()
  }

  if (icon === "pole") {
    ctx.fillStyle = outlineColor
    ctx.strokeStyle = color
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.arc(32, 32, 21, 0, Math.PI * 2)
    ctx.fill()
    ctx.stroke()
    ctx.beginPath()
    ctx.moveTo(32, 15)
    ctx.lineTo(32, 50)
    ctx.moveTo(20, 25)
    ctx.lineTo(44, 25)
    ctx.moveTo(24, 41)
    ctx.lineTo(40, 41)
    ctx.stroke()
    return imageData()
  }

  if (icon === "node") {
    ctx.fillStyle = color
    ctx.strokeStyle = stroke
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.arc(32, 32, 20, 0, Math.PI * 2)
    ctx.fill()
    ctx.stroke()
    ctx.fillStyle = outlineColor
    ctx.beginPath()
    ctx.arc(32, 32, 6, 0, Math.PI * 2)
    ctx.fill()
    return imageData()
  }

  if (icon === "cable") {
    ctx.fillStyle = outlineColor
    ctx.strokeStyle = color
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.arc(32, 32, 21, 0, Math.PI * 2)
    ctx.fill()
    ctx.stroke()
    ctx.lineWidth = 5
    ctx.beginPath()
    ctx.bezierCurveTo(16, 36, 28, 18, 48, 28)
    ctx.moveTo(16, 47)
    ctx.bezierCurveTo(28, 29, 40, 49, 48, 36)
    ctx.stroke()
    return imageData()
  }

  if (icon === "square") {
    ctx.fillStyle = color
    ctx.strokeStyle = stroke
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.roundRect(16, 16, 32, 32, 8)
    ctx.fill()
    ctx.stroke()
    return imageData()
  }

  if (icon === "circle") {
    ctx.fillStyle = color
    ctx.strokeStyle = stroke
    ctx.lineWidth = 6
    ctx.beginPath()
    ctx.arc(32, 32, 20, 0, Math.PI * 2)
    ctx.fill()
    ctx.stroke()
    return imageData()
  }

  ctx.fillStyle = color
  ctx.strokeStyle = stroke
  ctx.lineWidth = 6
  ctx.beginPath()
  ctx.moveTo(32, 76)
  ctx.bezierCurveTo(26, 64, 9, 46, 9, 28)
  ctx.arc(32, 28, 23, Math.PI, 0)
  ctx.bezierCurveTo(55, 46, 38, 64, 32, 76)
  ctx.closePath()
  ctx.fill()
  ctx.stroke()
  ctx.fillStyle = outlineColor
  ctx.beginPath()
  ctx.arc(32, 28, 9, 0, Math.PI * 2)
  ctx.fill()

  return imageData()
}

export default function DispatchMapPage() {
  const activityMapWorkspaceRef = useRef<HTMLDivElement | null>(null)
  const mapFrameRef = useRef<HTMLDivElement | null>(null)
  const mapContainerRef = useRef<HTMLDivElement | null>(null)
  const mapRef = useRef<MapLibreMap | null>(null)
  const mapAutoFitSignatureRef = useRef("")
  const [mapContainerEl, setMapContainerEl] = useState<HTMLDivElement | null>(null)
  const technicianMarkerRefs = useRef<MapLibreMarker[]>([])
  const taskMarkerRefs = useRef<MapLibreMarker[]>([])
  const routeSourceIdRef = useRef("selected-task-route-source")
  const routeLayerIdRef = useRef("selected-task-route-layer")
  const routeEndpointSourceIdRef = useRef("selected-task-route-endpoint-source")
  const routeEndpointLayerIdRef = useRef("selected-task-route-endpoint-layer")
  const travelHistorySourceIdRef = useRef("selected-technician-travel-history-source")
  const travelHistoryLayerIdRef = useRef("selected-technician-travel-history-layer")
  const [searchQuery, setSearchQuery] = useState("")
  const [selectedFilter, setSelectedFilter] = useState("All Tasks")
  const [isFilterOpen, setIsFilterOpen] = useState(false)
  const [rightPanelMode, setRightPanelMode] = useState<RightPanelMode>("Tasks Overview")
  const [isActivityMapFullscreen, setIsActivityMapFullscreen] = useState(false)
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null)
  const [selectedTechnicianId, setSelectedTechnicianId] = useState<string | null>(null)
  const [selectedHistoryTechnicianId, setSelectedHistoryTechnicianId] = useState<string | null>(null)
  const [technicianHistoryAction, setTechnicianHistoryAction] =
    useState<TechnicianHistoryAction>("View Travel History")
  const [technicianHistoryModalAction, setTechnicianHistoryModalAction] =
    useState<TechnicianHistoryAction | null>(null)
  // Stores screen coordinates for the technician right-click menu.
  const [technicianContextMenu, setTechnicianContextMenu] = useState<{
    technicianId: string
    x: number
    y: number
  } | null>(null)
  const [relationshipDetails, setRelationshipDetails] = useState<TaskRelationshipDetails | null>(null)
  const [relationshipLoading, setRelationshipLoading] = useState(false)
  const [travelHistory, setTravelHistory] = useState<TechnicianTravelHistoryPoint[]>([])
  const [travelHistoryLoading, setTravelHistoryLoading] = useState(false)
  const [travelHistoryError, setTravelHistoryError] = useState("")
  const [travelHistoryRange, setTravelHistoryRange] = useState<TravelHistoryRange>("24h")
  const [dispatchMapActionTab, setDispatchMapActionTab] = useState<DispatchMapActionTab | null>(null)
  const [dispatchActionPanelPosition, setDispatchActionPanelPosition] = useState<{ x: number; y: number } | null>(null)
  const [dispatchActionPanelSize, setDispatchActionPanelSize] = useState<{ width: number; height: number } | null>(null)
  const dispatchActionDragRef = useRef<{
    pointerId: number
    startX: number
    startY: number
    originX: number
    originY: number
  } | null>(null)
  const dispatchActionResizeRef = useRef<{
    pointerId: number
    startX: number
    startY: number
    originX: number
    originY: number
    originWidth: number
    originHeight: number
    direction: "top" | "right" | "bottom" | "left"
  } | null>(null)
  const [travelHistoryCustomStart, setTravelHistoryCustomStart] = useState(() => {
    const date = new Date()
    date.setDate(date.getDate() - 7)
    return formatDateInput(date)
  })
  const [travelHistoryCustomEnd, setTravelHistoryCustomEnd] = useState(() => formatDateInput(new Date()))
  const [tasks, setTasks] = useState<any[]>([])
  const [technicians, setTechnicians] = useState<any[]>([])
  const [loading, setLoading] = useState(true)
  const [mapReady, setMapReady] = useState(false)
  const [countries, setCountries] = useState<TerritoryOption[]>([])
  const [states, setStates] = useState<TerritoryOption[]>([])
  const [cities, setCities] = useState<TerritoryOption[]>([])
  const [branches, setBranches] = useState<TerritoryOption[]>([])
  const [areas, setAreas] = useState<TerritoryOption[]>([])
  const [selectedCountryId, setSelectedCountryId] = useState("")
  const [selectedStateId, setSelectedStateId] = useState("")
  const [selectedCityId, setSelectedCityId] = useState("")
  const [selectedBranchId, setSelectedBranchId] = useState("")
  const [selectedAreaId, setSelectedAreaId] = useState("")
  const [territoryLoading, setTerritoryLoading] = useState(false)
  const hasTerritoryFilter = Boolean(
    selectedCountryId || selectedStateId || selectedCityId || selectedBranchId || selectedAreaId,
  )

  const openTechnicianContextMenu = useCallback((technicianId: string, x: number, y: number) => {
    const menuWidth = 224
    const menuHeight = 310
    setTechnicianContextMenu({
      technicianId,
      x: Math.max(8, Math.min(x, window.innerWidth - menuWidth - 8)),
      y: Math.max(8, Math.min(y, window.innerHeight - menuHeight - 8)),
    })
  }, [])

  const setMapContainerNode = useCallback((node: HTMLDivElement | null) => {
    mapContainerRef.current = node
    setMapContainerEl(node)
  }, [])

  const clearTerritoryFilter = useCallback(() => {
    setSelectedCountryId("")
    setSelectedStateId("")
    setSelectedCityId("")
    setSelectedBranchId("")
    setSelectedAreaId("")
    setStates([])
    setCities([])
    setBranches([])
    setAreas([])
  }, [])

  const fetchData = async () => {
    try {
      setLoading(true)
      const [vendors, processTasks] = await Promise.all([
        vendorService.getVendors({ limit: 100 }),
        processService.getTasks({ limit: 500 })
      ]).catch(err => {
        console.error("Error fetching data", err);
        return [[], []] as [any[], any[]];
      })

      let allTechs: any[] = []
      if (vendors && vendors.length > 0) {
        for (const vendor of vendors) {
          try {
            const users = await vendorService.getVendorUsers(vendor.id)
            const techs = users.filter((u: any) => u.role === 'user').map((u: any) => ({
              id: u.id,
              name: u.name,
              specialization: u.skills?.[0] || 'General',
              avatar: u.name ? u.name.split(' ').map((n: string) => n[0]).join('').substring(0, 2).toUpperCase() : 'U',
              location: u.location,
              latitude: u.latitude,
              longitude: u.longitude,
              lat: u.lat,
              lng: u.lng,
              current_location: u.current_location,
              live_location: u.live_location,
              last_known_location: u.last_known_location,
            }))
            allTechs = [...allTechs, ...techs]
          } catch (e) {
            console.warn(`Failed to fetch users for vendor ${vendor.id}`, e)
          }
        }
      }

      try {
        const directTechs = await vendorService.getAllTechnicians();
        const mappedTechs = directTechs.map((u: any) => ({
          id: u.id || u._id,
          name: u.name || 'Unknown',
          specialization: u.skills?.[0] || 'General Maintenance',
          avatar: (u.name || 'UN').substring(0, 2).toUpperCase(),
          location: u.location,
          latitude: u.latitude,
          longitude: u.longitude,
          lat: u.lat,
          lng: u.lng,
          current_location: u.current_location,
          live_location: u.live_location,
          last_known_location: u.last_known_location,
        }));
        const techMap = new Map();
        allTechs.forEach(t => techMap.set(t.id, t));
        mappedTechs.forEach((t: any) => techMap.set(t.id, t));
        allTechs = Array.from(techMap.values());
      } catch (e) { }

      setTechnicians(allTechs)
      setTasks(processTasks || [])
    } catch (error) {
      console.error(error)
    } finally {
      setLoading(false)
    }
  }

  const refreshMapStyle = () => {
    const map = mapRef.current
    if (!map) return

    const center = map.getCenter()
    const viewState = {
      center: [center.lng, center.lat] as [number, number],
      zoom: map.getZoom(),
      bearing: map.getBearing(),
      pitch: map.getPitch(),
    }

    setMapReady(false)
    map.once("style.load", () => {
      if (!mapRef.current) return
      map.jumpTo(viewState)
      setMapReady(true)
    })
    map.setStyle(getWebMapStyle())
  }

  const handleRefresh = () => {
    fetchData()
    refreshMapStyle()
  }

  useEffect(() => {
    fetchData()
  }, [])

  useEffect(() => {
    if (typeof window === "undefined") return

    let socket: WebSocket | null = null
    let reconnectTimer: number | null = null
    let closedByComponent = false

    const connect = () => {
      try {
        socket = new WebSocket(buildTrackingWebSocketUrl())
      } catch (error) {
        console.warn("Unable to initialize technician tracking websocket", error)
        return
      }

      socket.onopen = () => {
        socket?.send("CONNECT\naccept-version:1.2\nheart-beat:10000,10000\n\n\u0000")
      }

      socket.onmessage = (event) => {
        const payload = String(event.data)
        const frames = payload.split("\u0000").filter(Boolean)

        frames.forEach((frame) => {
          if (frame.startsWith("CONNECTED")) {
            socket?.send("SUBSCRIBE\nid:technician-location-updates\ndestination:/topic/technicians/locations\n\n\u0000")
            return
          }

          if (!frame.startsWith("MESSAGE")) return
          const bodyStart = frame.indexOf("\n\n")
          if (bodyStart < 0) return

          try {
            const message = JSON.parse(frame.slice(bodyStart + 2))
            const technicianId = message.technicianId || message.technician_id
            const latitude = Number(message.latitude)
            const longitude = Number(message.longitude)
            if (!technicianId || !Number.isFinite(latitude) || !Number.isFinite(longitude)) return

            setTechnicians((current) => current.map((tech) => {
              if (tech.id !== technicianId) return tech
              return {
                ...tech,
                location: {
                  ...(typeof tech.location === "object" && tech.location ? tech.location : {}),
                  lat: latitude,
                  lng: longitude,
                  latitude,
                  longitude,
                  timestamp: message.timestamp,
                  status: message.status,
                },
                lat: latitude,
                lng: longitude,
                latitude,
                longitude,
              }
            }))
          } catch (error) {
            console.warn("Unable to parse technician location websocket message", error)
          }
        })
      }

      socket.onclose = () => {
        if (!closedByComponent) {
          reconnectTimer = window.setTimeout(connect, 5000)
        }
      }

      socket.onerror = () => {
        socket?.close()
      }
    }

    connect()

    return () => {
      closedByComponent = true
      if (reconnectTimer) window.clearTimeout(reconnectTimer)
      socket?.close()
    }
  }, [])

  useEffect(() => {
    let cancelled = false

    setTerritoryLoading(true)
    territoryService.getCountries()
      .then((nextCountries) => {
        if (cancelled) return
        setCountries(nextCountries)
      })
      .catch((error) => {
        console.warn("Failed to load territory countries", error)
        if (!cancelled) setCountries([])
      })
      .finally(() => {
        if (!cancelled) setTerritoryLoading(false)
      })

    return () => {
      cancelled = true
    }
  }, [])

  useEffect(() => {
    if (!selectedCountryId && !selectedStateId && !selectedCityId && !selectedAreaId) return

    const timeoutId = window.setTimeout(() => {
      territoryService
        .saveSelection({
          countryId: selectedCountryId,
          stateId: selectedStateId,
          cityId: selectedCityId,
          areaId: selectedAreaId,
        })
        .catch((error) => {
          console.warn("Failed to persist territory selection", error)
        })
    }, 350)

    return () => window.clearTimeout(timeoutId)
  }, [selectedCountryId, selectedStateId, selectedCityId, selectedAreaId])

  useEffect(() => {
    let cancelled = false

    setStates([])
    setCities([])
    setBranches([])
    setAreas([])
    setSelectedStateId("")
    setSelectedCityId("")
    setSelectedBranchId("")
    setSelectedAreaId("")

    if (!selectedCountryId) return

    territoryService.getStates(selectedCountryId)
      .then((nextStates) => {
        if (cancelled) return
        setStates(nextStates)
      })
      .catch((error) => {
        console.warn("Failed to load territory states", error)
        if (!cancelled) setStates([])
      })

    return () => {
      cancelled = true
    }
  }, [selectedCountryId])

  useEffect(() => {
    let cancelled = false

    setCities([])
    setBranches([])
    setAreas([])
    setSelectedCityId("")
    setSelectedBranchId("")
    setSelectedAreaId("")

    if (!selectedStateId) return

    territoryService.getCities(selectedStateId)
      .then((nextCities) => {
        if (cancelled) return
        setCities(nextCities)
      })
      .catch((error) => {
        console.warn("Failed to load territory cities", error)
        if (!cancelled) setCities([])
      })

    return () => {
      cancelled = true
    }
  }, [selectedStateId])

  useEffect(() => {
    let cancelled = false

    setBranches([])
    setAreas([])
    setSelectedBranchId("")
    setSelectedAreaId("")

    if (!selectedCityId) return

    territoryService.getAreasByCity(selectedCityId)
      .then((nextAreas) => {
        if (cancelled) return
        setAreas(nextAreas)
      })
      .catch((error) => {
        console.warn("Failed to load territory areas", error)
        if (!cancelled) setAreas([])
      })

    return () => {
      cancelled = true
    }
  }, [selectedCityId])

  useEffect(() => {
    let cancelled = false

    setAreas([])
    setSelectedAreaId("")

    if (!selectedBranchId) return

    territoryService.getAreas(selectedBranchId)
      .then((nextAreas) => {
        if (cancelled) return
        setAreas(nextAreas)
      })
      .catch((error) => {
        console.warn("Failed to load territory areas", error)
        if (!cancelled) setAreas([])
      })

    return () => {
      cancelled = true
    }
  }, [selectedBranchId])

  useEffect(() => {
    if (!mapContainerEl || mapRef.current) return

    let isMounted = true

    import("maplibre-gl").then(({ default: maplibregl }) => {
      if (!isMounted || !mapContainerEl || mapRef.current) return

      let fullscreenButton: HTMLButtonElement | null = null
      let arcgisOverlayRefreshTimer: number | null = null
      let arcgisFeatureRefreshTimer: number | null = null
      let arcgisFeatureRequestId = 0
      const arcgisFeatureCache = new Map<string, any>()

      const syncWorkspaceFullscreenButton = () => {
        const isWorkspaceFullscreen = document.fullscreenElement === activityMapWorkspaceRef.current
        setIsActivityMapFullscreen(isWorkspaceFullscreen)
        fullscreenButton?.classList.toggle("maplibregl-ctrl-shrink", isWorkspaceFullscreen)
        fullscreenButton?.classList.toggle("maplibregl-ctrl-fullscreen", !isWorkspaceFullscreen)
        fullscreenButton?.setAttribute("aria-label", isWorkspaceFullscreen ? "Exit full extent" : "Open full extent")
        fullscreenButton?.setAttribute("title", isWorkspaceFullscreen ? "Exit full extent" : "Open full extent")
        if (fullscreenButton) {
          fullscreenButton.innerHTML = isWorkspaceFullscreen
            ? '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 3v4a2 2 0 0 1-2 2H3M15 3v4a2 2 0 0 0 2 2h4M9 21v-4a2 2 0 0 0-2-2H3M15 21v-4a2 2 0 0 1 2-2h4" /></svg>'
            : '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 3H3v5M16 3h5v5M8 21H3v-5M16 21h5v-5" /></svg>'
        }
      }

      const handleFullscreenChange = () => {
        syncWorkspaceFullscreenButton()
        window.setTimeout(() => {
          map.resize()
        }, 100)
      }

      const map = new maplibregl.Map({
        container: mapContainerEl,
        style: getWebMapStyle(),
        center: DEFAULT_MAP_CENTER,
        zoom: DEFAULT_MAP_ZOOM,
        maxZoom: getWebMapMaxZoom(),
        interactive: true,
        dragRotate: false,
        pitchWithRotate: false,
        attributionControl: false,
      })

      map.addControl(
        new maplibregl.NavigationControl({
          visualizePitch: false,
        }),
        "top-right"
      )

      const handleWorkspaceFullscreenToggle = (event: MouseEvent) => {
        const workspace = activityMapWorkspaceRef.current
        if (!workspace) return

        event.preventDefault()
        event.stopPropagation()
        event.stopImmediatePropagation()

        if (document.fullscreenElement === workspace) {
          setIsActivityMapFullscreen(false)
          document.exitFullscreen?.()
        } else {
          setIsActivityMapFullscreen(true)
          workspace.requestFullscreen?.()
        }
      }

      const workspaceFullscreenControl = {
        onAdd: () => {
          const container = document.createElement("div")
          container.className = "maplibregl-ctrl maplibregl-ctrl-group"

          fullscreenButton = document.createElement("button")
          fullscreenButton.type = "button"
          fullscreenButton.className = "maplibregl-ctrl-fullscreen activity-map-fullscreen-button"
          fullscreenButton.addEventListener("click", handleWorkspaceFullscreenToggle)
          container.appendChild(fullscreenButton)
          syncWorkspaceFullscreenButton()

          return container
        },
        onRemove: () => {
          fullscreenButton?.removeEventListener("click", handleWorkspaceFullscreenToggle)
          fullscreenButton?.parentElement?.remove()
          fullscreenButton = null
        },
      }

      map.addControl(workspaceFullscreenControl as maplibregl.IControl, "top-right")

      const refreshArcgisDynamicOverlay = () => {
        const config = getWebArcgisDynamicOverlayConfig()
        if (!config || !map.isStyleLoaded()) return

        const bounds = map.getBounds()
        const west = bounds.getWest()
        const south = bounds.getSouth()
        const east = bounds.getEast()
        const north = bounds.getNorth()
        const canvas = map.getCanvas()
        const pixelRatio = Math.max(1, Math.min(window.devicePixelRatio || 1, 2))
        const width = Math.max(256, Math.min(config.maxImageSize, Math.round(canvas.clientWidth * pixelRatio)))
        const height = Math.max(256, Math.min(config.maxImageSize, Math.round(canvas.clientHeight * pixelRatio)))
        const url = buildWebArcgisDynamicExportUrl({ west, south, east, north, width, height })

        if (!url) return

        const coordinates = [
          [west, north],
          [east, north],
          [east, south],
          [west, south],
        ] as [[number, number], [number, number], [number, number], [number, number]]
        const existingSource = map.getSource(config.sourceId) as any

        if (existingSource?.updateImage) {
          existingSource.updateImage({ url, coordinates })
          return
        }

        if (map.getLayer(config.layerId)) {
          map.removeLayer(config.layerId)
        }

        if (map.getSource(config.sourceId)) {
          map.removeSource(config.sourceId)
        }

        map.addSource(config.sourceId, {
          type: "image",
          url,
          coordinates,
        })
        map.addLayer({
          id: config.layerId,
          type: "raster",
          source: config.sourceId,
          paint: {
            "raster-opacity": config.opacity,
          },
        })
      }

      const scheduleArcgisDynamicOverlayRefresh = () => {
        const config = getWebArcgisDynamicOverlayConfig()
        if (!config) return

        if (arcgisOverlayRefreshTimer) {
          window.clearTimeout(arcgisOverlayRefreshTimer)
        }

        arcgisOverlayRefreshTimer = window.setTimeout(() => {
          arcgisOverlayRefreshTimer = null
          refreshArcgisDynamicOverlay()
        }, 150)
      }

      const ensureArcgisFeatureIcon = (imageId: string, color: string, outlineColor: string, icon: ArcgisObjectIcon) => {
        if (map.hasImage(imageId)) return Promise.resolve()

        try {
          map.addImage(imageId, buildArcgisMarkerCanvas(color, outlineColor, icon), { pixelRatio: 2 })
        } catch (error) {
          console.warn("Unable to add ArcGIS object icon", error)
        }

        return Promise.resolve()
      }

      const ensureArcgisFeatureLayers = async () => {
        const config = getWebArcgisFeatureOverlayConfig()
        if (!config || !map.isStyleLoaded()) return []

        await Promise.all(config.layers.flatMap((layerConfig) => (
          ARCGIS_OBJECT_ICONS.map((icon) => {
            const imageId = getArcgisIconImageId(layerConfig.layerPrefix, icon)
            const iconStyle = getArcgisFeatureIconStyle(icon, layerConfig)
            return ensureArcgisFeatureIcon(imageId, iconStyle.color, layerConfig.outlineColor, icon)
          })
        )))

        config.layers.forEach((layerConfig) => {
          const firstFsmLayerId = [
            routeLayerIdRef.current,
            routeEndpointLayerIdRef.current,
            travelHistoryLayerIdRef.current,
          ].find((layerId) => map.getLayer(layerId))
          const sourceId = layerConfig.sourceId
          const fillLayerId = `${layerConfig.layerPrefix}-fill`
          const lineLayerId = `${layerConfig.layerPrefix}-line`
          const pointCircleLayerId = `${layerConfig.layerPrefix}-point-circle`
          const pointLayerId = `${layerConfig.layerPrefix}-point`
          const pointIconExpression = [
            "match",
            ["get", "_fsmArcgisIcon"],
            "building",
            getArcgisIconImageId(layerConfig.layerPrefix, "building"),
            "manhole",
            getArcgisIconImageId(layerConfig.layerPrefix, "manhole"),
            "pole",
            getArcgisIconImageId(layerConfig.layerPrefix, "pole"),
            "cabinet",
            getArcgisIconImageId(layerConfig.layerPrefix, "cabinet"),
            "cable",
            getArcgisIconImageId(layerConfig.layerPrefix, "cable"),
            "node",
            getArcgisIconImageId(layerConfig.layerPrefix, "node"),
            "location",
            getArcgisIconImageId(layerConfig.layerPrefix, "location"),
            "circle",
            getArcgisIconImageId(layerConfig.layerPrefix, "circle"),
            "square",
            getArcgisIconImageId(layerConfig.layerPrefix, "square"),
            getArcgisIconImageId(layerConfig.layerPrefix, layerConfig.icon),
          ]
          const pointIconSizeExpression = ["/", ["to-number", ["get", "_fsmArcgisPointSize"], layerConfig.pointSize], 32]

          if (!map.getSource(sourceId)) {
            map.addSource(sourceId, {
              type: "geojson",
              data: {
                type: "FeatureCollection",
                features: [],
              },
            } as any)
          }

          if (!map.getLayer(fillLayerId)) {
            map.addLayer({
              id: fillLayerId,
              type: "fill",
              source: sourceId,
              minzoom: layerConfig.minZoom,
              maxzoom: layerConfig.maxZoom,
              filter: ["in", ["geometry-type"], ["literal", ["Polygon", "MultiPolygon"]]],
              paint: {
                "fill-color": ["coalesce", ["get", "_fsmArcgisColor"], layerConfig.color],
                "fill-opacity": Math.min(layerConfig.opacity, 0.28),
              },
            } as any, firstFsmLayerId)
          }

          if (!map.getLayer(lineLayerId)) {
            map.addLayer({
              id: lineLayerId,
              type: "line",
              source: sourceId,
              minzoom: layerConfig.minZoom,
              maxzoom: layerConfig.maxZoom,
              filter: ["in", ["geometry-type"], ["literal", ["LineString", "MultiLineString", "Polygon", "MultiPolygon"]]],
              paint: {
                "line-color": ["coalesce", ["get", "_fsmArcgisColor"], layerConfig.color],
                "line-opacity": layerConfig.opacity,
                "line-width": layerConfig.lineWidth,
              },
            } as any, firstFsmLayerId)
          }

          if (!map.getLayer(pointCircleLayerId)) {
            map.addLayer({
              id: pointCircleLayerId,
              type: "circle",
              source: sourceId,
              minzoom: layerConfig.minZoom,
              maxzoom: layerConfig.maxZoom,
              filter: ["in", ["geometry-type"], ["literal", ["Point", "MultiPoint"]]],
              paint: {
                "circle-color": ["coalesce", ["get", "_fsmArcgisColor"], layerConfig.color],
                "circle-opacity": 0,
                "circle-radius": [
                  "max",
                  4,
                  ["/", ["to-number", ["get", "_fsmArcgisPointSize"], layerConfig.pointSize], 2],
                ],
                "circle-stroke-color": layerConfig.outlineColor,
                "circle-stroke-width": 2,
                "circle-stroke-opacity": 0,
              },
            } as any, firstFsmLayerId)
          } else {
            map.setPaintProperty(pointCircleLayerId, "circle-opacity", 0)
            map.setPaintProperty(pointCircleLayerId, "circle-stroke-opacity", 0)
          }

          if (!map.getLayer(pointLayerId)) {
            map.addLayer({
              id: pointLayerId,
              type: "symbol",
              source: sourceId,
              minzoom: layerConfig.minZoom,
              maxzoom: layerConfig.maxZoom,
              filter: ["in", ["geometry-type"], ["literal", ["Point", "MultiPoint"]]],
              layout: {
                "icon-image": pointIconExpression,
                "icon-size": pointIconSizeExpression,
                "icon-allow-overlap": true,
                "icon-ignore-placement": true,
              },
              paint: {
                "icon-opacity": layerConfig.opacity,
              },
            } as any, firstFsmLayerId)
          } else {
            map.setLayoutProperty(pointLayerId, "icon-image", pointIconExpression)
            map.setLayoutProperty(pointLayerId, "icon-size", pointIconSizeExpression)
            map.setLayoutProperty(pointLayerId, "icon-allow-overlap", true)
            map.setLayoutProperty(pointLayerId, "icon-ignore-placement", true)
          }
        })

        return config.layers
      }

      const refreshArcgisFeatureOverlays = async () => {
        const config = getWebArcgisFeatureOverlayConfig()
        if (!config) return

        const zoom = map.getZoom()
        if (!config.layers.some((layerConfig) => zoom >= layerConfig.minZoom && zoom <= layerConfig.maxZoom)) {
          config.layers.forEach((layerConfig) => {
            const source = map.getSource(layerConfig.sourceId) as any
            if (source?.setData) {
              source.setData({ type: "FeatureCollection", features: [] })
            }
          })
          return
        }

        const layerConfigs = await ensureArcgisFeatureLayers()
        if (layerConfigs.length === 0 || !map.isStyleLoaded()) return

        const requestId = ++arcgisFeatureRequestId
        const bounds = map.getBounds()
        const queryBounds = {
          west: bounds.getWest(),
          south: bounds.getSouth(),
          east: bounds.getEast(),
          north: bounds.getNorth(),
        }
        const zoomBucket = Math.floor(zoom * 2) / 2
        const roundedBounds = {
          west: Number(queryBounds.west.toFixed(4)),
          south: Number(queryBounds.south.toFixed(4)),
          east: Number(queryBounds.east.toFixed(4)),
          north: Number(queryBounds.north.toFixed(4)),
        }

        const responses: PromiseSettledResult<{
          layerConfig: typeof layerConfigs[number]
          data: any
        }>[] = []

        for (let index = 0; index < layerConfigs.length; index += config.queryBatchSize) {
          if (requestId !== arcgisFeatureRequestId || !map.isStyleLoaded()) return

          const batch = layerConfigs.slice(index, index + config.queryBatchSize)
          const batchResponses = await Promise.allSettled(batch.map(async (layerConfig) => {
            const cacheKey = [
              layerConfig.layerId,
              zoomBucket,
              roundedBounds.west,
              roundedBounds.south,
              roundedBounds.east,
              roundedBounds.north,
              layerConfig.maxFeatures,
            ].join(":")

            if (arcgisFeatureCache.has(cacheKey)) {
              return {
                layerConfig,
                data: arcgisFeatureCache.get(cacheKey),
              }
            }

            const url = buildWebArcgisFeatureQueryUrl({
              layerId: layerConfig.layerId,
              ...roundedBounds,
              maxFeatures: layerConfig.maxFeatures,
            })
            if (!url) return { layerConfig, data: null }

            const response = await fetch(url, { cache: "no-store" })
            if (!response.ok) {
              throw new Error(`ArcGIS feature layer ${layerConfig.layerId} failed with ${response.status}`)
            }

            return {
              layerConfig,
              data: await response.json().then((data) => {
                if (arcgisFeatureCache.size > 80) {
                  const oldestCacheKey = arcgisFeatureCache.keys().next().value
                  if (oldestCacheKey) {
                    arcgisFeatureCache.delete(oldestCacheKey)
                  }
                }
                arcgisFeatureCache.set(cacheKey, data)
                return data
              }),
            }
          }))

          responses.push(...batchResponses)
        }

        if (requestId !== arcgisFeatureRequestId || !map.isStyleLoaded()) return

        responses.forEach((result) => {
          if (result.status === "rejected") {
            console.warn("Unable to load ArcGIS object layer", result.reason)
            return
          }

          const { layerConfig, data } = result.value
          const source = map.getSource(layerConfig.sourceId) as any
          if (!source?.setData || !data) return

          source.setData({
            type: "FeatureCollection",
            features: Array.isArray(data.features)
              ? data.features.map((feature: any) => decorateArcgisFeature(feature, layerConfig))
              : [],
          })
        })
      }

      const scheduleArcgisFeatureOverlayRefresh = () => {
        const config = getWebArcgisFeatureOverlayConfig()
        if (!config) return

        if (arcgisFeatureRefreshTimer) {
          window.clearTimeout(arcgisFeatureRefreshTimer)
        }

        arcgisFeatureRefreshTimer = window.setTimeout(() => {
          arcgisFeatureRefreshTimer = null
          refreshArcgisFeatureOverlays()
        }, config.refreshDelayMs)
      }

      const handleArcgisIdentifyClick = async (event: any) => {
        const identifyConfig = getWebArcgisIdentifyConfig()
        if (!identifyConfig || !map.isStyleLoaded()) return

        const target = event.originalEvent?.target as HTMLElement | null
        if (target?.closest(".maplibregl-marker") || target?.closest(".maplibregl-ctrl")) return

        const bounds = map.getBounds()
        const canvas = map.getCanvas()
        const url = buildWebArcgisIdentifyUrl({
          lng: event.lngLat.lng,
          lat: event.lngLat.lat,
          west: bounds.getWest(),
          south: bounds.getSouth(),
          east: bounds.getEast(),
          north: bounds.getNorth(),
          width: Math.max(1, Math.round(canvas.clientWidth)),
          height: Math.max(1, Math.round(canvas.clientHeight)),
          tolerance: identifyConfig.tolerance,
        })

        if (!url) return

        const previousCursor = canvas.style.cursor
        canvas.style.cursor = "progress"

        try {
          const response = await fetch(url, { cache: "no-store" })
          if (!response.ok) {
            throw new Error(`ArcGIS identify failed with ${response.status}`)
          }

          const data = await response.json()
          const results = Array.isArray(data.results) ? data.results as ArcgisIdentifyResult[] : []
          new maplibregl.Popup({ closeButton: true, closeOnClick: true, maxWidth: "380px" })
            .setLngLat(event.lngLat)
            .setHTML(buildArcgisIdentifyPopupHtml(results))
            .addTo(map)
        } catch (error) {
          console.warn("Unable to identify ArcGIS feature", error)
          new maplibregl.Popup({ closeButton: true, closeOnClick: true, maxWidth: "320px" })
            .setLngLat(event.lngLat)
            .setHTML(`
              <div class="p-1 text-sm">
                <div class="font-semibold text-slate-950">ArcGIS data unavailable</div>
                <div class="mt-1 text-xs text-slate-600">The SunVizion service did not return feature info for this click.</div>
              </div>
            `)
            .addTo(map)
        } finally {
          canvas.style.cursor = previousCursor
        }
      }

      map.on("load", () => {
        if (!isMounted) return

        map.resize()
        refreshArcgisDynamicOverlay()
        refreshArcgisFeatureOverlays()
        setMapReady(true)
      })

      document.addEventListener("fullscreenchange", handleFullscreenChange)
      map.on("moveend", scheduleArcgisDynamicOverlayRefresh)
      map.on("zoomend", scheduleArcgisDynamicOverlayRefresh)
      map.on("resize", scheduleArcgisDynamicOverlayRefresh)
      map.on("style.load", refreshArcgisFeatureOverlays)
      map.on("moveend", scheduleArcgisFeatureOverlayRefresh)
      map.on("zoomend", scheduleArcgisFeatureOverlayRefresh)
      map.on("resize", scheduleArcgisFeatureOverlayRefresh)
      map.on("click", handleArcgisIdentifyClick)

      map.on("error", (event) => {
        console.warn("MapLibre background failed to load", event.error)
      })

      mapRef.current = map

      requestAnimationFrame(() => map.resize())
      window.setTimeout(() => map.resize(), 300)

      const cleanup = () => {
        if (arcgisOverlayRefreshTimer) {
          window.clearTimeout(arcgisOverlayRefreshTimer)
        }
        if (arcgisFeatureRefreshTimer) {
          window.clearTimeout(arcgisFeatureRefreshTimer)
        }
        document.removeEventListener("fullscreenchange", handleFullscreenChange)
        map.off("moveend", scheduleArcgisDynamicOverlayRefresh)
        map.off("zoomend", scheduleArcgisDynamicOverlayRefresh)
        map.off("resize", scheduleArcgisDynamicOverlayRefresh)
        map.off("style.load", refreshArcgisFeatureOverlays)
        map.off("moveend", scheduleArcgisFeatureOverlayRefresh)
        map.off("zoomend", scheduleArcgisFeatureOverlayRefresh)
        map.off("resize", scheduleArcgisFeatureOverlayRefresh)
        map.off("click", handleArcgisIdentifyClick)
      }

      map.on("remove", cleanup)
    })

    return () => {
      isMounted = false

      if (mapRef.current) {
        mapRef.current.remove()
        mapRef.current = null
      }

      setMapReady(false)
    }
  }, [mapContainerEl])

  const handleFilterSelect = (filter: string) => {
    setSelectedFilter(filter)
    setIsFilterOpen(false)
  }

  const getPriorityColor = (priority: string) => {
    switch (priority) {
      case "urgent":
        return "bg-red-500"
      case "high":
        return "bg-orange-500"
      case "medium":
        return "bg-yellow-500"
      case "low":
        return "bg-green-500"
      default:
        return "bg-gray-500"
    }
  }

  const getStatusColor = (status: string) => {
    switch (status) {
      case "in-progress":
        return "bg-blue-100 text-blue-800"
      case "completed":
        return "bg-green-100 text-green-800"
      case "scheduled":
        return "bg-yellow-100 text-yellow-800"
      case "delayed":
        return "bg-red-100 text-red-800"
      default:
        return "bg-gray-100 text-gray-800"
    }
  }

  const getPriorityText = (priority: string) => {
    return priority.charAt(0).toUpperCase() + priority.slice(1)
  }

  const getStatusText = (status: string) => {
    switch (status) {
      case 'in-progress': return 'In Progress';
      case 'completed': return 'Completed';
      case 'scheduled': return 'Scheduled';
      case 'delayed': return 'Delayed';
      default: return 'Scheduled';
    }
  }

  const getAssignmentStatusColor = (status?: string) => {
    switch (status) {
      case "Assigned":
        return "bg-green-100 text-green-800"
      case "Reassigned":
        return "bg-orange-100 text-orange-800"
      case "Unassigned":
      default:
        return "bg-gray-100 text-gray-700"
    }
  }

  const parseCoordinate = (value: unknown) => {
    if (typeof value === "number") return Number.isFinite(value) ? value : null
    if (typeof value === "string") {
      const parsed = Number(value.trim())
      return Number.isFinite(parsed) ? parsed : null
    }
    return null
  }

  const parseTechnicianLocation = (tech: any): { lat: number; lng: number } | null => {
    const candidates = [
      tech.location,
      tech.current_location,
      tech.live_location,
      tech.last_known_location,
      tech.geo,
      tech.coordinates,
      tech,
    ]

    for (const candidate of candidates) {
      if (!candidate) continue

      if (typeof candidate === "string") {
        try {
          const parsed = JSON.parse(candidate)
          const parsedLocation = parseTechnicianLocation({ location: parsed })
          if (parsedLocation) return parsedLocation
        } catch {
          const parts = candidate.split(",").map((part) => Number(part.trim()))
          if (parts.length >= 2 && Number.isFinite(parts[0]) && Number.isFinite(parts[1])) {
            return { lat: parts[0], lng: parts[1] }
          }
        }
      }

      if (Array.isArray(candidate) && candidate.length >= 2) {
        const first = parseCoordinate(candidate[0])
        const second = parseCoordinate(candidate[1])
        if (first !== null && second !== null) {
          return Math.abs(first) <= 90 ? { lat: first, lng: second } : { lat: second, lng: first }
        }
      }

      if (typeof candidate === "object") {
        const lat = parseCoordinate(candidate.lat ?? candidate.latitude)
        const lng = parseCoordinate(candidate.lng ?? candidate.lon ?? candidate.long ?? candidate.longitude)

        if (lat !== null && lng !== null) {
          return { lat, lng }
        }

        if (Array.isArray(candidate.coordinates) && candidate.coordinates.length >= 2) {
          const lngFromCoordinates = parseCoordinate(candidate.coordinates[0])
          const latFromCoordinates = parseCoordinate(candidate.coordinates[1])
          if (latFromCoordinates !== null && lngFromCoordinates !== null) {
            return { lat: latFromCoordinates, lng: lngFromCoordinates }
          }
        }
      }
    }

    return null
  }

  const parseTaskLocation = (task: any): { lat: number; lng: number } | null => {
    const candidates = [
      task.location,
      task.input_data?.location,
      task.serviceLocation,
      task.task_location,
      task.current_location,
      task.coordinates,
      task,
    ]

    for (const candidate of candidates) {
      if (!candidate) continue

      if (typeof candidate === "string") {
        try {
          const parsed = JSON.parse(candidate)
          const parsedLocation = parseTaskLocation({ location: parsed })
          if (parsedLocation) return parsedLocation
        } catch {
          const parts = candidate.split(",").map((part) => Number(part.trim()))
          if (parts.length >= 2 && Number.isFinite(parts[0]) && Number.isFinite(parts[1])) {
            return { lat: parts[0], lng: parts[1] }
          }
        }
      }

      if (Array.isArray(candidate) && candidate.length >= 2) {
        const first = parseCoordinate(candidate[0])
        const second = parseCoordinate(candidate[1])
        if (first !== null && second !== null) {
          return Math.abs(first) <= 90 ? { lat: first, lng: second } : { lat: second, lng: first }
        }
      }

      if (typeof candidate === "object") {
        const lat = parseCoordinate(candidate.lat ?? candidate.latitude)
        const lng = parseCoordinate(candidate.lng ?? candidate.lon ?? candidate.long ?? candidate.longitude)

        if (lat !== null && lng !== null) {
          return { lat, lng }
        }

        if (Array.isArray(candidate.coordinates) && candidate.coordinates.length >= 2) {
          const lngFromCoordinates = parseCoordinate(candidate.coordinates[0])
          const latFromCoordinates = parseCoordinate(candidate.coordinates[1])
          if (latFromCoordinates !== null && lngFromCoordinates !== null) {
            return { lat: latFromCoordinates, lng: lngFromCoordinates }
          }
        }
      }
    }

    return null
  }

  const technicianLocations = technicians
    .map((tech) => ({
      ...tech,
      coordinates: parseTechnicianLocation(tech),
    }))
    .filter((tech) => tech.coordinates)
    .filter((tech, index, collection) => {
      const coords = tech.coordinates
      if (!coords) return false

      const signature = [
        tech.id || "",
        (tech.name || "").trim().toLowerCase(),
        Number(coords.lat).toFixed(6),
        Number(coords.lng).toFixed(6),
        (tech.specialization || "").trim().toLowerCase(),
      ].join("|")

      return (
        collection.findIndex((candidate) => {
          const candidateCoords = candidate.coordinates
          if (!candidateCoords) return false

          const candidateSignature = [
            candidate.id || "",
            (candidate.name || "").trim().toLowerCase(),
            Number(candidateCoords.lat).toFixed(6),
            Number(candidateCoords.lng).toFixed(6),
            (candidate.specialization || "").trim().toLowerCase(),
          ].join("|")

          return candidateSignature === signature
        }) === index
      )
    })

  const selectedTerritory =
    areas.find((area) => area.id === selectedAreaId)
    || cities.find((city) => city.id === selectedCityId)
    || states.find((state) => state.id === selectedStateId)
    || countries.find((country) => country.id === selectedCountryId)
    || null

  const isWithinSelectedTerritory = (coordinates?: Coordinates | null) => {
    if (!coordinates || !selectedTerritory) return true
    const { min_lng, min_lat, max_lng, max_lat } = selectedTerritory
    if (
      typeof min_lng !== "number"
      || typeof min_lat !== "number"
      || typeof max_lng !== "number"
      || typeof max_lat !== "number"
    ) {
      return true
    }

    return coordinates.lng >= min_lng
      && coordinates.lng <= max_lng
      && coordinates.lat >= min_lat
      && coordinates.lat <= max_lat
  }

  const territoryTechnicianLocations = technicianLocations.filter((tech: any) =>
    isWithinSelectedTerritory(tech.coordinates)
  )

  const escapeHtml = (value: unknown) =>
    String(value ?? "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#039;")

  useEffect(() => {
    if (!mapReady || !mapRef.current) return

    let cancelled = false

    technicianMarkerRefs.current.forEach((marker) => marker.remove())
    technicianMarkerRefs.current = []

    if (mapVisibleTechnicianLocations.length === 0) return

    import("maplibre-gl").then(({ default: maplibregl }) => {
      if (cancelled || !mapRef.current) return

      const bounds = new maplibregl.LngLatBounds()

      mapVisibleTechnicianLocations.forEach((tech: any, index: number) => {
        const coords = tech.coordinates
        if (!coords) return
        const isSelectedTechnician = selectedTechnicianId && tech.id === selectedTechnicianId
        const markerCoords = isSelectedTechnician
          ? coords
          : getDisplayCoordinates(coords, String(tech.id || tech.name || "technician"), index, 95)

        const markerEl = document.createElement("div")
        markerEl.className = `group relative flex h-10 w-10 items-center justify-center rounded-full border-2 text-xs font-bold text-white shadow-lg ${isSelectedTechnician
          ? "border-amber-300 bg-cyan-700 ring-4 ring-amber-300/60"
          : "border-white bg-cyan-600"
          }`
        markerEl.style.zIndex = isSelectedTechnician ? "70" : "30"
        markerEl.addEventListener("mouseenter", () => {
          markerEl.style.zIndex = MARKER_PANEL_Z_INDEX
        })
        markerEl.addEventListener("mouseleave", () => {
          markerEl.style.zIndex = isSelectedTechnician ? "70" : "30"
        })
        markerEl.innerHTML = `
          <span class="absolute inline-flex h-full w-full animate-ping rounded-full bg-cyan-500 opacity-30"></span>
          <span class="relative">${escapeHtml(tech.avatar || tech.name?.substring(0, 2) || "EN")}</span>
          <div class="absolute bottom-full mb-2 hidden min-w-[140px] whitespace-nowrap rounded border bg-white p-2 text-xs font-normal text-black shadow-xl pointer-events-none group-hover:block z-[90]">
            <div class="font-bold text-gray-900">${escapeHtml(tech.name || "Engineer")}</div>
            <div class="text-gray-500">${escapeHtml(tech.specialization || "Field Engineer")}</div>
            <div class="mt-1">
              <span class="rounded-full bg-cyan-100 px-1.5 py-0.5 text-[10px] font-semibold text-cyan-800">Live Location</span>
            </div>
          </div>
        `
        const marker = new maplibregl.Marker({ element: markerEl, anchor: "bottom" })
          .setLngLat([markerCoords.lng, markerCoords.lat])
          .addTo(mapRef.current!)

        technicianMarkerRefs.current.push(marker)
        bounds.extend([markerCoords.lng, markerCoords.lat])
      })

    })

    return () => {
      cancelled = true
      technicianMarkerRefs.current.forEach((marker) => marker.remove())
      technicianMarkerRefs.current = []
    }
  }, [mapReady, technicians, selectedTechnicianId, selectedTerritory, selectedTaskId])

  const mappedTasks = tasks.map((job: any, index: number) => {
    const techId = job.assigned_technician_id || job.assignedTechnicianId || job.assigned_lead_id || "";
    const tech = technicians.find(t => t.id === techId);
    const previousTechId = job.previous_assigned_technician_id || job.previous_technician_id || job.reassigned_from_technician_id || "";
    const previousTech = previousTechId ? technicians.find(t => t.id === previousTechId) : null;
    const rawStatus = String(job.status || "").toLowerCase().replace(/_/g, "-");
    const isCompletedJob = rawStatus === "completed";

    const sla = computeSlaStatus(
      job.scheduled_start || job.scheduledStart,
      job.scheduled_end || job.scheduledEnd,
      job.priority,
      job.created_at || job.createdAt
    );

    let statusFixed =
      isCompletedJob
        ? "completed"
        : rawStatus === "in-progress"
          ? "in-progress"
          : rawStatus === "delayed"
            ? "delayed"
            : rawStatus === "assigned" || rawStatus === "scheduled"
              ? "scheduled"
              : "scheduled";

    const priority = job.priority || "medium";

    return {
      id: job.id || job._id || `task-${index}`,
      title: job.name || (job.id ? job.id.substring(0, 8) : `Task ${index + 1}`),
      address:
        job.location?.address ||
        job.input_data?.location?.address ||
        (parseTaskLocation(job) ? "Mapped location" : "No location"),
      status: statusFixed,
      priority: priority.toLowerCase(),
      assignedTechnicianId: techId,
      previousTechnicianId: previousTechId,
      technician: tech?.name || "Unassigned",
      previousTechnician: previousTech?.name || "",
      company: tech?.specialization || "Vendor",
      eta: job.travel_time_minutes
        ? `${job.travel_time_minutes} min travel`
        : job.estimated_duration
          ? `${job.estimated_duration} mins`
          : "Unknown",
      avatar: tech?.avatar || "UN",
      coordinates: parseTaskLocation(job),
      slaStatus: isCompletedJob || sla.status === "breached" ? "unknown" : sla.status,
      hasLocation: !!parseTaskLocation(job),
    };
  });

  const statCounts = {
    total: mappedTasks.length,
    inProgress: mappedTasks.filter(t => t.status === 'in-progress').length,
    completed: mappedTasks.filter(t => t.status === 'completed').length,
    scheduled: mappedTasks.filter(t => t.status === 'scheduled').length,
    delayed: mappedTasks.filter(t => t.status === 'delayed').length,
  };

  const stats = [
    { title: "Total Tasks", value: statCounts.total.toString(), change: `+0`, changeType: "neutral" },
    { title: "In Progress", value: statCounts.inProgress.toString(), change: `+0`, changeType: "neutral" },
    { title: "Completed", value: statCounts.completed.toString(), change: `+0`, changeType: "neutral" },
    { title: "Scheduled", value: statCounts.scheduled.toString(), change: `+0`, changeType: "neutral" },
    { title: "Delayed", value: statCounts.delayed.toString(), change: `0`, changeType: "neutral" },
  ];

  const filterOptions = [
    { label: "All Tasks", count: statCounts.total },
    { label: "Scheduled", count: statCounts.scheduled },
    { label: "In Progress", count: statCounts.inProgress },
    { label: "Completed", count: statCounts.completed },
    { label: "Delayed", count: statCounts.delayed },
  ];

  const filteredTasks = mappedTasks.filter(t => {
    if (selectedFilter !== "All Tasks" && getStatusText(t.status) !== selectedFilter) return false;
    if (searchQuery && !t.title.toLowerCase().includes(searchQuery.toLowerCase()) && !t.technician.toLowerCase().includes(searchQuery.toLowerCase())) return false;
    if (!isWithinSelectedTerritory(t.coordinates)) return false;
    return true;
  });

  const selectedTask = selectedTaskId
    ? mappedTasks.find((task) => task.id === selectedTaskId) || null
    : null

  const mapVisibleTasks = useMemo(() => (
    selectedTask
      ? mappedTasks.filter((task) => {
        if (task.status === "completed") return false
        if (task.id === selectedTask.id) return true
        if (!selectedTask.assignedTechnicianId) return false
        return task.assignedTechnicianId === selectedTask.assignedTechnicianId
      })
      : filteredTasks
  ), [mappedTasks, filteredTasks, selectedTask])

  const mapVisibleTechnicianLocations = useMemo(() => (
    selectedTask?.assignedTechnicianId
      ? technicianLocations.filter((tech: any) => tech.id === selectedTask.assignedTechnicianId)
      : territoryTechnicianLocations
  ), [technicianLocations, territoryTechnicianLocations, selectedTask?.assignedTechnicianId])

  const selectedTechnician = selectedTask?.assignedTechnicianId
    ? technicianLocations.find((tech: any) => tech.id === selectedTask.assignedTechnicianId) || null
    : null

  const selectedHistoryTechnician = selectedHistoryTechnicianId
    ? technicianLocations.find((tech: any) => tech.id === selectedHistoryTechnicianId) || null
    : null

  const selectedHistoryTechnicianTasks = selectedHistoryTechnicianId
    ? mappedTasks.filter((task) => task.assignedTechnicianId === selectedHistoryTechnicianId)
    : []

  const activeDispatchTechnician =
    selectedHistoryTechnician
    || selectedTechnician
    || (selectedTechnicianId ? technicianLocations.find((tech: any) => tech.id === selectedTechnicianId) : null)
    || territoryTechnicianLocations[0]
    || technicianLocations[0]
    || null

  const activeDispatchTechnicianTasks = activeDispatchTechnician
    ? mappedTasks.filter((task) => task.assignedTechnicianId === activeDispatchTechnician.id)
    : []

  const activeTechnicianTravelPoints = travelHistory.length > 0
    ? travelHistory
    : activeDispatchTechnician?.coordinates
      ? [{
        latitude: Number(activeDispatchTechnician.coordinates.lat),
        longitude: Number(activeDispatchTechnician.coordinates.lng),
        timestamp: new Date().toISOString(),
      }]
      : []

  const activeTechnicianCompletedTasks = activeDispatchTechnicianTasks.filter((task) => task.status === "completed").length
  const activeTechnicianOpenTasks = activeDispatchTechnicianTasks.filter((task) => task.status !== "completed").length
  const activeTechnicianSuccessRate = activeDispatchTechnicianTasks.length > 0
    ? Math.round((activeTechnicianCompletedTasks / activeDispatchTechnicianTasks.length) * 100)
    : 0

  const focusTechnicianOnMap = useCallback((technicianId: string) => {
    const technician = technicianLocations.find((tech: any) => tech.id === technicianId)
    if (!technician?.coordinates || !mapRef.current) return

    setSelectedTechnicianId(technicianId)
    mapRef.current.flyTo({
      center: [technician.coordinates.lng, technician.coordinates.lat],
      zoom: 13,
      duration: 700,
      essential: true,
    })
  }, [technicianLocations])

  const getCenteredDispatchActionPanelPosition = useCallback(() => ({
    x: Math.max(16, Math.round((window.innerWidth - Math.min(720, window.innerWidth - 32)) / 2)),
    y: Math.max(16, Math.round((window.innerHeight - 420) / 2)),
  }), [])

  const getDefaultDispatchActionPanelSize = useCallback(() => ({
    width: Math.min(720, window.innerWidth - 32),
    height: Math.min(520, window.innerHeight - 32),
  }), [])

  const clampDispatchActionPanelSize = useCallback((width: number, height: number) => ({
    width: Math.max(360, Math.min(width, window.innerWidth - 24)),
    height: Math.max(240, Math.min(height, window.innerHeight - 24)),
  }), [])

  const clampDispatchActionPanelPosition = useCallback((x: number, y: number) => {
    const minVisibleWidth = 160
    const minVisibleHeader = 56
    const maxX = Math.max(16, window.innerWidth - minVisibleWidth)
    const maxY = Math.max(16, window.innerHeight - minVisibleHeader)
    return {
      x: Math.max(0, Math.min(x, maxX)),
      y: Math.max(0, Math.min(y, maxY)),
    }
  }, [])

  const handleDispatchActionTabSelect = useCallback((tab: DispatchMapActionTab) => {
    setDispatchMapActionTab((current) => {
      if (current === tab) return null
      setDispatchActionPanelPosition(getCenteredDispatchActionPanelPosition())
      setDispatchActionPanelSize(getDefaultDispatchActionPanelSize())
      return tab
    })
  }, [getCenteredDispatchActionPanelPosition, getDefaultDispatchActionPanelSize])

  const handleDispatchActionPanelPointerDown = useCallback((event: any) => {
    if (event.button !== 0) return
    const currentPosition = dispatchActionPanelPosition || getCenteredDispatchActionPanelPosition()
    dispatchActionDragRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      originX: currentPosition.x,
      originY: currentPosition.y,
    }
    event.currentTarget.setPointerCapture?.(event.pointerId)
  }, [dispatchActionPanelPosition, getCenteredDispatchActionPanelPosition])

  const handleDispatchActionPanelPointerMove = useCallback((event: any) => {
    const drag = dispatchActionDragRef.current
    if (!drag || drag.pointerId !== event.pointerId) return

    setDispatchActionPanelPosition(
      clampDispatchActionPanelPosition(
        drag.originX + event.clientX - drag.startX,
        drag.originY + event.clientY - drag.startY,
      ),
    )
  }, [clampDispatchActionPanelPosition])

  const handleDispatchActionPanelPointerUp = useCallback((event: any) => {
    if (dispatchActionDragRef.current?.pointerId === event.pointerId) {
      dispatchActionDragRef.current = null
    }
    event.currentTarget.releasePointerCapture?.(event.pointerId)
  }, [])

  const handleDispatchActionPanelResizePointerDown = useCallback((event: any, direction: "top" | "right" | "bottom" | "left") => {
    if (event.button !== 0) return
    event.preventDefault()
    event.stopPropagation()

    const currentSize = dispatchActionPanelSize || getDefaultDispatchActionPanelSize()
    const currentPosition = dispatchActionPanelPosition || getCenteredDispatchActionPanelPosition()
    dispatchActionResizeRef.current = {
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      originX: currentPosition.x,
      originY: currentPosition.y,
      originWidth: currentSize.width,
      originHeight: currentSize.height,
      direction,
    }
    event.currentTarget.setPointerCapture?.(event.pointerId)
  }, [
    dispatchActionPanelPosition,
    dispatchActionPanelSize,
    getCenteredDispatchActionPanelPosition,
    getDefaultDispatchActionPanelSize,
  ])

  const handleDispatchActionPanelResizePointerMove = useCallback((event: any) => {
    const resize = dispatchActionResizeRef.current
    if (!resize || resize.pointerId !== event.pointerId) return

    const deltaX = event.clientX - resize.startX
    const deltaY = event.clientY - resize.startY
    let nextX = resize.originX
    let nextY = resize.originY
    let nextWidth = resize.originWidth
    let nextHeight = resize.originHeight

    if (resize.direction === "right") {
      nextWidth = resize.originWidth + deltaX
    }
    if (resize.direction === "left") {
      nextWidth = resize.originWidth - deltaX
      nextX = resize.originX + deltaX
    }
    if (resize.direction === "bottom") {
      nextHeight = resize.originHeight + deltaY
    }
    if (resize.direction === "top") {
      nextHeight = resize.originHeight - deltaY
      nextY = resize.originY + deltaY
    }

    const clampedSize = clampDispatchActionPanelSize(nextWidth, nextHeight)
    if (resize.direction === "left") {
      nextX = resize.originX + resize.originWidth - clampedSize.width
    }
    if (resize.direction === "top") {
      nextY = resize.originY + resize.originHeight - clampedSize.height
    }

    setDispatchActionPanelSize(clampedSize)
    setDispatchActionPanelPosition(clampDispatchActionPanelPosition(nextX, nextY))
  }, [clampDispatchActionPanelPosition, clampDispatchActionPanelSize])

  const handleDispatchActionPanelResizePointerUp = useCallback((event: any) => {
    if (dispatchActionResizeRef.current?.pointerId === event.pointerId) {
      dispatchActionResizeRef.current = null
    }
    event.currentTarget.releasePointerCapture?.(event.pointerId)
  }, [])

  useEffect(() => {
    if (!selectedTask) {
      setRelationshipDetails(null)
      setSelectedTechnicianId(null)
      return
    }

    setSelectedTechnicianId(selectedTask.assignedTechnicianId || null)

    if (selectedTask.status === "completed") {
      setRelationshipDetails({
        taskId: selectedTask.id,
        technicianName: selectedTask.technician || "Completed",
        previousTechnicianName: selectedTask.previousTechnician || undefined,
        distanceKm: null,
        etaMinutes: null,
        assignmentStatus: "Assigned",
        routeCoordinates: [],
        routeSource: "none",
      })
      return
    }

    if (!selectedTask.assignedTechnicianId || !selectedTechnician?.coordinates || !selectedTask.coordinates) {
      setRelationshipDetails({
        taskId: selectedTask.id,
        technicianName: selectedTask.technician || "Unassigned",
        previousTechnicianName: selectedTask.previousTechnician || undefined,
        distanceKm: null,
        etaMinutes: null,
        assignmentStatus: "Unassigned",
        routeCoordinates: [],
        routeSource: "none",
      })
      return
    }

    let cancelled = false
    const techCoords = selectedTechnician.coordinates as Coordinates
    const taskCoords = selectedTask.coordinates as Coordinates
    const fallbackDistanceKm = calculateDistanceKm(techCoords, taskCoords)
    const fallbackEtaMinutes = estimateTravelMinutes(fallbackDistanceKm)
    const assignmentStatus = selectedTask.previousTechnicianId && selectedTask.previousTechnicianId !== selectedTask.assignedTechnicianId
      ? "Reassigned"
      : "Assigned"

    setRelationshipLoading(true)
    setRelationshipDetails({
      taskId: selectedTask.id,
      technicianName: selectedTask.technician,
      previousTechnicianName: selectedTask.previousTechnician || undefined,
      distanceKm: fallbackDistanceKm,
      etaMinutes: fallbackEtaMinutes,
      assignmentStatus,
      routeCoordinates: [
        [techCoords.lng, techCoords.lat],
        [taskCoords.lng, taskCoords.lat],
      ],
      routeSource: "estimated",
    })

    fetchRouteDetails(techCoords, taskCoords)
      .then((route) => {
        if (cancelled) return
        setRelationshipDetails({
          taskId: selectedTask.id,
          technicianName: selectedTask.technician,
          previousTechnicianName: selectedTask.previousTechnician || undefined,
          distanceKm: route.distanceKm,
          etaMinutes: route.etaMinutes,
          assignmentStatus,
          routeCoordinates: connectRouteToMarkers(route.routeCoordinates, techCoords, taskCoords),
          routeSource: "map-api",
        })
      })
      .catch((error) => {
        console.warn("Route lookup failed; using estimated route", error)
      })
      .finally(() => {
        if (!cancelled) setRelationshipLoading(false)
      })

    return () => {
      cancelled = true
    }
  }, [
    selectedTaskId,
    selectedTask?.assignedTechnicianId,
    selectedTask?.previousTechnicianId,
    selectedTask?.coordinates?.lat,
    selectedTask?.coordinates?.lng,
    selectedTechnician?.coordinates?.lat,
    selectedTechnician?.coordinates?.lng,
  ])

  useEffect(() => {
    if (rightPanelMode !== "Technician History" || !selectedHistoryTechnicianId) {
      setTravelHistory((current) => (current.length > 0 ? [] : current))
      setTravelHistoryError((current) => (current ? "" : current))
      setTravelHistoryLoading(false)
      return
    }

    let cancelled = false
    const { startTime, endTime } = getTravelHistoryRangeBounds(
      travelHistoryRange,
      travelHistoryCustomStart,
      travelHistoryCustomEnd,
    )

    setTravelHistoryLoading(true)
    setTravelHistoryError("")
    vendorService
      .fetchTravelHistory(
        selectedHistoryTechnicianId,
        startTime.toISOString(),
        endTime.toISOString(),
        500,
      )
      .then((points) => {
        if (!cancelled) {
          if (points.length > 0) {
            setTravelHistory(points)
            return
          }

          const coordinates = selectedHistoryTechnician?.coordinates
          setTravelHistory(
            coordinates
              ? [{
                latitude: Number(coordinates.lat),
                longitude: Number(coordinates.lng),
                timestamp: new Date().toISOString(),
              }]
              : []
          )
        }
      })
      .catch((error) => {
        if (!cancelled) {
          console.warn("Unable to load technician travel history", error)
          setTravelHistory([])
          setTravelHistoryError("History unavailable")
        }
      })
      .finally(() => {
        if (!cancelled) {
          setTravelHistoryLoading(false)
        }
      })

    return () => {
      cancelled = true
    }
  }, [
    rightPanelMode,
    selectedHistoryTechnicianId,
    selectedHistoryTechnician?.coordinates?.lat,
    selectedHistoryTechnician?.coordinates?.lng,
    travelHistoryRange,
    travelHistoryCustomStart,
    travelHistoryCustomEnd,
  ])

  useEffect(() => {
    setTechnicianContextMenu(null)
    setTechnicianHistoryModalAction(null)
  }, [rightPanelMode])

  useEffect(() => {
    if (!mapReady || !mapRef.current || !selectedTerritory) return

    const { min_lng, min_lat, max_lng, max_lat } = selectedTerritory
    if (
      typeof min_lng !== "number"
      || typeof min_lat !== "number"
      || typeof max_lng !== "number"
      || typeof max_lat !== "number"
    ) {
      return
    }

    import("maplibre-gl").then(({ default: maplibregl }) => {
      if (!mapRef.current) return

      const bounds = new maplibregl.LngLatBounds([min_lng, min_lat], [max_lng, max_lat])
      mapRef.current.fitBounds(bounds, {
        padding: { top: 96, right: 72, bottom: 72, left: 72 },
        maxZoom: 12,
        duration: 650,
      })
    })
  }, [mapReady, selectedTerritory])

  useEffect(() => {
    if (!mapReady || !mapRef.current) return

    let cancelled = false

    taskMarkerRefs.current.forEach((marker) => marker.remove())
    taskMarkerRefs.current = []

    const tasksWithCoordinates = mapVisibleTasks.filter(
      (task): task is typeof task & { coordinates: { lat: number; lng: number } } => Boolean(task.coordinates)
    )
    if (tasksWithCoordinates.length === 0) return

    import("maplibre-gl").then(({ default: maplibregl }) => {
      if (cancelled || !mapRef.current) return

      const bounds = new maplibregl.LngLatBounds()

      tasksWithCoordinates.forEach((task: any, index: number) => {
        const coords = task.coordinates
        if (!coords) return
        const isSelectedTask = selectedTaskId === task.id
        const markerCoords = isSelectedTask
          ? coords
          : getDisplayCoordinates(coords, String(task.id || task.title || "task"), index, 70)

        const markerEl = document.createElement("div")
        markerEl.className = `group relative flex h-8 w-8 items-center justify-center rounded-full text-sm font-bold text-white shadow-lg ${task.status === "delayed"
          ? "animate-pulse bg-red-500"
          : task.status === "completed"
            ? "bg-green-500"
            : task.status === "in-progress"
              ? "bg-blue-500"
              : "bg-orange-500"
          } ${isSelectedTask ? "ring-4 ring-slate-900/25" : ""}`
        markerEl.style.cursor = "pointer"
        markerEl.style.transformOrigin = "bottom center"
        markerEl.style.zIndex = isSelectedTask ? "60" : "20"
        markerEl.addEventListener("click", () => {
          setSelectedTaskId((current) => (current === task.id ? null : task.id))
        })
        markerEl.addEventListener("mouseenter", () => {
          markerEl.style.zIndex = MARKER_PANEL_Z_INDEX
        })
        markerEl.addEventListener("mouseleave", () => {
          markerEl.style.zIndex = isSelectedTask ? "60" : "20"
        })
        markerEl.innerHTML = `
          <div class="absolute inset-0 flex items-center justify-center">
            ${task.status === "delayed"
            ? '<svg xmlns="http://www.w3.org/2000/svg" class="h-4 w-4 animate-bounce" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86 1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" x2="12" y1="9" y2="13"/><line x1="12" x2="12.01" y1="17" y2="17"/></svg>'
            : '<svg xmlns="http://www.w3.org/2000/svg" class="h-4 w-4 animate-bounce" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0"/><circle cx="12" cy="10" r="3"/></svg>'
          }
          </div>
          <div class="absolute bottom-full mb-2 hidden whitespace-nowrap rounded border bg-white p-2 text-xs font-normal text-black shadow-xl pointer-events-none group-hover:block z-[90] min-w-[120px]">
            <div class="font-bold text-gray-900">${escapeHtml(task.title)}</div>
            <div class="text-gray-500">${escapeHtml(task.technician)}</div>
            <div class="mt-1">
              <span class="text-[10px] px-1 py-0 rounded ${task.status === "in-progress"
            ? "bg-blue-100 text-blue-800"
            : task.status === "completed"
              ? "bg-green-100 text-green-800"
              : task.status === "scheduled"
                ? "bg-yellow-100 text-yellow-800"
                : "bg-red-100 text-red-800"
          }">${escapeHtml(getStatusText(task.status))}</span>
            </div>
          </div>
        `

        const marker = new maplibregl.Marker({ element: markerEl, anchor: "bottom" })
          .setLngLat([markerCoords.lng, markerCoords.lat])
          .addTo(mapRef.current!)

        taskMarkerRefs.current.push(marker)
        bounds.extend([markerCoords.lng, markerCoords.lat])
      })

      const nextSignature = tasksWithCoordinates
        .map((task: any) => `${task.id}:${task.coordinates.lng.toFixed(6)},${task.coordinates.lat.toFixed(6)}`)
        .join("|")

      if (!selectedTerritory && nextSignature && nextSignature !== mapAutoFitSignatureRef.current) {
        mapAutoFitSignatureRef.current = nextSignature

        if (tasksWithCoordinates.length === 1) {
          const coords = tasksWithCoordinates[0].coordinates
          mapRef.current.easeTo({
            center: [coords.lng, coords.lat],
            zoom: 13,
            duration: 500,
          })
        } else if (!bounds.isEmpty()) {
          mapRef.current.fitBounds(bounds, {
            padding: { top: 72, right: 72, bottom: 72, left: 72 },
            maxZoom: 12,
            duration: 500,
          })
        }
      }
    })

    return () => {
      cancelled = true
      taskMarkerRefs.current.forEach((marker) => marker.remove())
      taskMarkerRefs.current = []
    }
  }, [mapReady, mapVisibleTasks, selectedTerritory, selectedTaskId])

  useEffect(() => {
    if (!mapReady || !mapRef.current) return

    const map = mapRef.current
    const sourceId = routeSourceIdRef.current
    const layerId = routeLayerIdRef.current
    const endpointSourceId = routeEndpointSourceIdRef.current
    const endpointLayerId = routeEndpointLayerIdRef.current

    const removeRoute = () => {
      if (map.getLayer(endpointLayerId)) {
        map.removeLayer(endpointLayerId)
      }
      if (map.getSource(endpointSourceId)) {
        map.removeSource(endpointSourceId)
      }
      if (map.getLayer(layerId)) {
        map.removeLayer(layerId)
      }
      if (map.getSource(sourceId)) {
        map.removeSource(sourceId)
      }
    }

    if (
      !relationshipDetails?.routeCoordinates?.length
      || relationshipDetails.taskId !== selectedTask?.id
    ) {
      removeRoute()
      return
    }

    const selectedRouteTaskCoords = selectedTask?.coordinates
    const selectedRouteTechnicianCoords = selectedTechnician?.coordinates
    const routeCoordinates = selectedRouteTaskCoords && selectedRouteTechnicianCoords
      ? connectRouteToMarkers(
        relationshipDetails.routeCoordinates,
        selectedRouteTechnicianCoords,
        selectedRouteTaskCoords,
      )
      : relationshipDetails.routeCoordinates

    const routeFeature = {
      type: "Feature" as const,
      geometry: {
        type: "LineString" as const,
        coordinates: routeCoordinates,
      },
      properties: {},
    }
    const endpointFeature = selectedRouteTaskCoords && routeCoordinates.length >= 2
      ? {
        type: "Feature" as const,
        geometry: {
          type: "LineString" as const,
          coordinates: [
            routeCoordinates[Math.max(0, routeCoordinates.length - 2)],
            [selectedRouteTaskCoords.lng, selectedRouteTaskCoords.lat] as [number, number],
          ],
        },
        properties: {},
      }
      : null

    if (map.getSource(sourceId)) {
      const source = map.getSource(sourceId) as any
      source.setData(routeFeature)
      if (map.getLayer(layerId)) {
        map.setPaintProperty(
          layerId,
          "line-color",
          relationshipDetails.assignmentStatus === "Reassigned" ? "#f97316" : "#2563eb"
        )
      }
    } else {
      map.addSource(sourceId, {
        type: "geojson",
        data: routeFeature,
        tolerance: 0,
      })
      map.addLayer({
        id: layerId,
        type: "line",
        source: sourceId,
        layout: {
          "line-cap": "round",
          "line-join": "round",
        },
        paint: {
          "line-color": relationshipDetails.assignmentStatus === "Reassigned" ? "#f97316" : "#2563eb",
          "line-width": 4,
          "line-opacity": 0.85,
        },
      })
    }

    if (endpointFeature) {
      if (map.getSource(endpointSourceId)) {
        const endpointSource = map.getSource(endpointSourceId) as any
        endpointSource.setData(endpointFeature)
      } else {
        map.addSource(endpointSourceId, {
          type: "geojson",
          data: endpointFeature,
          tolerance: 0,
        })
        map.addLayer({
          id: endpointLayerId,
          type: "line",
          source: endpointSourceId,
          layout: {
            "line-cap": "round",
            "line-join": "round",
          },
          paint: {
            "line-color": relationshipDetails.assignmentStatus === "Reassigned" ? "#f97316" : "#2563eb",
            "line-width": 5,
            "line-opacity": 0.95,
          },
        })
      }
      if (map.getLayer(endpointLayerId)) {
        map.setPaintProperty(
          endpointLayerId,
          "line-color",
          relationshipDetails.assignmentStatus === "Reassigned" ? "#f97316" : "#2563eb"
        )
      }
    } else if (map.getLayer(endpointLayerId) || map.getSource(endpointSourceId)) {
      if (map.getLayer(endpointLayerId)) map.removeLayer(endpointLayerId)
      if (map.getSource(endpointSourceId)) map.removeSource(endpointSourceId)
    }

    import("maplibre-gl").then(({ default: maplibregl }) => {
      if (!mapRef.current || routeCoordinates.length < 2) return
      const bounds = new maplibregl.LngLatBounds()
      routeCoordinates.forEach(([lng, lat]) => bounds.extend([lng, lat]))
      if (!bounds.isEmpty()) {
        mapRef.current.fitBounds(bounds, {
          padding: { top: 80, right: 80, bottom: 110, left: 80 },
          maxZoom: 13,
          duration: 450,
        })
      }
    })
  }, [
    mapReady,
    relationshipDetails,
    selectedTask?.id,
    selectedTask?.coordinates?.lat,
    selectedTask?.coordinates?.lng,
    selectedTechnician?.coordinates?.lat,
    selectedTechnician?.coordinates?.lng,
  ])

  useEffect(() => {
    if (!mapReady || !mapRef.current) return

    const map = mapRef.current
    const sourceId = travelHistorySourceIdRef.current
    const layerId = travelHistoryLayerIdRef.current

    const removeTravelHistory = () => {
      if (map.getLayer(layerId)) {
        map.removeLayer(layerId)
      }
      if (map.getSource(sourceId)) {
        map.removeSource(sourceId)
      }
    }

    const shouldShowTravelHistoryRoute =
      rightPanelMode === "Technician History"
      && (
        technicianHistoryAction === "View Travel History"
        || dispatchMapActionTab === "Live"
      )

    if (!shouldShowTravelHistoryRoute) {
      removeTravelHistory()
      return
    }

    let coordinates = travelHistory
      .filter((point) => Number.isFinite(point.latitude) && Number.isFinite(point.longitude))
      .map((point) => [point.longitude, point.latitude] as [number, number])

    if (coordinates.length < 2 && dispatchMapActionTab === "Live" && activeDispatchTechnician?.coordinates) {
      coordinates = [
        [activeDispatchTechnician.coordinates.lng, activeDispatchTechnician.coordinates.lat] as [number, number],
        ...mappedTasks
          .filter((task) => task.assignedTechnicianId === activeDispatchTechnician.id && task.status !== "completed" && task.coordinates)
          .slice(0, 4)
          .map((task) => [task.coordinates.lng, task.coordinates.lat] as [number, number]),
      ]
    }

    if (coordinates.length < 2) {
      removeTravelHistory()
      return
    }

    const historyFeature = {
      type: "Feature" as const,
      geometry: {
        type: "LineString" as const,
        coordinates,
      },
      properties: {},
    }

    if (map.getSource(sourceId)) {
      const source = map.getSource(sourceId) as any
      source.setData(historyFeature)
    } else {
      map.addSource(sourceId, {
        type: "geojson",
        data: historyFeature,
      })
      map.addLayer({
        id: layerId,
        type: "line",
        source: sourceId,
        layout: {
          "line-cap": "round",
          "line-join": "round",
        },
        paint: {
          "line-color": "#0891b2",
          "line-width": 3,
          "line-opacity": 0.55,
          "line-dasharray": [1.5, 1.2],
        },
      })
    }
  }, [
    mapReady,
    rightPanelMode,
    technicianHistoryAction,
    dispatchMapActionTab,
    travelHistory,
    activeDispatchTechnician?.id,
    activeDispatchTechnician?.coordinates?.lat,
    activeDispatchTechnician?.coordinates?.lng,
    mappedTasks,
  ])

  const dispatchActionPortalTarget =
    typeof document !== "undefined"
      ? isActivityMapFullscreen && activityMapWorkspaceRef.current
        ? activityMapWorkspaceRef.current
        : document.body
      : null

  return (
    <ProtectedRoute>
      <AppShell
        title="Field Service Activity Map"
        subtitle="Real-time technician locations and task assignments"
      >
        {/* Stats Cards */}
        <div className="px-6 py-4">
          <div className="grid grid-cols-5 gap-4">
            {stats.map((stat, index) => (
              <Card
                key={index}
                className="bg-white animate-in slide-in-from-bottom duration-500 hover:shadow-lg hover:scale-105 transition-all duration-300 cursor-pointer"
                style={{ animationDelay: `${index * 100}ms` }}
                onClick={() => handleFilterSelect(stat.title === "Total Tasks" ? "All Tasks" : stat.title)}
              >
                <CardContent className="p-4">
                  <div className="flex items-center justify-between">
                    <div>
                      <p className="text-sm font-medium text-gray-600">{stat.title}</p>
                      <p className="text-2xl font-bold text-gray-900 mt-1">
                        {loading && stat.title === "Total Tasks" ? <Loader2 className="w-6 h-6 animate-spin text-orange-500 mt-1" /> : stat.value}
                      </p>
                    </div>
                    {/* Hiding arbitrary changes, but keeping structure for layout */}
                    <div className={`text-sm font-medium opacity-0`}>
                      {stat.change}
                    </div>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        </div>

        {/* Search and Filter Bar */}
        <div className="px-6 py-2 animate-in slide-in-from-left duration-500 delay-300 relative z-0">
          <div className="flex items-center justify-between">
            <div className="flex items-center space-x-4">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 w-4 h-4" />
                <Input
                  placeholder="Search tasks or techs..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="pl-10 w-64 hover:border-orange-300 focus:border-orange-500 transition-colors duration-200"
                />
              </div>
              <div className="relative">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => setIsFilterOpen(!isFilterOpen)}
                  className="hover:bg-orange-50 hover:border-orange-300 transition-colors duration-200 bg-white min-w-[140px] justify-between"
                >
                  <div className="flex items-center">
                    <Filter className="w-4 h-4 mr-2" />
                    {selectedFilter} ({filterOptions.find((f) => f.label === selectedFilter)?.count || 0})
                  </div>
                  <ChevronDown
                    className={`w-4 h-4 ml-2 transition-transform duration-200 ${isFilterOpen ? "rotate-180" : ""}`}
                  />
                </Button>

                {isFilterOpen && (
                  <div className="absolute top-full left-0 mt-2 w-48 bg-white border border-gray-200 rounded-md shadow-lg z-50 opacity-100 transform scale-100">
                    <div className="py-1">
                      {filterOptions.map((option) => (
                        <button
                          key={option.label}
                          onClick={() => handleFilterSelect(option.label)}
                          className="w-full px-4 py-2 text-left text-sm hover:bg-orange-50 flex items-center justify-between transition-colors duration-150"
                        >
                          <span>
                            {option.label} ({option.count})
                          </span>
                          {selectedFilter === option.label && <Check className="w-4 h-4 text-orange-500" />}
                        </button>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            </div>
            <Button
              variant="outline"
              size="sm"
              onClick={handleRefresh}
              className="hover:bg-orange-50 hover:border-orange-300 transition-colors duration-200 bg-transparent"
            >
              <RefreshCw className={`w-4 h-4 mr-2 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </Button>
          </div>
        </div>

        {/* Click outside handler to close dropdown */}
        {isFilterOpen && <div className="fixed inset-0 z-40" onClick={() => setIsFilterOpen(false)} />}

        {/* Main Content */}
        <div className="flex-1 px-6 pb-6 mt-2">
          <div
            ref={activityMapWorkspaceRef}
            className={`activity-map-workspace grid grid-cols-1 md:grid-cols-3 gap-6 h-full min-h-[600px] items-stretch ${isActivityMapFullscreen ? "activity-map-workspace-fullscreen" : ""}`}
          >
            {/* Map Section */}
            <div className="activity-map-pane col-span-1 md:col-span-2 h-[720px] animate-in slide-in-from-left duration-700 delay-200">
              <Card className="h-full overflow-hidden">
                <CardContent className="relative h-full p-0">
                  <div ref={mapFrameRef} className="relative h-full bg-gray-100/50 rounded-b-lg overflow-hidden">
                    <div className="absolute inset-0 bg-gray-100">
                      <div className="absolute left-0 right-0 top-[7rem] bottom-[7.5rem] overflow-hidden">
                        <div className="absolute inset-0 bg-gradient-to-br from-sky-100 via-emerald-50 to-slate-200">
                          <svg className="absolute inset-0 h-full w-full opacity-60" viewBox="0 0 1000 600" preserveAspectRatio="none">
                            <path d="M-40 430 C120 365 230 430 365 382 C508 330 594 400 720 348 C832 302 930 326 1040 270 L1040 640 L-40 640 Z" fill="#9bd3ef" opacity="0.75" />
                            <path d="M-20 40 C120 74 220 44 340 30 C454 18 550 78 675 54 C798 30 890 32 1020 60 L1020 145 C860 120 760 160 632 126 C520 96 454 160 330 128 C220 100 112 138 -20 100 Z" fill="#bde5ad" opacity="0.7" />
                            <g fill="none" strokeLinecap="round" strokeLinejoin="round">
                              <path d="M-30 290 C112 250 228 248 350 280 C486 316 570 300 680 238 C805 168 905 180 1030 205" stroke="#ffffff" strokeWidth="36" />
                              <path d="M-30 290 C112 250 228 248 350 280 C486 316 570 300 680 238 C805 168 905 180 1030 205" stroke="#f6c768" strokeWidth="18" />
                              <path d="M180 -25 C198 80 220 170 268 260 C330 376 410 456 490 625" stroke="#ffffff" strokeWidth="28" />
                              <path d="M180 -25 C198 80 220 170 268 260 C330 376 410 456 490 625" stroke="#dce3ea" strokeWidth="13" />
                              <path d="M590 -25 C560 92 548 190 556 285 C565 398 628 480 700 625" stroke="#ffffff" strokeWidth="28" />
                              <path d="M590 -25 C560 92 548 190 556 285 C565 398 628 480 700 625" stroke="#dce3ea" strokeWidth="13" />
                            </g>
                          </svg>
                        </div>
                        <div
                          ref={setMapContainerNode}
                          className={`absolute inset-0 h-full w-full transition-opacity duration-150 [&_.maplibregl-ctrl-top-right]:right-3 [&_.maplibregl-ctrl-top-right]:top-3 [&_.maplibregl-ctrl-top-right]:z-[120] ${mapReady ? "opacity-100" : "opacity-0"}`}
                        />
                        <div className="absolute inset-0 bg-white/10 pointer-events-none" />

                        {/* Map Markers derived from filtered tasks */}
                        {mapVisibleTasks.filter((task) => !task.coordinates).map((task, idx) => (
                          <div
                            key={task.id}
                            className={`absolute w-8 h-8 rounded-full flex items-center justify-center text-white text-sm font-bold shadow-lg ${task.status === 'delayed' ? 'animate-pulse bg-red-500' : task.status === 'completed' ? 'bg-green-500' : task.status === 'in-progress' ? 'bg-blue-500' : 'bg-orange-500'} hover:scale-125 hover:shadow-xl transition-[transform,box-shadow] duration-300 cursor-pointer group z-10 hover:z-[80]`}
                            style={{
                              top: `${task.top}%`,
                              left: `${task.left}%`,
                              animationDelay: `${idx * 0.2}s`
                            }}
                          >
                            {task.status === 'delayed' ? (
                              <AlertTriangle className="w-4 h-4 animate-bounce" />
                            ) : (
                              <MapPin className="w-4 h-4 animate-bounce" />
                            )}

                            {/* Marker Tooltip */}
                            <div className="absolute bottom-full mb-2 hidden group-hover:block bg-white text-black text-xs font-normal p-2 rounded shadow-xl whitespace-nowrap min-w-[120px] pointer-events-none border z-[90]">
                              <div className="font-bold text-gray-900">{task.title}</div>
                              <div className="text-gray-500">{task.technician}</div>
                              <div className="mt-1"><Badge className={`text-[10px] px-1 py-0 ${getStatusColor(task.status)}`}>{getStatusText(task.status)}</Badge></div>
                            </div>
                          </div>
                        ))}
                      </div>

                      <div className="absolute left-0 right-0 top-0 z-[200] h-[7rem] border-b bg-white/95 px-4 py-3 shadow-sm backdrop-blur-sm">
                        <div className="mb-2 flex items-center justify-between gap-2 text-xs">
                          <div className="flex items-center gap-2">
                            <span className="font-semibold text-slate-700">Territory</span>
                            {territoryLoading && <Loader2 className="h-3 w-3 animate-spin text-orange-500" />}
                          </div>
                          {hasTerritoryFilter && (
                            <Button
                              type="button"
                              variant="ghost"
                              size="icon"
                              onClick={clearTerritoryFilter}
                              title="Clear territory filter"
                              aria-label="Clear territory filter"
                              className="h-6 w-6 rounded-md text-slate-500 hover:bg-orange-50 hover:text-orange-700"
                            >
                              <X className="h-3.5 w-3.5" />
                            </Button>
                          )}
                        </div>
                        <div className="grid grid-cols-1 gap-2 sm:grid-cols-2 md:grid-cols-4">
                          <TerritorySelect
                            label="Country"
                            value={selectedCountryId}
                            options={countries}
                            onChange={setSelectedCountryId}
                          />
                          <TerritorySelect
                            label="State"
                            value={selectedStateId}
                            options={states}
                            onChange={setSelectedStateId}
                            disabled={!selectedCountryId}
                          />
                          <TerritorySelect
                            label="City"
                            value={selectedCityId}
                            options={cities}
                            onChange={setSelectedCityId}
                            disabled={!selectedStateId}
                          />
                          <TerritorySelect
                            label="Area"
                            value={selectedAreaId}
                            options={areas}
                            onChange={setSelectedAreaId}
                            disabled={!selectedCityId}
                          />
                        </div>
                      </div>

                    </div>

                    {loading && (
                      <div className="absolute inset-0 flex items-center justify-center bg-white/35 z-[210] pointer-events-none">
                        <Loader2 className="w-10 h-10 animate-spin text-orange-500" />
                      </div>
                    )}

                    {/* Map Legend */}
                    <div className="absolute bottom-0 left-0 right-0 z-[200] h-[7.5rem] border-t bg-white/95 shadow-[0_-1px_3px_rgba(15,23,42,0.08)]">
                      <div className="flex h-[4.25rem] flex-wrap items-center gap-x-6 gap-y-1 px-4 py-2 text-xs">
                        <div className="min-w-[92px]">
                          <h4 className="text-sm font-semibold leading-tight">Map Legend</h4>
                          <p className="mt-0.5 text-[10px] font-medium uppercase tracking-wide text-gray-500">Status</p>
                        </div>
                        <div className="flex flex-wrap items-center gap-x-5 gap-y-1">
                          <div className="flex items-center whitespace-nowrap">
                            <div className="w-3 h-3 bg-blue-500 rounded-full mr-2 shrink-0"></div>
                            <span>In Progress</span>
                          </div>
                          <div className="flex items-center whitespace-nowrap">
                            <div className="w-3 h-3 bg-green-500 rounded-full mr-2 shrink-0"></div>
                            <span>Completed</span>
                          </div>
                          <div className="flex items-center whitespace-nowrap">
                            <div className="w-3 h-3 bg-orange-500 rounded-full mr-2 shrink-0"></div>
                            <span>Scheduled</span>
                          </div>
                          <div className="flex items-center whitespace-nowrap">
                            <AlertTriangle className="w-3 h-3 text-red-500 mr-2 shrink-0" />
                            <span>Delayed</span>
                          </div>
                        </div>
                      </div>
                      <div className="flex h-[3.25rem] items-center gap-2 border-t border-slate-100 px-4">
                        {DISPATCH_MAP_ACTION_TABS.map((tab) => {
                          const Icon = tab.icon
                          const isActive = dispatchMapActionTab === tab.label
                          return (
                            <button
                              key={tab.label}
                              type="button"
                              onClick={() => handleDispatchActionTabSelect(tab.label)}
                              className={`flex h-9 items-center gap-2 rounded-full px-3 text-sm font-semibold transition-colors ${isActive
                                ? "bg-emerald-50 text-emerald-800 ring-1 ring-emerald-200"
                                : "text-slate-600 hover:bg-slate-50 hover:text-slate-900"
                                }`}
                            >
                              <Icon className="h-4 w-4" />
                              {tab.label}
                            </button>
                          )
                        })}
                      </div>
                    </div>
                    {dispatchMapActionTab && dispatchActionPortalTarget && createPortal(
                      <div
                        className="fixed z-[10000] flex overflow-hidden rounded-lg border border-slate-200 bg-white shadow-2xl"
                        style={{
                          left: dispatchActionPanelPosition?.x ?? getCenteredDispatchActionPanelPosition().x,
                          top: dispatchActionPanelPosition?.y ?? getCenteredDispatchActionPanelPosition().y,
                          width: dispatchActionPanelSize?.width ?? getDefaultDispatchActionPanelSize().width,
                          height: dispatchActionPanelSize?.height ?? getDefaultDispatchActionPanelSize().height,
                          maxWidth: "calc(100vw - 1.5rem)",
                          maxHeight: "calc(100vh - 1.5rem)",
                          flexDirection: "column",
                        }}
                      >
                        <div
                          className="flex cursor-move touch-none select-none items-start justify-between gap-3 border-b px-4 py-3"
                          onPointerDown={handleDispatchActionPanelPointerDown}
                          onPointerMove={handleDispatchActionPanelPointerMove}
                          onPointerUp={handleDispatchActionPanelPointerUp}
                          onPointerCancel={handleDispatchActionPanelPointerUp}
                        >
                          <div>
                            <h3 className="text-base font-semibold text-slate-950">{dispatchMapActionTab}</h3>
                            <p className="text-xs text-slate-500">
                              {dispatchMapActionTab === "Live" && "Live technician tracking and upcoming task view"}
                              {dispatchMapActionTab === "Dispatch" && (activeDispatchTechnician
                                ? `Dispatch queue for ${activeDispatchTechnician.name || "selected technician"}`
                                : "Current dispatch queue for visible technicians"
                              )}
                              {dispatchMapActionTab === "Timeline" && "Technician activity timeline from available history"}
                              {dispatchMapActionTab === "Analyze" && "Technician statistics for the selected timeline"}
                              {dispatchMapActionTab === "Phones" && "Technician contact actions"}
                            </p>
                          </div>
                          <button
                            type="button"
                            onPointerDown={(event) => event.stopPropagation()}
                            onClick={() => setDispatchMapActionTab(null)}
                            className="rounded-md border border-slate-200 bg-white px-2 py-1 text-sm font-semibold text-slate-600 shadow-sm hover:bg-slate-50"
                            aria-label="Close dispatch map action panel"
                          >
                            X
                          </button>
                        </div>
                        <div className="min-h-0 flex-1 overflow-y-auto p-4">
                          {dispatchMapActionTab === "Live" && (
                            <div className="grid gap-3 lg:grid-cols-[1.2fr_0.8fr]">
                              <div className="rounded-lg border border-cyan-100 bg-cyan-50/60 p-3">
                                <div className="mb-3 flex items-center justify-between">
                                  <div>
                                    <p className="text-xs font-semibold uppercase tracking-wide text-cyan-900">Technician Live Track</p>
                                    <p className="text-sm font-semibold text-slate-950">{activeDispatchTechnician?.name || "No technician selected"}</p>
                                  </div>
                                  <Badge className="border-0 bg-cyan-100 text-cyan-800">{activeDispatchTechnician?.status || "active"}</Badge>
                                </div>
                                <div className="grid grid-cols-3 gap-2 text-xs">
                                  <DispatchMetric label="Visible techs" value={territoryTechnicianLocations.length} />
                                  <DispatchMetric label="Open tasks" value={activeTechnicianOpenTasks} />
                                  <DispatchMetric label="GPS points" value={activeTechnicianTravelPoints.length} />
                                </div>
                              </div>
                              <div className="rounded-lg border p-3">
                                <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">Upcoming Tasks</p>
                                <div className="space-y-2">
                                  {activeDispatchTechnicianTasks.filter((task) => task.status !== "completed").slice(0, 4).map((task) => (
                                    <div key={task.id} className="rounded-md bg-slate-50 px-3 py-2 text-xs">
                                      <div className="font-semibold text-slate-900">{task.title}</div>
                                      <div className="truncate text-slate-500">{task.address || task.zone}</div>
                                    </div>
                                  ))}
                                  {activeDispatchTechnicianTasks.filter((task) => task.status !== "completed").length === 0 && (
                                    <div className="rounded-md bg-slate-50 px-3 py-2 text-xs text-slate-500">No upcoming tasks available.</div>
                                  )}
                                </div>
                              </div>
                            </div>
                          )}

                          {dispatchMapActionTab === "Dispatch" && (
                            <div className="space-y-3">
                              <div className="flex items-center justify-between rounded-lg border border-cyan-100 bg-cyan-50/60 px-3 py-2 text-sm">
                                <div className="min-w-0">
                                  <div className="truncate font-semibold text-slate-950">
                                    {activeDispatchTechnician?.name || "No technician selected"}
                                  </div>
                                  <div className="truncate text-xs text-slate-500">
                                    {activeDispatchTechnician?.specialization || "Field Technician"} dispatch details
                                  </div>
                                </div>
                                <Badge className="shrink-0 border-0 bg-cyan-100 px-2 py-0 text-[10px] text-cyan-800">
                                  {activeDispatchTechnicianTasks.length} tasks
                                </Badge>
                              </div>
                              <div className="space-y-2">
                                {activeDispatchTechnicianTasks.map((task) => (
                                  <div key={task.id} className="flex items-center justify-between gap-3 rounded-lg border p-3 text-sm">
                                    <div className="min-w-0">
                                      <div className="truncate font-semibold text-slate-950">{task.title}</div>
                                      <div className="truncate text-xs text-slate-500">{task.technician} • {task.address || task.zone}</div>
                                    </div>
                                    <Badge className={`${getStatusColor(task.status)} shrink-0 border-0 px-2 py-0 text-[10px]`}>
                                      {getStatusText(task.status)}
                                    </Badge>
                                  </div>
                                ))}
                              </div>
                              {activeDispatchTechnicianTasks.length === 0 && (
                                <div className="rounded-lg border border-dashed bg-slate-50 p-4 text-sm text-slate-500">No dispatch tasks assigned to this technician.</div>
                              )}
                            </div>
                          )}

                          {dispatchMapActionTab === "Timeline" && (
                            <div className="grid gap-4 lg:grid-cols-[0.45fr_0.55fr]">
                              <div className="rounded-lg border bg-white p-3">
                                <div className="mb-3 flex items-center gap-2">
                                  <Avatar className="h-10 w-10">
                                    <AvatarFallback className="bg-cyan-100 text-cyan-800 font-bold">
                                      {activeDispatchTechnician?.avatar || "TE"}
                                    </AvatarFallback>
                                  </Avatar>
                                  <div>
                                    <div className="font-semibold text-slate-950">{activeDispatchTechnician?.name || "Technician"}</div>
                                    <div className="text-xs text-slate-500">{activeDispatchTechnician?.specialization || "Field Technician"}</div>
                                  </div>
                                </div>
                                <div className="space-y-3 border-l border-dashed border-slate-300 pl-4 text-xs">
                                  <TimelineRow time="Start" title="Start of working hours" />
                                  {activeTechnicianTravelPoints.slice(-4).map((point, index) => (
                                    <TimelineRow
                                      key={`${point.timestamp}-${index}`}
                                      time={formatHistoryTime(point.timestamp)}
                                      title={index % 2 === 0 ? "Checked in at live location" : "GPS movement recorded"}
                                      detail={`Lat ${Number(point.latitude).toFixed(4)}, Lng ${Number(point.longitude).toFixed(4)}`}
                                    />
                                  ))}
                                  <TimelineRow time="Now" title="Live tracking active" />
                                </div>
                              </div>
                              <div className="rounded-lg border bg-cyan-50/40 p-3">
                                <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-cyan-900">Live Updates</p>
                                <div className="space-y-2">
                                  {activeDispatchTechnicianTasks.slice(0, 4).map((task) => (
                                    <div key={task.id} className="rounded-md border bg-white p-3 text-sm">
                                      <div className="font-semibold text-slate-900">{task.title}</div>
                                      <div className="mt-1 text-xs text-slate-500">{getStatusText(task.status)} • {task.zone}</div>
                                    </div>
                                  ))}
                                </div>
                              </div>
                            </div>
                          )}

                          {dispatchMapActionTab === "Analyze" && (
                            <div className="grid gap-4 lg:grid-cols-[0.45fr_0.55fr]">
                              <div className="rounded-lg border p-3">
                                <div className="mb-3 flex items-center justify-between">
                                  <div>
                                    <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Statistics</p>
                                    <p className="text-sm font-semibold text-slate-950">{activeDispatchTechnician?.name || "Technician"}</p>
                                  </div>
                                  <Badge className="border-0 bg-emerald-100 text-emerald-800">Current</Badge>
                                </div>
                                <div className="grid grid-cols-2 gap-2 text-xs">
                                  <DispatchMetric label="Assigned jobs" value={activeDispatchTechnicianTasks.length} />
                                  <DispatchMetric label="Done" value={activeTechnicianCompletedTasks} />
                                  <DispatchMetric label="Open" value={activeTechnicianOpenTasks} />
                                  <DispatchMetric label="Success rate" value={`${activeTechnicianSuccessRate}%`} />
                                </div>
                              </div>
                              <div className="rounded-lg border bg-slate-50 p-3">
                                <p className="mb-3 text-xs font-semibold uppercase tracking-wide text-slate-500">Job Types</p>
                                <div className="space-y-3">
                                  {["Service", "Repair", "Fiber", "Splicing"].map((label, index) => {
                                    const value = Math.max(12, Math.min(90, (activeDispatchTechnicianTasks.length + index + 1) * 14))
                                    return (
                                      <div key={label}>
                                        <div className="mb-1 flex justify-between text-xs">
                                          <span>{label}</span>
                                          <span>{value}%</span>
                                        </div>
                                        <div className="h-2 rounded-full bg-white">
                                          <div className="h-2 rounded-full bg-cyan-500" style={{ width: `${value}%` }} />
                                        </div>
                                      </div>
                                    )
                                  })}
                                </div>
                              </div>
                            </div>
                          )}

                          {dispatchMapActionTab === "Phones" && (
                            <div className="grid gap-3 sm:grid-cols-2">
                              {territoryTechnicianLocations.slice(0, 8).map((tech: any) => (
                                <div key={tech.id} className="flex items-center justify-between gap-3 rounded-lg border p-3 text-sm">
                                  <div className="flex min-w-0 items-center gap-2">
                                    <Avatar className="h-8 w-8">
                                      <AvatarFallback className="bg-cyan-100 text-cyan-800 text-[11px] font-bold">{tech.avatar || "TE"}</AvatarFallback>
                                    </Avatar>
                                    <div className="min-w-0">
                                      <div className="truncate font-semibold text-slate-950">{tech.name}</div>
                                      <div className="truncate text-xs text-slate-500">{tech.specialization || "Field Technician"}</div>
                                    </div>
                                  </div>
                                  <Badge className="border-0 bg-slate-100 text-slate-700">Call</Badge>
                                </div>
                              ))}
                              {territoryTechnicianLocations.length === 0 && (
                                <div className="rounded-lg border border-dashed bg-slate-50 p-4 text-sm text-slate-500">No technicians available for contact.</div>
                              )}
                            </div>
                          )}
                        </div>
                        <div
                          role="separator"
                          aria-label="Resize panel from top"
                          title="Resize"
                          className="absolute left-3 right-3 top-0 h-2 cursor-ns-resize touch-none hover:bg-orange-400/20"
                          onPointerDown={(event) => handleDispatchActionPanelResizePointerDown(event, "top")}
                          onPointerMove={handleDispatchActionPanelResizePointerMove}
                          onPointerUp={handleDispatchActionPanelResizePointerUp}
                          onPointerCancel={handleDispatchActionPanelResizePointerUp}
                        />
                        <div
                          role="separator"
                          aria-label="Resize panel from right"
                          title="Resize"
                          className="absolute bottom-3 right-0 top-3 w-2 cursor-ew-resize touch-none hover:bg-orange-400/20"
                          onPointerDown={(event) => handleDispatchActionPanelResizePointerDown(event, "right")}
                          onPointerMove={handleDispatchActionPanelResizePointerMove}
                          onPointerUp={handleDispatchActionPanelResizePointerUp}
                          onPointerCancel={handleDispatchActionPanelResizePointerUp}
                        />
                        <div
                          role="separator"
                          aria-label="Resize panel from bottom"
                          title="Resize"
                          className="absolute bottom-0 left-3 right-3 h-2 cursor-ns-resize touch-none hover:bg-orange-400/20"
                          onPointerDown={(event) => handleDispatchActionPanelResizePointerDown(event, "bottom")}
                          onPointerMove={handleDispatchActionPanelResizePointerMove}
                          onPointerUp={handleDispatchActionPanelResizePointerUp}
                          onPointerCancel={handleDispatchActionPanelResizePointerUp}
                        />
                        <div
                          role="separator"
                          aria-label="Resize panel from left"
                          title="Resize"
                          className="absolute bottom-3 left-0 top-3 w-2 cursor-ew-resize touch-none hover:bg-orange-400/20"
                          onPointerDown={(event) => handleDispatchActionPanelResizePointerDown(event, "left")}
                          onPointerMove={handleDispatchActionPanelResizePointerMove}
                          onPointerUp={handleDispatchActionPanelResizePointerUp}
                          onPointerCancel={handleDispatchActionPanelResizePointerUp}
                        />
                      </div>,
                      dispatchActionPortalTarget,
                    )}
                  </div>
                </CardContent>
              </Card>
            </div>

            {/* Right Details Section */}
            <div className="activity-map-pane activity-map-right-pane col-span-1 h-[720px] animate-in slide-in-from-right duration-700 delay-300 flex flex-col">
              <Card className="flex h-full flex-col overflow-hidden">
                <CardHeader className="pb-3 border-b">
                  <div className="flex items-center justify-between">
                    <select
                      value={rightPanelMode}
                      onChange={(event) => setRightPanelMode(event.target.value as RightPanelMode)}
                      className="h-9 rounded-md border border-slate-200 bg-white px-2 text-lg font-semibold text-slate-900 shadow-sm outline-none transition-colors focus:border-orange-400"
                    >
                      <option value="Tasks Overview">Tasks Overview</option>
                      <option value="Technician History">Technician History</option>
                    </select>
                    <Badge variant="secondary">
                      {rightPanelMode === "Tasks Overview" ? filteredTasks.length : territoryTechnicianLocations.length}
                    </Badge>
                  </div>
                  <p className="text-sm text-gray-600">
                    {rightPanelMode === "Tasks Overview"
                      ? "Click on map pins or tasks to view details"
                      : "Selected technician travel history"}
                  </p>
                </CardHeader>
                <CardContent className="min-h-0 flex-1 p-0 overflow-hidden">
                  {rightPanelMode === "Tasks Overview" ? (
                    <div className="h-full overflow-y-auto p-4">
                      {loading ? (
                        <div className="flex items-center justify-center p-8">
                          <Loader2 className="w-6 h-6 animate-spin text-gray-400" />
                        </div>
                      ) : filteredTasks.length === 0 ? (
                        <div className="text-center p-8 text-gray-500">
                          No tasks found matching criteria
                        </div>
                      ) : filteredTasks.map((task, index) => {
                        const isSelected = selectedTaskId === task.id
                        const details = isSelected ? relationshipDetails : null
                        const isCompletedTask = task.status === "completed"
                        const travelEtaLabel =
                          isCompletedTask
                            ? null
                            : isSelected && typeof details?.etaMinutes === "number"
                              ? `${details.etaMinutes} min`
                              : task.eta && task.eta !== "Unknown"
                                ? task.eta
                                : null
                        return (
                          <div
                            key={task.id}
                            onClick={() => setSelectedTaskId((current) => (current === task.id ? null : task.id))}
                            className={`border rounded-lg p-4 mb-3 cursor-pointer hover:shadow-md transition-all duration-300 ${isSelected
                              ? "border-orange-300 bg-orange-50/60 shadow-sm"
                              : "hover:bg-orange-50 hover:border-orange-200"
                              }`}
                          >
                            <div className="flex items-start justify-between mb-2">
                              <div className="flex-1">
                                <h4 className="font-semibold text-sm text-gray-900 mb-0.5 truncate pr-2">{task.title}</h4>
                                <p className="text-[11px] text-gray-500 mb-2 truncate pr-2">{task.address}</p>
                                <div className="flex items-center flex-wrap gap-1.5 mb-3">
                                  <Badge className={`${getStatusColor(task.status)} font-medium border-0 px-2 py-0 text-[10px]`} variant="secondary">
                                    {getStatusText(task.status)}
                                  </Badge>
                                  <Badge className={`text-white ${getPriorityColor(task.priority)} font-medium border-0 px-2 py-0 text-[10px]`}>
                                    {getPriorityText(task.priority)}
                                  </Badge>
                                  {task.slaStatus && task.slaStatus !== "unknown" && (
                                    <Badge className={`font-medium border-0 px-2 py-0 text-[10px] ${slaStatusBadgeClass(task.slaStatus)}`}>
                                      {slaStatusLabel(task.slaStatus)}
                                    </Badge>
                                  )}
                                  {!task.hasLocation && (
                                    <Badge variant="outline" className="text-[10px] px-2 py-0">No location</Badge>
                                  )}
                                </div>
                              </div>
                            </div>
                            <div className="flex items-center justify-between mt-auto">
                              <div className="flex items-center space-x-2">
                                <Avatar className="w-7 h-7">
                                  <AvatarFallback className="text-[10px] bg-gray-100 text-gray-700 font-bold border">
                                    {task.avatar}
                                  </AvatarFallback>
                                </Avatar>
                                <div className="overflow-hidden">
                                  <p className="text-[11px] font-semibold text-gray-900 truncate max-w-[100px]">{task.technician}</p>
                                  <p className="text-[10px] text-gray-500 truncate">{task.company}</p>
                                </div>
                              </div>
                              {travelEtaLabel && (
                                <div className="text-[10px] text-orange-600 font-semibold bg-orange-50 px-2 py-1 rounded">
                                  ETA: {travelEtaLabel}
                                </div>
                              )}
                            </div>
                            {isSelected && (
                              <div className="mt-3 border-t pt-3">
                                {isCompletedTask ? (
                                  <div className="rounded bg-green-50 px-3 py-2 text-[11px] text-green-800">
                                    <div className="mb-1 flex items-center justify-between gap-2">
                                      <span className="font-semibold uppercase tracking-wide">Task Status</span>
                                      <Badge className="border-0 bg-green-100 px-2 py-0 text-[10px] text-green-700">
                                        Done
                                      </Badge>
                                    </div>
                                    <p className="font-medium">
                                      Completed task. Travel ETA and route details are not required.
                                    </p>
                                  </div>
                                ) : (
                                  <>
                                    <div className="mb-2 flex items-center justify-between gap-2">
                                      <span className="text-[11px] font-semibold uppercase tracking-wide text-gray-500">Assignment</span>
                                      <Badge className={`${getAssignmentStatusColor(details?.assignmentStatus)} border-0 px-2 py-0 text-[10px]`}>
                                        {details?.assignmentStatus || "Unassigned"}
                                      </Badge>
                                    </div>
                                    {relationshipLoading && (
                                      <div className="mb-2 flex items-center text-[11px] text-gray-500">
                                        <Loader2 className="mr-1.5 h-3 w-3 animate-spin" />
                                        Updating route details
                                      </div>
                                    )}
                                    <div className="grid grid-cols-2 gap-2 text-[11px]">
                                      <div className="rounded bg-white px-2 py-1.5">
                                        <p className="text-gray-500">Technician</p>
                                        <p className="font-semibold text-gray-900 truncate">{details?.technicianName || task.technician}</p>
                                      </div>
                                      <div className="rounded bg-white px-2 py-1.5">
                                        <p className="text-gray-500">Distance</p>
                                        <p className="font-semibold text-gray-900">
                                          {typeof details?.distanceKm === "number" ? `${details.distanceKm.toFixed(1)} km` : "-"}
                                        </p>
                                      </div>
                                      <div className="rounded bg-white px-2 py-1.5">
                                        <p className="text-gray-500">Route</p>
                                        <p className="font-semibold text-gray-900">
                                          {details?.routeSource === "map-api" ? "Map API" : details?.routeSource === "estimated" ? "Estimated" : "-"}
                                        </p>
                                      </div>
                                    </div>
                                    {details?.assignmentStatus === "Reassigned" && details.previousTechnicianName && (
                                      <div className="mt-2 rounded bg-orange-100 px-2 py-1.5 text-[11px] text-orange-800">
                                        Reassigned from {details.previousTechnicianName} to {details.technicianName}
                                      </div>
                                    )}
                                    {details?.assignmentStatus === "Unassigned" && (
                                      <div className="mt-2 rounded bg-gray-100 px-2 py-1.5 text-[11px] text-gray-700">
                                        No technician is assigned. Route is not drawn.
                                      </div>
                                    )}
                                    {typeof details?.etaMinutes === "number" && details.etaMinutes > SLA_WARNING_MINUTES && (
                                      <div className="mt-2 rounded bg-red-50 px-2 py-1.5 text-[11px] font-medium text-red-700">
                                        SLA warning: ETA is above {SLA_WARNING_MINUTES} minutes
                                      </div>
                                    )}
                                  </>
                                )}
                              </div>
                            )}
                          </div>
                        )
                      })}
                    </div>
                  ) : (
                    <div className="h-full overflow-y-auto p-4">
                      <div className="space-y-3">
                        <div className="space-y-2">
                          {territoryTechnicianLocations.length === 0 ? (
                            <div className="rounded-lg border border-dashed border-slate-200 bg-slate-50 p-4 text-sm text-slate-600">
                              No technicians available.
                            </div>
                          ) : (
                            <>
                              <div className="rounded-md bg-slate-50 px-3 py-2 text-xs text-slate-600">
                                Right-click a technician to open history options.
                              </div>
                              {territoryTechnicianLocations.map((tech: any) => {
                                const isSelectedHistoryTech = selectedHistoryTechnicianId === tech.id
                                const assignedCount = mappedTasks.filter((task) => task.assignedTechnicianId === tech.id).length
                                const openCardContextMenu = (event: any) => {
                                  event.preventDefault()
                                  event.stopPropagation()
                                  setSelectedHistoryTechnicianId(tech.id)
                                  setSelectedTechnicianId(tech.id)
                                  openTechnicianContextMenu(tech.id, event.clientX, event.clientY)
                                }
                                return (
                                  <div
                                    key={tech.id}
                                    onClick={() => {
                                      setSelectedHistoryTechnicianId(tech.id)
                                      setSelectedTechnicianId(tech.id)
                                    }}
                                    onContextMenuCapture={openCardContextMenu}
                                    className={`cursor-pointer select-none rounded-lg border p-3 text-sm transition-all duration-200 ${isSelectedHistoryTech
                                      ? "border-cyan-300 bg-cyan-50 shadow-sm"
                                      : "bg-white hover:border-cyan-200 hover:bg-cyan-50/50"
                                      }`}
                                  >
                                    <div className="flex items-center justify-between gap-2">
                                      <div className="flex min-w-0 items-center gap-2">
                                        <Avatar className="h-8 w-8">
                                          <AvatarFallback className="text-[11px] bg-cyan-100 text-cyan-800 font-bold border">
                                            {tech.avatar || tech.name?.substring(0, 2) || "TE"}
                                          </AvatarFallback>
                                        </Avatar>
                                        <div className="min-w-0">
                                          <p className="truncate font-semibold text-slate-900">{tech.name || "Technician"}</p>
                                          <p className="truncate text-xs text-slate-500">{tech.specialization || "Field Technician"}</p>
                                        </div>
                                      </div>
                                      <div className="flex shrink-0 items-center gap-1">
                                        <Badge className="border-0 bg-slate-100 px-2 py-0 text-[10px] text-slate-700">
                                          {assignedCount} tasks
                                        </Badge>
                                        <Badge className="border-0 bg-cyan-100 px-2 py-0 text-[10px] text-cyan-800">
                                          {tech.status || "active"}
                                        </Badge>
                                      </div>
                                    </div>
                                  </div>
                                )
                              })}
                            </>
                          )}
                        </div>
                      </div>
                    </div>
                  )}
                </CardContent>
                {technicianContextMenu && rightPanelMode === "Technician History" && typeof document !== "undefined" && createPortal(
                  <>
                    <div
                      className="fixed inset-0 z-[9998]"
                      onClick={() => setTechnicianContextMenu(null)}
                      onContextMenu={(event) => {
                        event.preventDefault()
                        setTechnicianContextMenu(null)
                      }}
                    />
                    <div
                      role="menu"
                      aria-label="Technician history actions"
                      className="fixed z-[9999] w-60 overflow-hidden rounded-md border border-slate-200 bg-white py-1 text-sm shadow-2xl"
                      style={{ left: technicianContextMenu.x, top: technicianContextMenu.y }}
                      onContextMenu={(event) => event.preventDefault()}
                      onMouseDown={(event) => event.stopPropagation()}
                    >
                      {TECHNICIAN_HISTORY_ACTIONS.map((action) => (
                        <button
                          key={action}
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            const technicianId = technicianContextMenu.technicianId
                            setSelectedHistoryTechnicianId(technicianId)
                            setSelectedTechnicianId(technicianId)
                            setTechnicianHistoryAction(action)
                            setTechnicianContextMenu(null)
                            if (action === "View Location Map") {
                              setTechnicianHistoryModalAction(null)
                              focusTechnicianOnMap(technicianId)
                            } else {
                              setTechnicianHistoryModalAction(action)
                            }
                          }}
                          className={`w-full px-3 py-2 text-left transition-colors hover:bg-cyan-50 ${technicianHistoryAction === action ? "bg-cyan-50 text-cyan-900" : "text-slate-700"
                            }`}
                        >
                          {action}
                        </button>
                      ))}
                    </div>
                  </>,
                  document.body,
                )}
                {technicianHistoryModalAction && selectedHistoryTechnician && rightPanelMode === "Technician History" && typeof document !== "undefined" && createPortal(
                  <div className="fixed inset-0 z-[10000] flex items-center justify-center bg-black/35 p-4">
                    <div
                      role="dialog"
                      aria-modal="true"
                      aria-label={technicianHistoryModalAction}
                      className="max-h-[82vh] w-full max-w-2xl overflow-hidden rounded-lg border border-slate-200 bg-white shadow-2xl"
                    >
                      <div className="flex items-start justify-between gap-4 border-b px-5 py-4">
                        <div>
                          <h3 className="text-lg font-semibold text-slate-950">{technicianHistoryModalAction}</h3>
                          <p className="text-sm text-slate-500">{selectedHistoryTechnician.name}</p>
                        </div>
                        <button
                          type="button"
                          onClick={() => setTechnicianHistoryModalAction(null)}
                          className="rounded border border-slate-200 bg-white px-2 py-1 text-sm font-semibold text-slate-600 shadow-sm hover:bg-slate-50"
                          aria-label="Close"
                        >
                          X
                        </button>
                      </div>
                      <div className="max-h-[64vh] overflow-y-auto p-5">
                        {technicianHistoryModalAction === "View Travel History" && (
                          <div className="rounded-lg border border-cyan-100 bg-cyan-50/70 p-3">
                            <div className="mb-3 flex items-center justify-between gap-2">
                              <span className="text-xs font-semibold uppercase tracking-wide text-cyan-900">Travel History</span>
                              <select
                                value={travelHistoryRange}
                                onChange={(event) => setTravelHistoryRange(event.target.value as TravelHistoryRange)}
                                className="h-8 rounded-md border border-cyan-200 bg-white px-2 text-xs font-semibold text-cyan-900 outline-none focus:border-cyan-500"
                              >
                                <option value="24h">Last 24h</option>
                                <option value="week">Last week</option>
                                <option value="month">Last month</option>
                                <option value="custom">Custom</option>
                              </select>
                            </div>
                            {travelHistoryRange === "custom" && (
                              <div className="mb-3 grid grid-cols-1 gap-2 sm:grid-cols-2">
                                <label className="text-xs font-medium text-cyan-900">
                                  Start date
                                  <input
                                    type="date"
                                    value={travelHistoryCustomStart}
                                    onChange={(event) => setTravelHistoryCustomStart(event.target.value)}
                                    className="mt-1 h-8 w-full rounded-md border border-cyan-200 bg-white px-2 text-xs text-slate-900 outline-none focus:border-cyan-500"
                                  />
                                </label>
                                <label className="text-xs font-medium text-cyan-900">
                                  End date
                                  <input
                                    type="date"
                                    value={travelHistoryCustomEnd}
                                    onChange={(event) => setTravelHistoryCustomEnd(event.target.value)}
                                    className="mt-1 h-8 w-full rounded-md border border-cyan-200 bg-white px-2 text-xs text-slate-900 outline-none focus:border-cyan-500"
                                  />
                                </label>
                              </div>
                            )}
                            {travelHistoryLoading ? (
                              <div className="flex items-center text-sm text-cyan-800">
                                <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                                Loading {getTravelHistoryRangeLabel(travelHistoryRange).toLowerCase()} movement
                              </div>
                            ) : travelHistoryError ? (
                              <div className="text-sm text-cyan-900">{travelHistoryError}</div>
                            ) : travelHistory.length === 0 ? (
                              <div className="text-sm text-cyan-900">No saved movement yet</div>
                            ) : (
                              <div className="space-y-3">
                                <div className="grid grid-cols-3 gap-2 text-xs">
                                  <div className="rounded bg-white px-3 py-2">
                                    <p className="text-cyan-700">Points</p>
                                    <p className="font-semibold text-cyan-950">{travelHistory.length}</p>
                                  </div>
                                  <div className="rounded bg-white px-3 py-2">
                                    <p className="text-cyan-700">From</p>
                                    <p className="font-semibold text-cyan-950">{formatHistoryTime(travelHistory[0]?.timestamp)}</p>
                                  </div>
                                  <div className="rounded bg-white px-3 py-2">
                                    <p className="text-cyan-700">Latest</p>
                                    <p className="font-semibold text-cyan-950">{formatHistoryTime(travelHistory[travelHistory.length - 1]?.timestamp)}</p>
                                  </div>
                                </div>
                                {travelHistory.slice(-12).reverse().map((point, pointIndex) => (
                                  <div key={`${point.timestamp}-${pointIndex}`} className="rounded border bg-white p-3 text-xs text-slate-600">
                                    <div className="font-semibold text-slate-900">{formatHistoryTime(point.timestamp)}</div>
                                    <div className="mt-1 grid grid-cols-2 gap-2">
                                      <span>Lat: {Number(point.latitude).toFixed(6)}</span>
                                      <span>Lng: {Number(point.longitude).toFixed(6)}</span>
                                    </div>
                                  </div>
                                ))}
                              </div>
                            )}
                          </div>
                        )}

                        {technicianHistoryModalAction === "View Task History" && (
                          <div className="space-y-2 text-sm">
                            {selectedHistoryTechnicianTasks.length === 0 ? (
                              <div className="rounded bg-slate-50 p-3 text-slate-600">No assigned task history found.</div>
                            ) : (
                              selectedHistoryTechnicianTasks.map((task) => (
                                <div key={task.id} className="rounded border p-3">
                                  <div className="font-semibold text-slate-900">{task.title}</div>
                                  <div className="mt-1 text-slate-500">{task.address}</div>
                                  <Badge className={`${getStatusColor(task.status)} mt-2 border-0 px-2 py-0 text-[10px]`}>
                                    {getStatusText(task.status)}
                                  </Badge>
                                </div>
                              ))
                            )}
                          </div>
                        )}

                        {technicianHistoryModalAction === "View Work Logs" && (
                          <HistoryPlaceholder title="Work Logs" body={`${selectedHistoryTechnician.name} has ${selectedHistoryTechnicianTasks.length} task-linked work log entries available from current dispatch data.`} />
                        )}
                        {technicianHistoryModalAction === "View Attendance" && (
                          <HistoryPlaceholder title="Attendance" body={`${selectedHistoryTechnician.name} is marked ${selectedHistoryTechnician.status || "active"} in the current technician feed.`} />
                        )}
                        {technicianHistoryModalAction === "View Performance Summary" && (
                          <HistoryPlaceholder title="Performance Summary" body={`${selectedHistoryTechnicianTasks.length} active dispatch task(s) are currently linked to this technician.`} />
                        )}
                        {technicianHistoryModalAction === "View Activity Timeline" && (
                          <HistoryPlaceholder title="Activity Timeline" body="Recent GPS samples, assigned tasks, and map activity are summarized here as data becomes available." />
                        )}
                      </div>
                    </div>
                  </div>,
                  document.body,
                )}
              </Card>
            </div>
          </div>
        </div>
        <style>{`
          .activity-map-workspace:fullscreen,
          .activity-map-workspace:-webkit-full-screen,
          .activity-map-workspace.activity-map-workspace-fullscreen {
            width: 100vw;
            height: 100vh;
            min-height: 100vh;
            display: grid !important;
            grid-template-columns: minmax(0, 2fr) minmax(320px, 1fr);
            gap: 1.5rem;
            align-items: stretch;
            overflow: hidden;
            background: #f8fafc;
            padding: 1rem;
          }

          .activity-map-workspace:fullscreen .activity-map-pane,
          .activity-map-workspace:-webkit-full-screen .activity-map-pane,
          .activity-map-workspace.activity-map-workspace-fullscreen .activity-map-pane {
            height: calc(100vh - 2rem);
            min-height: 0;
          }

          .activity-map-workspace:fullscreen .activity-map-pane:first-child,
          .activity-map-workspace:-webkit-full-screen .activity-map-pane:first-child,
          .activity-map-workspace.activity-map-workspace-fullscreen .activity-map-pane:first-child {
            grid-column: 1 / span 1;
            min-width: 0;
          }

          .activity-map-workspace:fullscreen .activity-map-right-pane,
          .activity-map-workspace:-webkit-full-screen .activity-map-right-pane,
          .activity-map-workspace.activity-map-workspace-fullscreen .activity-map-right-pane {
            display: flex !important;
            grid-column: 2 / span 1;
            min-width: 320px;
            max-width: 460px;
            opacity: 1 !important;
            transform: none !important;
            visibility: visible !important;
          }

          .activity-map-workspace:fullscreen .maplibregl-map,
          .activity-map-workspace:-webkit-full-screen .maplibregl-map,
          .activity-map-workspace.activity-map-workspace-fullscreen .maplibregl-map {
            height: 100%;
          }

          .activity-map-fullscreen-button {
            display: flex !important;
            align-items: center;
            justify-content: center;
            background-image: none !important;
          }

          .activity-map-fullscreen-button svg {
            width: 20px;
            height: 20px;
            fill: none;
            stroke: #1f2937;
            stroke-width: 2.5;
            stroke-linecap: round;
            stroke-linejoin: round;
          }
        `}</style>
      </AppShell>
    </ProtectedRoute>
  )
}

function TerritorySelect({
  label,
  value,
  options,
  onChange,
  disabled = false,
}: {
  label: string
  value: string
  options: TerritoryOption[]
  onChange: (value: string) => void
  disabled?: boolean
}) {
  const [query, setQuery] = useState("")
  const [isOpen, setIsOpen] = useState(false)
  const selectedOption = options.find((option) => option.id === value)
  const trimmedQuery = query.trim()
  const isShowingSelectedValue = Boolean(selectedOption && trimmedQuery === selectedOption.name)
  const filteredOptions = trimmedQuery && !isShowingSelectedValue
    ? options.filter((option) => option.name.toLowerCase().includes(query.trim().toLowerCase()))
    : options
  const noDataLabel = disabled ? `Select parent first` : "No data available"
  const placeholder = disabled ? noDataLabel : `Search ${label.toLowerCase()}`

  useEffect(() => {
    setQuery(selectedOption?.name ?? "")
  }, [selectedOption?.name])

  const handleSelect = (option: TerritoryOption) => {
    onChange(option.id)
    setQuery(option.name)
    setIsOpen(false)
  }

  const handleClear = () => {
    onChange("")
    setQuery("")
    setIsOpen(options.length > 0)
  }

  return (
    <label className="relative min-w-0 space-y-1">
      <span className="block text-[11px] font-medium uppercase tracking-wide text-slate-500">{label}</span>
      <div className="relative">
        <Input
          value={query}
          onChange={(event) => {
            setQuery(event.target.value)
            setIsOpen(true)
          }}
          onFocus={(event) => {
            if (!disabled && options.length > 0) setIsOpen(true)
            event.currentTarget.select()
          }}
          onBlur={() => {
            window.setTimeout(() => {
              setIsOpen(false)
              setQuery(options.find((option) => option.id === value)?.name ?? "")
            }, 120)
          }}
          placeholder={placeholder}
          disabled={disabled || options.length === 0}
          className="h-9 rounded-md border-slate-200 bg-white py-2 pl-2 pr-14 text-xs font-medium text-slate-900 shadow-sm disabled:cursor-not-allowed disabled:bg-slate-100 disabled:text-slate-400"
        />
        {value && !disabled && (
          <button
            type="button"
            aria-label={`Clear ${label.toLowerCase()}`}
            title={`Clear ${label.toLowerCase()}`}
            onMouseDown={(event) => event.preventDefault()}
            onClick={handleClear}
            className="absolute right-7 top-1/2 flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded text-slate-400 hover:bg-slate-100 hover:text-slate-700"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        )}
        <ChevronDown className="pointer-events-none absolute right-2 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
        {isOpen && (
          <div className="absolute left-0 right-0 top-[calc(100%+0.25rem)] z-[260] max-h-56 overflow-y-auto rounded-md border border-slate-200 bg-white py-1 text-xs shadow-lg">
            {filteredOptions.length === 0 ? (
              <div className="px-3 py-2 text-slate-500">No data available</div>
            ) : (
              filteredOptions.map((option) => (
                <button
                  key={option.id}
                  type="button"
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => handleSelect(option)}
                  className={`flex w-full items-center justify-between gap-2 px-3 py-2 text-left hover:bg-orange-50 ${option.id === value ? "font-semibold text-orange-700" : "text-slate-800"
                    }`}
                >
                  <span className="truncate">{option.name}</span>
                  {option.id === value && <Check className="h-3.5 w-3.5 shrink-0" />}
                </button>
              ))
            )}
          </div>
        )}
      </div>
    </label>
  )
}

function HistoryPlaceholder({ title, body }: { title: string; body: string }) {
  return (
    <div className="rounded-lg border bg-slate-50 p-3 text-sm">
      <div className="font-semibold text-slate-900">{title}</div>
      <p className="mt-1 text-xs leading-5 text-slate-600">{body}</p>
    </div>
  )
}

function DispatchMetric({ label, value }: { label: string; value: string | number }) {
  return (
    <div className="rounded-md bg-white px-3 py-2">
      <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className="mt-1 text-base font-semibold text-slate-950">{value}</p>
    </div>
  )
}

function TimelineRow({ time, title, detail }: { time: string; title: string; detail?: string }) {
  return (
    <div className="relative">
      <span className="absolute -left-[1.35rem] top-1 h-2.5 w-2.5 rounded-full bg-cyan-500 ring-4 ring-white" />
      <div className="flex items-start gap-2">
        <span className="w-16 shrink-0 font-semibold text-slate-500">{time}</span>
        <div>
          <div className="font-semibold text-slate-900">{title}</div>
          {detail && <div className="mt-0.5 text-slate-500">{detail}</div>}
        </div>
      </div>
    </div>
  )
}
