import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
    ActivityIndicator,
    Alert,
    Linking,
    LogBox,
    Modal,
    Platform,
    Pressable,
    RefreshControl,
    ScrollView,
    StyleSheet,
    Text,
    TextInput,
    TouchableOpacity,
    View,
} from 'react-native';
import { FontAwesome5, Ionicons } from '@expo/vector-icons';
import { useFocusEffect, useNavigation, useRoute } from '@react-navigation/native';
import * as Location from 'expo-location';
import {
    Camera,
    GeoJSONSource,
    Layer,
    Map,
    Marker,
} from '@maplibre/maplibre-react-native';
import type { CameraRef } from '@maplibre/maplibre-react-native';

import { Task, TaskStatus } from '../../../domain/entities/Task';
import { taskService } from '../../../data/api/taskService';
import { mockTaskService } from '../../../data/mock/MockTaskService';
import { isMockMode } from '../../../data/api/apiClient';
import { resolveTechnicianTaskId } from '../../../data/api/technicianIdentity';
import { userRepository } from '../../../data/repositories_impl/UserRepositoryImpl';
import {
    buildMobileArcgisFeatureQueryUrl,
    type ArcgisMobileFeatureLayerConfig,
    type ArcgisMobileObjectIcon,
    getMobileArcgisFeatureOverlayConfig,
    getMobileMapStyles,
} from '../../../config/mapProvider';
import { useAuth } from '../../navigation/AuthContext';

LogBox.ignoreLogs([
    'MapLibre Native [ERROR]',
    '[Style]: Failed to load tile',
    'Unable to resolve host',
]);

const DEFAULT_CENTER: [number, number] = [-122.4194, 37.7749];
const DEFAULT_ZOOM = 12;
const MIN_ZOOM = 8;
const MAX_ZOOM = 18;
const LIVE_REFRESH_MS = 5000;
const MAP_STYLES = getMobileMapStyles();
const ARCGIS_FEATURE_OVERLAY_CONFIG = getMobileArcgisFeatureOverlayConfig();
type MapLayerKey = keyof typeof MAP_STYLES;
type ArcgisFeatureCollections = Record<number, any>;
type ArcgisPointMarker = {
    id: string;
    coordinate: RoutePoint;
};

function getEventBearing(event: any): number | null {
    const candidates = [
        event?.nativeEvent?.bearing,
        event?.properties?.bearing,
        event?.geometry?.bearing,
    ];
    const bearing = candidates.find((value) => typeof value === 'number' && Number.isFinite(value));
    return typeof bearing === 'number' ? bearing : null;
}

function normalizeBearing(value: number): number {
    const normalized = value % 360;
    return normalized < 0 ? normalized + 360 : normalized;
}

function extractMapCenter(event: any): RoutePoint | null {
    const candidates = [
        event?.nativeEvent?.centerCoordinate,
        event?.nativeEvent?.center,
        event?.nativeEvent?.geometry?.coordinates,
        event?.geometry?.coordinates,
        event?.properties?.center,
    ];

    for (const candidate of candidates) {
        if (
            Array.isArray(candidate) &&
            candidate.length >= 2 &&
            typeof candidate[0] === 'number' &&
            typeof candidate[1] === 'number' &&
            Number.isFinite(candidate[0]) &&
            Number.isFinite(candidate[1])
        ) {
            return [candidate[0], candidate[1]];
        }
    }

    return null;
}

function buildBboxFromCenter(center: RoutePoint, zoom: number) {
    const safeZoom = Math.max(1, Math.min(MAX_ZOOM, zoom));
    const lngSpan = Math.max(0.002, 360 / Math.pow(2, safeZoom - 1.4));
    const latSpan = Math.max(0.002, lngSpan * 0.65);

    return {
        west: center[0] - lngSpan / 2,
        south: center[1] - latSpan / 2,
        east: center[0] + lngSpan / 2,
        north: center[1] + latSpan / 2,
    };
}

function getArcgisFeaturePointCoordinates(feature: any): RoutePoint[] {
    const geometry = feature?.geometry;
    if (!geometry) return [];

    if (
        geometry.type === 'Point' &&
        Array.isArray(geometry.coordinates) &&
        typeof geometry.coordinates[0] === 'number' &&
        typeof geometry.coordinates[1] === 'number'
    ) {
        return [[geometry.coordinates[0], geometry.coordinates[1]]];
    }

    if (geometry.type === 'MultiPoint' && Array.isArray(geometry.coordinates)) {
        return geometry.coordinates
            .filter((coordinate: any) => (
                Array.isArray(coordinate) &&
                typeof coordinate[0] === 'number' &&
                typeof coordinate[1] === 'number'
            ))
            .map((coordinate: [number, number]) => [coordinate[0], coordinate[1]]);
    }

    return [];
}

function getArcgisFeatureKey(feature: any, index: number) {
    const properties = feature?.properties ?? {};
    return String(feature?.id ?? properties.OBJECTID ?? properties.objectid ?? properties.FID ?? index);
}

function getArcgisObjectIconName(icon: ArcgisMobileObjectIcon): keyof typeof FontAwesome5.glyphMap {
    switch (icon) {
        case 'building':
            return 'home';
        case 'manhole':
            return 'dot-circle';
        case 'pole':
            return 'broadcast-tower';
        case 'cabinet':
            return 'server';
        case 'cable':
            return 'project-diagram';
        case 'node':
            return 'sitemap';
        case 'location':
        case 'pin':
            return 'map-marker-alt';
        case 'square':
            return 'square';
        case 'circle':
        default:
            return 'circle';
    }
}

function ArcgisObjectMarkerIcon({ layerConfig }: { layerConfig: ArcgisMobileFeatureLayerConfig }) {
    const iconName = getArcgisObjectIconName(layerConfig.icon);
    const iconSize = Math.max(11, Math.round(layerConfig.pointRadius * 2.3));

    return (
        <View
            pointerEvents="none"
            style={[
                styles.arcgisObjectMarker,
                {
                    width: iconSize + 6,
                    height: iconSize + 6,
                },
            ]}
        >
            <FontAwesome5
                name={iconName}
                size={iconSize + 3}
                color={layerConfig.outlineColor}
                solid
                style={styles.arcgisObjectMarkerOutline}
            />
            <FontAwesome5
                name={iconName}
                size={iconSize}
                color={layerConfig.color}
                solid
                style={styles.arcgisObjectMarkerFill}
            />
        </View>
    );
}

function ArcgisFeatureLayers({
    idPrefix,
    collections,
}: {
    idPrefix: string;
    collections: ArcgisFeatureCollections;
}) {
    if (!ARCGIS_FEATURE_OVERLAY_CONFIG) return null;

    return (
        <>
            {ARCGIS_FEATURE_OVERLAY_CONFIG.layers.map((layerConfig) => {
                const data = collections[layerConfig.layerId] ?? {
                    type: 'FeatureCollection',
                    features: [],
                };
                const sourceId = `${idPrefix}-${layerConfig.sourceId}`;
                const pointMarkers: ArcgisPointMarker[] = Array.isArray(data.features)
                    ? data.features.flatMap((feature: any, featureIndex: number) => (
                        getArcgisFeaturePointCoordinates(feature).map((coordinate, coordinateIndex) => ({
                            coordinate,
                            id: `${sourceId}-${getArcgisFeatureKey(feature, featureIndex)}-${coordinateIndex}`,
                        }))
                    ))
                    : [];

                return (
                    <React.Fragment key={sourceId}>
                        <GeoJSONSource id={sourceId} data={data}>
                            <Layer
                                id={`${sourceId}-fill`}
                                type="fill"
                                source={sourceId}
                                filter={['in', ['geometry-type'], ['literal', ['Polygon', 'MultiPolygon']]]}
                                paint={{
                                    'fill-color': layerConfig.color,
                                    'fill-opacity': Math.min(layerConfig.opacity, 0.28),
                                }}
                            />
                            <Layer
                                id={`${sourceId}-line`}
                                type="line"
                                source={sourceId}
                                filter={['in', ['geometry-type'], ['literal', ['LineString', 'MultiLineString', 'Polygon', 'MultiPolygon']]]}
                                paint={{
                                    'line-color': layerConfig.color,
                                    'line-opacity': layerConfig.opacity,
                                    'line-width': layerConfig.lineWidth,
                                }}
                            />
                        </GeoJSONSource>
                        {pointMarkers.map((marker) => (
                            <Marker
                                id={marker.id}
                                key={marker.id}
                                lngLat={marker.coordinate}
                                anchor="center"
                            >
                                <ArcgisObjectMarkerIcon layerConfig={layerConfig} />
                            </Marker>
                        ))}
                    </React.Fragment>
                );
            })}
        </>
    );
}

function MapControlButton({
    icon,
    onPress,
    active,
    children,
}: {
    icon?: keyof typeof Ionicons.glyphMap;
    onPress: () => void;
    active?: boolean;
    children?: React.ReactNode;
}) {
    return (
        <Pressable style={[styles.mapToolButton, active && styles.mapToolButtonActive]} onPress={onPress}>
            {children ?? (icon ? <Ionicons name={icon} size={18} color={active ? '#ffffff' : '#0f172a'} /> : null)}
        </Pressable>
    );
}

function NorthArrow({ bearing }: { bearing: number }) {
    return (
        <View style={{ transform: [{ rotate: `${-normalizeBearing(bearing)}deg` }] }}>
            <Ionicons name="navigate" size={18} color="#0f172a" />
        </View>
    );
}

type TaskMapFilter = 'all' | 'live' | 'pending' | 'done' | TaskStatus;
type MapSelection = {
    kind: 'technician' | 'task' | 'location';
    title: string;
    subtitle?: string;
    distanceLabel?: string;
    statusLabel: string;
    statusColor: string;
};

const TASK_FILTERS: Array<{ key: TaskMapFilter; label: string }> = [
    { key: 'all', label: 'All Tasks' },
    { key: 'pending', label: 'Scheduled' },
    { key: 'live', label: 'In Progress' },
    { key: 'assigned', label: 'Assigned' },
    { key: 'on_hold', label: 'On Hold' },
    { key: 'rejected', label: 'Delayed' },
    { key: 'completed', label: 'Completed' },
];

const TECHNICIAN_MARKER_COLOR = '#7c2d12';
const TECHNICIAN_MARKER_CLOSE_COLOR = '#ffffff';
const TECHNICIAN_MARKER_ICON_DARK = '#111827';

type RoutePoint = [number, number];
type LocatedTask = Task & { location: NonNullable<Task['location']> };
type RoadRouteResult = { coordinates: RoutePoint[]; distanceMeters: number | null };
type DisplayTaskStatus = TaskStatus | 'delayed';
type TaskRouteLabel = {
    id: string;
    title: string;
    coordinate: RoutePoint;
    distanceLabel: string;
};

function hasLocation(task: Task): task is LocatedTask {
    return (
        typeof task.location?.latitude === 'number' &&
        typeof task.location?.longitude === 'number' &&
        Number.isFinite(task.location.latitude) &&
        Number.isFinite(task.location.longitude)
    );
}

function sortForRoute(tasks: LocatedTask[]): LocatedTask[] {
    return [...tasks].sort((a, b) => {
        const aTime = a.scheduledStart ? new Date(a.scheduledStart).getTime() : Number.MAX_SAFE_INTEGER;
        const bTime = b.scheduledStart ? new Date(b.scheduledStart).getTime() : Number.MAX_SAFE_INTEGER;
        return aTime - bTime || a.title.localeCompare(b.title);
    });
}

function sortForCheckRoute(tasks: LocatedTask[]): LocatedTask[] {
    const rank = (status: TaskStatus) => {
        if (status === 'in_progress' || status === 'accepted' || status === 'traveling' || status === 'arrived') return 0;
        if (status === 'scheduled' || status === 'assigned') return 1;
        return 2;
    };

    return [...tasks].sort((a, b) => {
        const statusRank = rank(a.status) - rank(b.status);
        if (statusRank !== 0) return statusRank;
        const aTime = a.scheduledStart ? new Date(a.scheduledStart).getTime() : Number.MAX_SAFE_INTEGER;
        const bTime = b.scheduledStart ? new Date(b.scheduledStart).getTime() : Number.MAX_SAFE_INTEGER;
        return aTime - bTime || a.title.localeCompare(b.title);
    });
}

const ON_HOLD_DELAY_MS = 24 * 60 * 60 * 1000;

function isDelayedTask(task: Pick<Task, 'status' | 'updatedAt'>): boolean {
    if (task.status !== 'on_hold') return false;
    const updatedAt = new Date(task.updatedAt).getTime();
    return Number.isFinite(updatedAt) && Date.now() - updatedAt > ON_HOLD_DELAY_MS;
}

function getDisplayStatus(task: Pick<Task, 'status' | 'updatedAt'>): DisplayTaskStatus {
    return isDelayedTask(task) ? 'delayed' : task.status;
}

function getStatusLabel(status: DisplayTaskStatus): string {
    if (status === 'delayed') return 'Delayed';
    if (status === 'traveling') return 'Traveling';
    if (status === 'arrived') return 'Arrived';
    if (status === 'accepted' || status === 'in_progress') return 'In Progress';
    if (status === 'assigned' || status === 'scheduled') return 'Scheduled';
    if (status === 'rejected') return 'Rejected';
    if (status === 'completed') return 'Completed';
    return status.replace(/_/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase());
}

function getStatusColor(status: DisplayTaskStatus): string {
    const colors: Record<DisplayTaskStatus, string> = {
        unassigned: '#64748b',
        assigned: '#f97316',
        accepted: '#0ea5e9',
        rejected: '#ef4444',
        scheduled: '#f97316',
        traveling: '#0284c7',
        arrived: '#0f766e',
        in_progress: '#0ea5e9',
        on_hold: '#f59e0b',
        delayed: '#7c3aed',
        completed: '#16a34a',
    };
    return colors[status] ?? '#64748b';
}

function getPriorityColor(priority: Task['priority']): string {
    const colors: Record<Task['priority'], string> = {
        low: '#16a34a',
        medium: '#2563eb',
        high: '#f97316',
        urgent: '#dc2626',
    };
    return colors[priority] ?? '#64748b';
}

function formatDate(value?: string): string {
    if (!value) return 'No schedule';
    return new Date(value).toLocaleString([], { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
}

function buildStats(tasks: Task[]) {
    return {
        total: tasks.length,
        live: tasks.filter((task) =>
            task.status === 'accepted'
            || task.status === 'traveling'
            || task.status === 'arrived'
            || task.status === 'in_progress').length,
        pending: tasks.filter((task) => task.status === 'assigned' || task.status === 'scheduled').length,
        onHold: tasks.filter((task) => task.status === 'on_hold' && !isDelayedTask(task)).length,
        delayed: tasks.filter(isDelayedTask).length,
        done: tasks.filter((task) => task.status === 'completed').length,
    };
}

function canShowOnRoute(task: Task): boolean {
    return task.status === 'accepted' || task.status === 'in_progress' || task.status === 'assigned' || task.status === 'scheduled' || task.status === 'on_hold';
}

function toRadians(value: number): number {
    return (value * Math.PI) / 180;
}

function distanceKm(from: RoutePoint | null, task?: LocatedTask): number | null {
    if (!from || !task?.location) return null;
    const [fromLng, fromLat] = from;
    const toLat = task.location.latitude;
    const toLng = task.location.longitude;
    const dLat = toRadians(toLat - fromLat);
    const dLng = toRadians(toLng - fromLng);
    const a =
        Math.sin(dLat / 2) ** 2 +
        Math.cos(toRadians(fromLat)) * Math.cos(toRadians(toLat)) * Math.sin(dLng / 2) ** 2;
    return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function formatDistance(value: number | null): string {
    if (value == null) return 'Waiting for GPS';
    if (value < 1) return `${Math.round(value * 1000)} m`;
    return `${value.toFixed(1)} km`;
}

function parseSearchCoordinate(query: string): RoutePoint | null {
    const match = query.trim().match(/^\s*(-?\d+(?:\.\d+)?)\s*[, ]\s*(-?\d+(?:\.\d+)?)\s*$/);
    if (!match) return null;

    const first = Number(match[1]);
    const second = Number(match[2]);
    if (!Number.isFinite(first) || !Number.isFinite(second)) return null;

    const asLatLng = Math.abs(first) <= 90 && Math.abs(second) <= 180;
    const asLngLat = Math.abs(first) <= 180 && Math.abs(second) <= 90;
    if (asLatLng) return [second, first];
    if (asLngLat) return [first, second];
    return null;
}

function matchesLocationQuery(task: Task, query: string): boolean {
    if (!task.location) return false;
    const locationText = [
        task.location.address,
        `${task.location.latitude}`,
        `${task.location.longitude}`,
        `${task.location.latitude.toFixed(5)}, ${task.location.longitude.toFixed(5)}`,
        `${task.location.longitude.toFixed(5)}, ${task.location.latitude.toFixed(5)}`,
        `${task.location.latitude.toFixed(6)}, ${task.location.longitude.toFixed(6)}`,
        `${task.location.longitude.toFixed(6)}, ${task.location.latitude.toFixed(6)}`,
    ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();

    if (locationText.includes(query)) return true;

    const coordinate = parseSearchCoordinate(query);
    if (!coordinate || !hasLocation(task)) return false;
    return (distanceKm(coordinate, task) ?? Number.POSITIVE_INFINITY) <= 1;
}

function formatMeters(value: number | null): string {
    if (value == null) return 'Distance calculating';
    if (value < 1000) return `${Math.round(value)} m`;
    return `${(value / 1000).toFixed(1)} km`;
}

function midpoint(from: RoutePoint, to: RoutePoint): RoutePoint {
    return [(from[0] + to[0]) / 2, (from[1] + to[1]) / 2];
}

function mapDirectionsUrl(task: LocatedTask, origin: RoutePoint): string {
    const [originLng, originLat] = origin;
    const lat = task.location.latitude;
    const lng = task.location.longitude;
    if (Platform.OS === 'ios') {
        return `maps://?saddr=${originLat},${originLng}&daddr=${lat},${lng}&dirflg=d`;
    }
    return `https://www.google.com/maps/dir/?api=1&origin=${originLat},${originLng}&destination=${lat},${lng}&travelmode=driving`;
}

function webDirectionsUrl(task: LocatedTask, origin: RoutePoint): string {
    const [originLng, originLat] = origin;
    const lat = task.location.latitude;
    const lng = task.location.longitude;
    return `https://www.google.com/maps/dir/?api=1&origin=${originLat},${originLng}&destination=${lat},${lng}&travelmode=driving`;
}

async function fetchRoadRoute(from: RoutePoint, to: RoutePoint, signal?: AbortSignal): Promise<RoadRouteResult | null> {
    const coordinates = [from, to].map(([lng, lat]) => `${lng},${lat}`).join(';');
    const url = `https://router.project-osrm.org/route/v1/driving/${coordinates}?overview=full&geometries=geojson`;
    const response = await fetch(url, { signal });
    if (!response.ok) return null;
    const data = await response.json();
    const routeResult = data?.routes?.[0];
    const route = routeResult?.geometry?.coordinates;
    if (!Array.isArray(route) || route.length < 2) return null;
    return {
        coordinates: route as RoutePoint[],
        distanceMeters: typeof routeResult.distance === 'number' ? routeResult.distance : null,
    };
}

function matchesTaskFilter(task: Task, filter: TaskMapFilter): boolean {
    if (filter === 'all') return true;
    if (filter === 'live') return task.status === 'accepted' || task.status === 'in_progress';
    if (filter === 'pending') return task.status === 'assigned' || task.status === 'scheduled';
    if (filter === 'done') return task.status === 'completed';
    if (filter === 'on_hold') return task.status === 'on_hold' && !isDelayedTask(task);
    if (filter === 'rejected') return isDelayedTask(task);
    return task.status === filter;
}

function StatCard({
    label,
    value,
    tone,
    active,
    onPress,
}: {
    label: string;
    value: number;
    tone: string;
    active?: boolean;
    onPress?: () => void;
}) {
    return (
        <Pressable style={[styles.statCard, active && styles.statCardActive]} onPress={onPress}>
            <Text style={styles.statLabel}>{label}</Text>
            <Text style={[styles.statValue, { color: tone }]}>{value}</Text>
        </Pressable>
    );
}

function LegendDot({ color, label, status }: { color: string; label: string; status: DisplayTaskStatus }) {
    return (
        <View style={styles.legendItem}>
            <View style={[styles.legendPin, { backgroundColor: color }]}>
                <Ionicons name={getTaskMarkerIcon(status)} size={9} color="#ffffff" />
            </View>
            <Text style={styles.legendText}>{label}</Text>
        </View>
    );
}

function getTaskMarkerIcon(status: DisplayTaskStatus): keyof typeof Ionicons.glyphMap {
    if (status === 'completed') return 'checkmark';
    if (status === 'traveling') return 'car';
    if (status === 'arrived') return 'location';
    if (status === 'in_progress' || status === 'accepted') return 'play';
    if (status === 'on_hold') return 'pause';
    if (status === 'delayed') return 'time';
    if (status === 'rejected') return 'close';
    return 'calendar';
}

function getTechnicianMarkerStyle(zoom: number) {
    if (zoom >= 15) {
        return {
            size: 56,
            backgroundColor: TECHNICIAN_MARKER_CLOSE_COLOR,
            iconColor: TECHNICIAN_MARKER_ICON_DARK,
            borderColor: '#f97316',
            borderWidth: 3,
            shadowOpacity: 0.2,
        };
    }

    if (zoom >= 12) {
        return {
            size: 48,
            backgroundColor: TECHNICIAN_MARKER_COLOR,
            iconColor: '#ffffff',
            borderColor: '#ffffff',
            borderWidth: 3,
            shadowOpacity: 0.18,
        };
    }

    return {
        size: 40,
        backgroundColor: '#020617',
        iconColor: '#ffffff',
        borderColor: '#f8fafc',
        borderWidth: 2,
        shadowOpacity: 0.16,
    };
}

function TechnicianMapMarker({
    coordinate,
    zoom,
    onHoverIn,
    onHoverOut,
}: {
    coordinate: RoutePoint | null;
    zoom: number;
    onHoverIn: () => void;
    onHoverOut: () => void;
}) {
    const markerStyle = getTechnicianMarkerStyle(zoom);
    if (!coordinate) return null;

    const pulseSize = markerStyle.size + (zoom >= 15 ? 16 : 10);

    return (
        <Marker id="technician-location-marker" lngLat={coordinate} anchor="bottom">
            <Pressable
                style={styles.markerPressTarget}
                onHoverIn={onHoverIn}
                onHoverOut={onHoverOut}
                onPressIn={onHoverIn}
            >
                <View style={[styles.technicianLivePulse, { width: pulseSize, height: pulseSize, borderRadius: pulseSize / 2 }]} />
                <View
                    style={[
                        styles.technicianMarkerPin,
                        {
                            width: markerStyle.size,
                            height: markerStyle.size,
                            borderRadius: markerStyle.size / 2,
                            backgroundColor: markerStyle.backgroundColor,
                            borderColor: markerStyle.borderColor,
                            borderWidth: markerStyle.borderWidth,
                            shadowOpacity: markerStyle.shadowOpacity,
                        },
                    ]}
                >
                    <FontAwesome5 name="user-tie" size={Math.round(markerStyle.size * 0.4)} color={markerStyle.iconColor} />
                </View>
                <View
                    style={[
                        styles.technicianMarkerTail,
                        {
                            borderTopColor: markerStyle.backgroundColor,
                            marginTop: -Math.max(3, markerStyle.borderWidth),
                        },
                    ]}
                />
            </Pressable>
        </Marker>
    );
}

function TaskMapMarker({
    task,
    onHoverIn,
    onHoverOut,
    onPress,
}: {
    task: LocatedTask;
    onHoverIn: () => void;
    onHoverOut: () => void;
    onPress: () => void;
}) {
    const displayStatus = getDisplayStatus(task);
    const color = getStatusColor(displayStatus);
    const icon = getTaskMarkerIcon(displayStatus);

    return (
        <Marker
            id={`task-marker-${task.id}`}
            lngLat={[task.location.longitude, task.location.latitude]}
            anchor="bottom"
        >
            <Pressable
                style={styles.markerPressTarget}
                onHoverIn={onHoverIn}
                onHoverOut={onHoverOut}
                onPressIn={onHoverIn}
                onPress={onPress}
            >
                <View style={[styles.taskMapMarker, { backgroundColor: color }]}>
                    <Ionicons name={icon} size={15} color="#ffffff" />
                </View>
                <View style={[styles.taskMapMarkerTail, { borderTopColor: color }]} />
            </Pressable>
        </Marker>
    );
}

function RouteDistanceLabel({ id, label, coordinate }: { id: string; label: string; coordinate: RoutePoint }) {
    return (
        <Marker id={`route-label-${id}`} lngLat={coordinate} anchor="center">
            <View style={styles.routeDistanceLabel}>
                <Text style={styles.routeDistanceText}>{label}</Text>
            </View>
        </Marker>
    );
}

function SearchLocationMarker({ coordinate }: { coordinate: RoutePoint | null }) {
    if (!coordinate) return null;
    return (
        <Marker id="search-location-marker" lngLat={coordinate} anchor="bottom">
            <View style={styles.searchLocationMarkerWrap}>
                <View style={styles.searchLocationMarker}>
                    <Ionicons name="search" size={16} color="#ffffff" />
                </View>
                <View style={styles.searchLocationMarkerTail} />
            </View>
        </Marker>
    );
}

function MapDetailPopup({ item, onClose }: { item: MapSelection | null; onClose: () => void }) {
    if (!item) return null;

    return (
        <Pressable style={styles.mapPopup} onPress={onClose}>
            <Text style={styles.mapPopupTitle} numberOfLines={2}>{item.title}</Text>
            {item.subtitle ? <Text style={styles.mapPopupSubtitle} numberOfLines={1}>{item.subtitle}</Text> : null}
            {item.distanceLabel ? <Text style={styles.mapPopupDistance}>{item.distanceLabel}</Text> : null}
            <View style={[styles.mapPopupBadge, { backgroundColor: `${item.statusColor}22` }]}>
                <Text style={[styles.mapPopupBadgeText, { color: item.statusColor }]}>{item.statusLabel}</Text>
            </View>
        </Pressable>
    );
}

function TaskStatusCard({ task, onPress }: { task: Task; onPress: () => void }) {
    const displayStatus = getDisplayStatus(task);
    return (
        <Pressable style={styles.taskStatusCard} onPress={onPress}>
            <View style={styles.rowBetween}>
                <View style={styles.taskStatusCopy}>
                    <Text style={styles.taskStatusTitle} numberOfLines={1}>{task.title}</Text>
                    <Text style={styles.taskStatusSubtext} numberOfLines={1}>
                        {task.technicianName ?? 'Assigned to you'}
                    </Text>
                </View>
                <View style={[styles.taskStatusBadge, { backgroundColor: getStatusColor(displayStatus) }]}>
                    <Text style={styles.taskStatusBadgeText}>{getStatusLabel(displayStatus)}</Text>
                </View>
            </View>
            <Text style={styles.taskStatusMeta} numberOfLines={1}>{task.location?.address ?? 'Location unavailable'}</Text>
            <Text style={styles.taskStatusMeta}>
                {formatDate(task.scheduledStart)} | {task.estimatedDurationMinutes ?? 0} mins
            </Text>
        </Pressable>
    );
}

function TaskBottomSheet({
    visible,
    tasks,
    onClose,
    onSelectTask,
}: {
    visible: boolean;
    tasks: Task[];
    onClose: () => void;
    onSelectTask: (task: Task) => void;
}) {
    return (
        <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose}>
            <Pressable style={styles.overlay} onPress={onClose}>
                <Pressable style={styles.sheet}>
                    <View style={styles.handle} />
                    <Text style={styles.sheetTitle}>Active Field Tasks</Text>
                    <ScrollView contentContainerStyle={styles.sheetListContent}>
                        {tasks.length === 0 ? (
                            <Text style={styles.sheetEmptyText}>No tasks match the current filters.</Text>
                        ) : (
                            tasks.map((task) => {
                                const displayStatus = getDisplayStatus(task);
                                return (
                                    <TouchableOpacity key={task.id} style={styles.sheetCard} onPress={() => onSelectTask(task)}>
                                        <View style={styles.rowBetween}>
                                            <Text style={styles.sheetCardTitle} numberOfLines={1}>{task.title}</Text>
                                            <View style={[styles.sheetBadge, { backgroundColor: getStatusColor(displayStatus) }]}>
                                                <Text style={styles.sheetBadgeText}>{getStatusLabel(displayStatus)}</Text>
                                            </View>
                                        </View>
                                        <Text style={styles.sheetCardSubtext} numberOfLines={1}>{task.location?.address ?? 'Location unavailable'}</Text>
                                        <Text style={styles.sheetCardSubtext}>{formatDate(task.scheduledStart)}</Text>
                                        <View style={styles.footerRow}>
                                            <View style={[styles.sheetBadge, { backgroundColor: getPriorityColor(task.priority) }]}>
                                                <Text style={styles.sheetBadgeText}>{task.priority.toUpperCase()}</Text>
                                            </View>
                                            <Text style={styles.sheetTechText}>{task.technicianName ?? 'My task'}</Text>
                                        </View>
                                    </TouchableOpacity>
                                );
                            })
                        )}
                    </ScrollView>
                </Pressable>
            </Pressable>
        </Modal>
    );
}

export default function TaskMapScreen() {
    const { user } = useAuth();
    const navigation = useNavigation<any>();
    const route = useRoute<any>();
    const cameraRef = useRef<CameraRef>(null);
    const fullCameraRef = useRef<CameraRef>(null);
    const [tasks, setTasks] = useState<Task[]>([]);
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [routeVisible, setRouteVisible] = useState(false);
    const [mapReady, setMapReady] = useState(false);
    const [mapError, setMapError] = useState(false);
    const [mapZoom, setMapZoom] = useState(DEFAULT_ZOOM);
    const [mapBearing, setMapBearing] = useState(0);
    const [mapLayerKey, setMapLayerKey] = useState<MapLayerKey>('streets');
    const [pageScrollEnabled, setPageScrollEnabled] = useState(true);
    const [sheetVisible, setSheetVisible] = useState(false);
    const [fullMapVisible, setFullMapVisible] = useState(false);
    const [searchQuery, setSearchQuery] = useState('');
    const [taskFilter, setTaskFilter] = useState<TaskMapFilter>('all');
    const [currentLocation, setCurrentLocation] = useState<RoutePoint | null>(null);
    const [currentAccuracy, setCurrentAccuracy] = useState<number | null>(null);
    const [locationLabel, setLocationLabel] = useState('Tap Check Route');
    const [lastSyncedAt, setLastSyncedAt] = useState<Date | null>(null);
    const [selectedMapItem, setSelectedMapItem] = useState<MapSelection | null>(null);
    const [selectedRouteTask, setSelectedRouteTask] = useState<LocatedTask | null>(null);
    const [routeDistanceMeters, setRouteDistanceMeters] = useState<number | null>(null);
    const [roadRouteCoordinates, setRoadRouteCoordinates] = useState<RoutePoint[] | null>(null);
    const [allRoadRoutes, setAllRoadRoutes] = useState<Record<string, RoadRouteResult>>({});
    const [taskActionTask, setTaskActionTask] = useState<Task | null>(null);
    const [directionsPrompt, setDirectionsPrompt] = useState<{ task: LocatedTask; origin: RoutePoint } | null>(null);
    const [searchLocation, setSearchLocation] = useState<RoutePoint | null>(null);
    const [mapCenter, setMapCenter] = useState<RoutePoint>(DEFAULT_CENTER);
    const [arcgisFeatureCollections, setArcgisFeatureCollections] = useState<ArcgisFeatureCollections>({});
    const handledRouteRequestRef = useRef<number | string | null>(null);
    const initialLocationCenteredRef = useRef(false);
    const arcgisFeatureRequestIdRef = useRef(0);

    const loadTasks = useCallback(async () => {
        try {
            const technicianId = await resolveTechnicianTaskId(user);
            const nextTasks = isMockMode()
                ? await mockTaskService.getMyTasks(technicianId)
                : await taskService.getMyTasks(technicianId);
            setTasks(nextTasks);
            setLastSyncedAt(new Date());
        } catch (e) {
            console.warn('Failed to load map tasks', e);
            setTasks([]);
            Alert.alert('Unable to load map tasks', 'Could not load your assigned tasks for the map.');
        } finally {
            setLoading(false);
            setRefreshing(false);
        }
    }, [user]);

    const loadTechnicianLocation = useCallback(async () => {
        if (!user?.id) return;

        try {
            const technicianId = await resolveTechnicianTaskId(user);
            const profile = await userRepository.getUserById(technicianId);
            const location = profile?.location ?? user.location;

            if (
                typeof location?.latitude === 'number' &&
                typeof location.longitude === 'number' &&
                Number.isFinite(location.latitude) &&
                Number.isFinite(location.longitude)
            ) {
                const coordinate: RoutePoint = [location.longitude, location.latitude];
                setCurrentLocation(coordinate);
                setCurrentAccuracy(null);
                setLocationLabel(`${location.latitude.toFixed(5)}, ${location.longitude.toFixed(5)}`);
                if (!initialLocationCenteredRef.current) {
                    initialLocationCenteredRef.current = true;
                    setMapCenter(coordinate);
                    cameraRef.current?.flyTo({ center: coordinate, zoom: 14, duration: 650 });
                    fullCameraRef.current?.flyTo({ center: coordinate, zoom: 14, duration: 650 });
                }
            }
        } catch (e) {
            console.warn('Failed to load technician location', e);
        }
    }, [user]);

    useFocusEffect(
        useCallback(() => {
            setLoading(true);
            loadTasks();
            loadTechnicianLocation();
            const timer = setInterval(() => {
                loadTasks();
                loadTechnicianLocation();
            }, LIVE_REFRESH_MS);
            return () => clearInterval(timer);
        }, [loadTasks, loadTechnicianLocation]),
    );

    const filteredTasks = useMemo(() => {
        const query = searchQuery.trim().toLowerCase();
        return tasks.filter((task) => {
            const matchesStatus = matchesTaskFilter(task, taskFilter);
            const matchesQuery =
                !query ||
                task.title.toLowerCase().includes(query) ||
                (task.description ?? '').toLowerCase().includes(query) ||
                matchesLocationQuery(task, query) ||
                (task.technicianName ?? '').toLowerCase().includes(query);
            return matchesStatus && matchesQuery;
        });
    }, [searchQuery, taskFilter, tasks]);

    const locatedTasks = useMemo(() => filteredTasks.filter(hasLocation), [filteredTasks]);
    const orderedLocatedTasks = useMemo(() => sortForRoute(locatedTasks), [locatedTasks]);
    const routeTasks = useMemo(() => {
        const baseTasks = routeVisible && taskFilter !== 'all'
            ? filteredTasks
            : tasks;
        return sortForCheckRoute(baseTasks.filter(hasLocation).filter(canShowOnRoute));
    }, [filteredTasks, routeVisible, taskFilter, tasks]);
    const stats = useMemo(() => buildStats(tasks), [tasks]);
    const nextTask = routeTasks[0] ?? orderedLocatedTasks[0];
    const nextTaskDistance = useMemo(() => distanceKm(currentLocation, nextTask), [currentLocation, nextTask]);
    const activeRouteDistanceLabel = useMemo(() => {
        if (!selectedRouteTask) return null;
        const fallbackDistance = distanceKm(currentLocation, selectedRouteTask);
        return formatMeters(routeDistanceMeters ?? (fallbackDistance == null ? null : fallbackDistance * 1000));
    }, [currentLocation, routeDistanceMeters, selectedRouteTask]);

    const centerCoordinate = useMemo<RoutePoint>(() => {
        if (currentLocation) {
            return currentLocation;
        }
        const firstTask = orderedLocatedTasks[0];
        if (firstTask?.location) {
            return [firstTask.location.longitude, firstTask.location.latitude];
        }
        return currentLocation ?? DEFAULT_CENTER;
    }, [currentLocation, orderedLocatedTasks]);

    const routeStops = useMemo(() => {
        if (!selectedRouteTask || !currentLocation) return [];
        return [
            currentLocation,
            [selectedRouteTask.location.longitude, selectedRouteTask.location.latitude] as RoutePoint,
        ];
    }, [currentLocation, selectedRouteTask]);

    const allTaskRouteShape = useMemo(() => {
        return {
            type: 'FeatureCollection' as const,
            features: currentLocation && routeTasks.length > 0
                ? routeTasks
                    .map((task) => {
                        const route = allRoadRoutes[task.id];
                        if (!route?.coordinates.length) return null;
                        return {
                            type: 'Feature' as const,
                            properties: { taskId: task.id },
                            geometry: {
                                type: 'LineString' as const,
                                coordinates: route.coordinates,
                            },
                        };
                    })
                    .filter((feature): feature is NonNullable<typeof feature> => Boolean(feature))
                : [],
        };
    }, [allRoadRoutes, currentLocation, routeTasks]);

    const allTaskRouteLabels = useMemo<TaskRouteLabel[]>(() => {
        if (!currentLocation) return [];
        return routeTasks.map((task) => {
            const taskCoordinate: RoutePoint = [task.location.longitude, task.location.latitude];
            const fallbackDistance = distanceKm(currentLocation, task);
            const roadDistance = allRoadRoutes[task.id]?.distanceMeters;
            return {
                id: task.id,
                title: task.title,
                coordinate: midpoint(currentLocation, taskCoordinate),
                distanceLabel: formatMeters(roadDistance ?? (fallbackDistance == null ? null : fallbackDistance * 1000)),
            };
        });
    }, [allRoadRoutes, currentLocation, routeTasks]);

    useEffect(() => {
        if (!routeVisible || !currentLocation || routeTasks.length === 0) {
            setAllRoadRoutes({});
            return;
        }

        let cancelled = false;
        const controller = new AbortController();

        Promise.all(routeTasks.map(async (task) => {
            const to: RoutePoint = [task.location.longitude, task.location.latitude];
            try {
                const route = await fetchRoadRoute(currentLocation, to, controller.signal);
                return route ? [task.id, route] as const : null;
            } catch {
                // Keep failed road routes off the map instead of drawing aerial lines.
            }
            return null;
        }))
            .then((entries) => {
                if (!cancelled) {
                    setAllRoadRoutes(Object.fromEntries(entries.filter((entry): entry is NonNullable<typeof entry> => Boolean(entry))));
                }
            })
            .catch(() => {
                if (!cancelled) setAllRoadRoutes({});
            });

        return () => {
            cancelled = true;
            controller.abort();
        };
    }, [currentLocation, routeTasks, routeVisible]);

    useEffect(() => {
        if (!routeVisible || routeStops.length < 2) {
            setRoadRouteCoordinates(null);
            return;
        }

        let cancelled = false;
        const controller = new AbortController();

        fetchRoadRoute(routeStops[0], routeStops[1], controller.signal)
            .then((route) => {
                if (!cancelled && route) {
                    setRoadRouteCoordinates(route.coordinates);
                    setRouteDistanceMeters(route.distanceMeters);
                }
            })
            .catch(() => {
                if (!cancelled) {
                    setRoadRouteCoordinates(null);
                    const fallbackDistance = selectedRouteTask ? distanceKm(currentLocation, selectedRouteTask) : null;
                    setRouteDistanceMeters(fallbackDistance == null ? null : fallbackDistance * 1000);
                }
            });

        return () => {
            cancelled = true;
            controller.abort();
        };
    }, [currentLocation, routeStops, routeVisible, selectedRouteTask]);

    const routeShape = useMemo(() => {
        return {
            type: 'FeatureCollection' as const,
            features: roadRouteCoordinates && roadRouteCoordinates.length > 1 ? [{
                type: 'Feature' as const,
                properties: {},
                geometry: {
                    type: 'LineString' as const,
                    coordinates: roadRouteCoordinates,
                },
            }] : [],
        };
    }, [roadRouteCoordinates]);

    const handleRefresh = () => {
        setRefreshing(true);
        loadTasks();
        loadTechnicianLocation();
    };

    const showTaskMapDetails = (task: LocatedTask) => {
        const displayStatus = getDisplayStatus(task);
        setSelectedMapItem({
            kind: 'task',
            title: task.title,
            subtitle: task.technicianName || task.location.address || formatDate(task.scheduledStart),
            distanceLabel: selectedRouteTask?.id === task.id ? activeRouteDistanceLabel ?? undefined : undefined,
            statusLabel: getStatusLabel(displayStatus),
            statusColor: getStatusColor(displayStatus),
        });
    };

    const showTechnicianMapDetails = () => {
        setSelectedMapItem({
            kind: 'technician',
            title: user?.name ?? 'Technician',
            subtitle: user?.email ?? locationLabel,
            statusLabel: 'Technician',
            statusColor: TECHNICIAN_MARKER_COLOR,
        });
    };

    const focusCoordinate = (coordinate: RoutePoint, zoom = 15) => {
        cameraRef.current?.flyTo({ center: coordinate, zoom, duration: 650 });
        fullCameraRef.current?.flyTo({ center: coordinate, zoom, duration: 650 });
        setMapZoom(zoom);
    };

    const handleSearchFocus = async () => {
        const query = searchQuery.trim();
        if (!query) return;

        const matchedTask = locatedTasks[0];
        if (matchedTask) {
            const coordinate: RoutePoint = [matchedTask.location.longitude, matchedTask.location.latitude];
            setSearchLocation(null);
            focusCoordinate(coordinate, 15);
            showTaskMapDetails(matchedTask);
            return;
        }

        const parsedCoordinate = parseSearchCoordinate(query);
        if (parsedCoordinate) {
            setSearchLocation(parsedCoordinate);
            focusCoordinate(parsedCoordinate, 15);
            setSelectedMapItem({
                kind: 'location',
                title: 'Searched location',
                subtitle: `${parsedCoordinate[1].toFixed(6)}, ${parsedCoordinate[0].toFixed(6)}`,
                statusLabel: 'Location',
                statusColor: '#f97316',
            });
            return;
        }

        try {
            const results = await Location.geocodeAsync(query);
            const first = results[0];
            if (!first || typeof first.latitude !== 'number' || typeof first.longitude !== 'number') {
                Alert.alert('Location not found', 'Try a more complete address or latitude/longitude.');
                return;
            }
            const coordinate: RoutePoint = [first.longitude, first.latitude];
            setSearchLocation(coordinate);
            focusCoordinate(coordinate, 15);
            setSelectedMapItem({
                kind: 'location',
                title: query,
                subtitle: `${first.latitude.toFixed(6)}, ${first.longitude.toFixed(6)}`,
                statusLabel: 'Location',
                statusColor: '#f97316',
            });
        } catch {
            Alert.alert('Search unavailable', 'Could not search this location right now.');
        }
    };

    const handleRegionDidChange = (event: any) => {
        const nextZoom = event?.nativeEvent?.zoom;
        if (typeof nextZoom === 'number' && Number.isFinite(nextZoom)) {
            setMapZoom((zoom) => (Math.abs(zoom - nextZoom) >= 0.25 ? nextZoom : zoom));
        }
        const nextCenter = extractMapCenter(event);
        if (nextCenter) {
            setMapCenter((center) => (
                Math.abs(center[0] - nextCenter[0]) > 0.00005 || Math.abs(center[1] - nextCenter[1]) > 0.00005
                    ? nextCenter
                    : center
            ));
        }
        const nextBearing = getEventBearing(event);
        if (nextBearing != null) {
            setMapBearing((bearing) => (Math.abs(bearing - nextBearing) >= 1 ? nextBearing : bearing));
        }
    };

    useEffect(() => {
        const config = ARCGIS_FEATURE_OVERLAY_CONFIG;
        if (!config || mapLayerKey !== 'streets') {
            setArcgisFeatureCollections({});
            return;
        }

        const visibleLayers = config.layers.filter((layerConfig) => (
            mapZoom >= layerConfig.minZoom && mapZoom <= layerConfig.maxZoom
        ));
        if (visibleLayers.length === 0) {
            setArcgisFeatureCollections({});
            return;
        }

        const requestId = arcgisFeatureRequestIdRef.current + 1;
        arcgisFeatureRequestIdRef.current = requestId;
        const timer = setTimeout(() => {
            const bbox = buildBboxFromCenter(mapCenter, mapZoom);

            Promise.allSettled(visibleLayers.map(async (layerConfig) => {
                const url = buildMobileArcgisFeatureQueryUrl({
                    layerId: layerConfig.layerId,
                    ...bbox,
                    maxFeatures: layerConfig.maxFeatures,
                });
                if (!url) return [layerConfig.layerId, null] as const;

                const response = await fetch(url);
                if (!response.ok) {
                    throw new Error(`ArcGIS layer ${layerConfig.layerId} failed with ${response.status}`);
                }

                const data = await response.json();
                return [
                    layerConfig.layerId,
                    {
                        type: 'FeatureCollection',
                        features: Array.isArray(data?.features) ? data.features : [],
                    },
                ] as const;
            }))
                .then((results) => {
                    if (arcgisFeatureRequestIdRef.current !== requestId) return;

                    const nextCollections: ArcgisFeatureCollections = {};
                    results.forEach((result) => {
                        if (result.status === 'fulfilled' && result.value[1]) {
                            nextCollections[result.value[0]] = result.value[1];
                        } else if (result.status === 'rejected') {
                            console.warn('Unable to load mobile ArcGIS object layer', result.reason);
                        }
                    });
                    setArcgisFeatureCollections(nextCollections);
                })
                .catch((error) => {
                    if (arcgisFeatureRequestIdRef.current === requestId) {
                        console.warn('Unable to load mobile ArcGIS object layers', error);
                        setArcgisFeatureCollections({});
                    }
                });
        }, config.refreshDelayMs);

        return () => clearTimeout(timer);
    }, [mapCenter, mapLayerKey, mapZoom]);

    const cycleMapLayer = () => {
        const keys = Object.keys(MAP_STYLES) as MapLayerKey[];
        const currentIndex = keys.indexOf(mapLayerKey);
        setMapLayerKey(keys[(currentIndex + 1) % keys.length]);
    };

    const resetNorth = (targetRef = cameraRef) => {
        targetRef.current?.setStop({ bearing: 0, duration: 250 });
        setMapBearing(0);
    };

    const updateCurrentLocation = useCallback(async (flyToLocation = false): Promise<RoutePoint | null> => {
        try {
            const permission = await Location.requestForegroundPermissionsAsync();
            if (permission.status !== 'granted') {
                setLocationLabel('GPS permission denied');
                return null;
            }

            const position = await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.High });
            const coordinate: RoutePoint = [position.coords.longitude, position.coords.latitude];
            setCurrentLocation(coordinate);
            setCurrentAccuracy(position.coords.accuracy ?? null);
            setLocationLabel(`${position.coords.latitude.toFixed(5)}, ${position.coords.longitude.toFixed(5)}`);
            if (flyToLocation) {
                cameraRef.current?.flyTo({ center: coordinate, zoom: Math.max(mapZoom, 15), duration: 650 });
                fullCameraRef.current?.flyTo({ center: coordinate, zoom: Math.max(mapZoom, 15), duration: 650 });
            }
            return coordinate;
        } catch {
            setLocationLabel('GPS unavailable');
            return null;
        }
    }, [mapZoom]);

    const fitRouteToMap = (from: RoutePoint, task: LocatedTask) => {
        const to: RoutePoint = [task.location.longitude, task.location.latitude];
        const bounds: [number, number, number, number] = [
            Math.min(from[0], to[0]),
            Math.min(from[1], to[1]),
            Math.max(from[0], to[0]),
            Math.max(from[1], to[1]),
        ];
        cameraRef.current?.fitBounds(bounds, {
            padding: { top: 64, right: 64, bottom: 104, left: 64 },
            duration: 650,
        });
        fullCameraRef.current?.fitBounds(bounds, {
            padding: { top: 72, right: 72, bottom: 112, left: 72 },
            duration: 650,
        });
    };

    const openDirections = async (task: LocatedTask, origin: RoutePoint) => {
        const nativeUrl = mapDirectionsUrl(task, origin);
        const fallbackUrl = webDirectionsUrl(task, origin);
        try {
            const canOpenNative = await Linking.canOpenURL(nativeUrl);
            await Linking.openURL(canOpenNative ? nativeUrl : fallbackUrl);
        } catch {
            Alert.alert('Unable to open directions', 'No maps application could be opened for this task location.');
        }
    };

    const confirmTaskDirections = (task: LocatedTask, origin: RoutePoint) => {
        setDirectionsPrompt({ task, origin });
    };

    const handleSelectTaskRoute = async (task: Task): Promise<RoutePoint | null> => {
        setSheetVisible(false);
        if (!hasLocation(task)) {
            Alert.alert('No route available', 'This task does not have map coordinates yet.');
            return null;
        }

        const liveLocation = currentLocation ?? await updateCurrentLocation(false);
        if (!liveLocation) {
            Alert.alert('GPS unavailable', 'Turn on location access to calculate the route to this task.');
            return null;
        }

        setSelectedRouteTask(task);
        const fallbackDistance = distanceKm(liveLocation, task);
        setRouteDistanceMeters(fallbackDistance == null ? null : fallbackDistance * 1000);
        setRouteVisible(true);
        setSelectedMapItem(null);
        fitRouteToMap(liveLocation, task);
        return liveLocation;
    };

    useEffect(() => {
        const taskId = route.params?.routeTaskId;
        const requestId = route.params?.routeRequestId ?? taskId;
        if (!taskId || !requestId || handledRouteRequestRef.current === requestId || tasks.length === 0) return;

        const task = tasks.find((item) => item.id === taskId) ?? route.params?.routeTask;
        if (!task) return;

        handledRouteRequestRef.current = requestId;
        setFullMapVisible(true);
        setTaskFilter('all');
        setSearchQuery('');
        handleSelectTaskRoute(task);
    }, [route.params?.routeRequestId, route.params?.routeTaskId, route.params?.routeTask, tasks]);

    const handleTaskMarkerPress = async (task: LocatedTask) => {
        if (routeVisible) {
            const routeOrigin = await handleSelectTaskRoute(task);
            if (routeOrigin) {
                confirmTaskDirections(task, routeOrigin);
            }
            return;
        }
        showTaskMapDetails(task);
    };

    const openTaskDetails = (task: Task) => {
        setSheetVisible(false);
        setFullMapVisible(false);
        navigation.navigate('My Tasks', { screen: 'TaskDetail', params: { task } });
    };

    const locateTaskOnFullMap = (task: Task) => {
        setFullMapVisible(true);
        setTimeout(() => {
            handleSelectTaskRoute(task);
        }, 250);
    };

    const promptTaskAction = (task: Task) => {
        setTaskActionTask(task);
    };

    const handleCheckRoute = async () => {
        if (routeVisible) {
            setRouteVisible(false);
            setSelectedRouteTask(null);
            setSelectedMapItem(null);
            setRouteDistanceMeters(null);
            setRoadRouteCoordinates(null);
            setAllRoadRoutes({});
            return;
        }

        if (routeTasks.length < 1) {
            Alert.alert('No route available', 'No in-progress or scheduled tasks have map coordinates yet.');
            return;
        }

        const liveLocation = currentLocation ?? await updateCurrentLocation(false);
        if (!liveLocation) {
            Alert.alert('GPS unavailable', 'Turn on location access to show task routes.');
            return;
        }

        setRouteVisible(true);
        setSelectedRouteTask(null);
        setSelectedMapItem(null);
        setRouteDistanceMeters(null);
        setRoadRouteCoordinates(null);
        setAllRoadRoutes({});
    };

    const handleLocateMe = async () => {
        await updateCurrentLocation(true);
    };

    const fitLocatedTasksToMap = (tasksToFit: LocatedTask[], targetRef = cameraRef) => {
        if (tasksToFit.length === 0) {
            Alert.alert('No mapped tasks', 'Your assigned tasks do not have map coordinates yet.');
            return;
        }

        const longitudes = tasksToFit.map((task) => task.location.longitude);
        const latitudes = tasksToFit.map((task) => task.location.latitude);
        const bounds: [number, number, number, number] = [
            Math.min(...longitudes),
            Math.min(...latitudes),
            Math.max(...longitudes),
            Math.max(...latitudes),
        ];

        if (tasksToFit.length === 1) {
            const onlyTask = tasksToFit[0];
            const center: RoutePoint = [onlyTask.location.longitude, onlyTask.location.latitude];
            targetRef.current?.flyTo({ center, zoom: 14, duration: 600 });
            setMapZoom(14);
            return;
        }

        targetRef.current?.fitBounds(bounds, {
            padding: { top: 56, right: 56, bottom: 96, left: 56 },
            duration: 650,
        });
    };

    const handleFitTasks = (targetRef = cameraRef) => {
        fitLocatedTasksToMap(orderedLocatedTasks, targetRef);
    };

    const handleFullExtent = (targetRef = cameraRef) => {
        setTaskFilter('all');
        setSearchQuery('');
        fitLocatedTasksToMap(sortForRoute(tasks.filter(hasLocation)), targetRef);
    };

    const handleFitLiveAndTasks = (targetRef = cameraRef) => {
        const points = [
            ...(currentLocation ? [currentLocation] : []),
            ...sortForRoute(tasks.filter(hasLocation)).map((task) => [
                task.location.longitude,
                task.location.latitude,
            ] as RoutePoint),
        ];
        if (points.length === 0) {
            Alert.alert('No map points', 'No live location or task coordinates are available yet.');
            return;
        }
        if (points.length === 1) {
            targetRef.current?.flyTo({ center: points[0], zoom: 15, duration: 650 });
            setMapZoom(15);
            return;
        }
        const bounds: [number, number, number, number] = [
            Math.min(...points.map(([lng]) => lng)),
            Math.min(...points.map(([, lat]) => lat)),
            Math.max(...points.map(([lng]) => lng)),
            Math.max(...points.map(([, lat]) => lat)),
        ];
        targetRef.current?.fitBounds(bounds, {
            padding: { top: 64, right: 64, bottom: 104, left: 64 },
            duration: 650,
        });
    };

    const handleZoomIn = (targetRef = cameraRef) => {
        setMapZoom((zoom) => {
            const nextZoom = Math.min(MAX_ZOOM, zoom + 1);
            targetRef.current?.zoomTo(nextZoom, { duration: 220 });
            return nextZoom;
        });
    };

    const handleZoomOut = (targetRef = cameraRef) => {
        setMapZoom((zoom) => {
            const nextZoom = Math.max(MIN_ZOOM, zoom - 1);
            targetRef.current?.zoomTo(nextZoom, { duration: 220 });
            return nextZoom;
        });
    };

    return (
        <View style={styles.container}>
            <ScrollView
                style={styles.scrollView}
                scrollEnabled={pageScrollEnabled}
                contentContainerStyle={styles.content}
                refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} tintColor="#f97316" />}
            >
                <View style={styles.headerCard}>
                    <View style={styles.rowBetween}>
                        <View style={styles.headerCopy}>
                            <Text style={styles.headerEyebrow}>Field Technician</Text>
                            <Text style={styles.headerTitle}>My Assigned Work</Text>
                            <Text style={styles.headerSubtitleName}>{user?.name ?? 'User'}</Text>
                        </View>
                        <View style={styles.headerCount}>
                            <Text style={styles.headerCountValue}>{tasks.length}</Text>
                            <Text style={styles.headerCountLabel}>Tasks</Text>
                        </View>
                    </View>
                    <Text style={styles.syncText}>
                        {loading ? 'Syncing assigned tasks...' : `Last synced: ${lastSyncedAt ? lastSyncedAt.toLocaleTimeString() : 'Not synced'}`}
                    </Text>
                </View>

                <View style={styles.searchWrap}>
                    <TextInput
                        value={searchQuery}
                        onChangeText={setSearchQuery}
                        placeholder="Search my task, address, lat/long"
                        placeholderTextColor="#94a3b8"
                        style={styles.searchInput}
                        returnKeyType="search"
                        onSubmitEditing={() => void handleSearchFocus()}
                    />
                    <Pressable style={styles.searchIconButton} onPress={() => void handleSearchFocus()}>
                        <Ionicons name="search" size={18} color="#ffffff" />
                    </Pressable>
                </View>

                <View style={styles.statsGrid}>
                    <StatCard label="All Tasks" value={stats.total} tone="#0f172a" active={taskFilter === 'all'} onPress={() => setTaskFilter('all')} />
                    <StatCard label="In Progress" value={stats.live} tone="#0ea5e9" active={taskFilter === 'live'} onPress={() => setTaskFilter('live')} />
                    <StatCard label="Scheduled" value={stats.pending} tone="#f97316" active={taskFilter === 'pending'} onPress={() => setTaskFilter('pending')} />
                    <StatCard label="On Hold" value={stats.onHold} tone="#f59e0b" active={taskFilter === 'on_hold'} onPress={() => setTaskFilter('on_hold')} />
                    <StatCard label="Delayed" value={stats.delayed} tone="#7c3aed" active={taskFilter === 'rejected'} onPress={() => setTaskFilter('rejected')} />
                    <StatCard label="Completed" value={stats.done} tone="#16a34a" active={taskFilter === 'done'} onPress={() => setTaskFilter('done')} />
                </View>

                <View style={styles.distanceCard}>
                    <View style={styles.distanceIcon}>
                        <Ionicons name="navigate" size={18} color="#f97316" />
                    </View>
                    <View style={styles.distanceCopy}>
                        <Text style={styles.distanceLabel}>Distance to next task</Text>
                        <Text style={styles.distanceValue}>{formatDistance(nextTaskDistance)}</Text>
                    </View>
                </View>

                <View style={styles.mapCard}>
                    <View style={styles.rowBetween}>
                        <View style={styles.mapCopy}>
                            <Text style={styles.mapTitle}>My Task Map</Text>
                        </View>
                        <View style={styles.mapHeaderActions}>
                            <Pressable style={styles.iconHeaderButton} onPress={() => setFullMapVisible(true)}>
                                <Ionicons name="expand-outline" size={18} color="#ffffff" />
                            </Pressable>
                            <Pressable style={styles.sheetButton} onPress={() => setSheetVisible(true)}>
                                <Text style={styles.sheetButtonText}>Tasks ({filteredTasks.length})</Text>
                            </Pressable>
                        </View>
                    </View>

                    <View
                        style={styles.mapFrame}
                        onTouchStart={() => setPageScrollEnabled(false)}
                        onTouchEnd={() => setPageScrollEnabled(true)}
                        onTouchCancel={() => setPageScrollEnabled(true)}
                    >
                        <Map
                            style={styles.map}
                            mapStyle={MAP_STYLES[mapLayerKey]?.style ?? MAP_STYLES.streets.style}
                            androidView="texture"
                            collapsable={false}
                            dragPan
                            touchZoom
                            doubleTapZoom
                            doubleTapHoldZoom
                            touchRotate
                            touchPitch
                            logo={false}
                            scaleBar
                            tintColor="#f97316"
                            attributionPosition={{ bottom: 8, left: 8 }}
                            compassPosition={{ top: 12, right: 12 }}
                            onDidFinishLoadingStyle={() => {
                                setMapReady(true);
                                setMapError(false);
                            }}
                            onDidFailLoadingMap={() => {
                                setMapReady(false);
                                setMapError(true);
                            }}
                            onRegionDidChange={handleRegionDidChange}
                            onPress={() => setSelectedMapItem(null)}
                        >
                            <Camera
                                ref={cameraRef}
                                initialViewState={{ center: centerCoordinate, zoom: DEFAULT_ZOOM }}
                                minZoom={MIN_ZOOM}
                                maxZoom={MAX_ZOOM}
                            />
                            <ArcgisFeatureLayers
                                idPrefix="task-map"
                                collections={arcgisFeatureCollections}
                            />
                            <TechnicianMapMarker
                                coordinate={currentLocation}
                                zoom={mapZoom}
                                onHoverIn={routeVisible ? () => undefined : showTechnicianMapDetails}
                                onHoverOut={() => setSelectedMapItem(null)}
                            />

                            {routeVisible && !selectedRouteTask ? (
                                <GeoJSONSource id="all-task-routes-source" data={allTaskRouteShape}>
                                    <Layer
                                        id="all-task-routes-line"
                                        type="line"
                                        source="all-task-routes-source"
                                        paint={{
                                            'line-color': '#2563eb',
                                            'line-width': 2,
                                            'line-opacity': 0.48,
                                            'line-dasharray': [2, 2],
                                        }}
                                    />
                                </GeoJSONSource>
                            ) : null}

                            {routeVisible && selectedRouteTask ? (
                                <GeoJSONSource id="selected-task-route-source" data={routeShape}>
                                    <Layer
                                        id="selected-task-route-line"
                                        type="line"
                                        source="selected-task-route-source"
                                        paint={{
                                            'line-color': '#f97316',
                                            'line-width': 4,
                                            'line-opacity': 0.82,
                                        }}
                                    />
                                </GeoJSONSource>
                            ) : null}

                            {routeVisible && !selectedRouteTask ? allTaskRouteLabels.map((routeLabel) => (
                                <RouteDistanceLabel
                                    id={routeLabel.id}
                                    key={routeLabel.id}
                                    coordinate={routeLabel.coordinate}
                                    label={routeLabel.distanceLabel}
                                />
                            )) : null}

                            <SearchLocationMarker coordinate={searchLocation} />

                            {locatedTasks.map((task) => (
                                <TaskMapMarker
                                    key={task.id}
                                    task={task}
                                    onHoverIn={routeVisible ? () => undefined : () => showTaskMapDetails(task)}
                                    onHoverOut={() => setSelectedMapItem(null)}
                                    onPress={() => handleTaskMarkerPress(task)}
                                />
                            ))}
                        </Map>

                        <MapDetailPopup item={selectedMapItem} onClose={() => setSelectedMapItem(null)} />

                        {routeVisible && selectedRouteTask ? (
                            <View style={styles.routeSummary} pointerEvents="none">
                                <Text style={styles.routeSummaryLabel} numberOfLines={1}>Route to task</Text>
                                <Text style={styles.routeSummaryTitle} numberOfLines={1}>{selectedRouteTask.title}</Text>
                                <Text style={styles.routeSummaryDistance}>
                                    {roadRouteCoordinates?.length ? activeRouteDistanceLabel : 'Loading road route...'}
                                </Text>
                            </View>
                        ) : null}

                        {!mapReady ? (
                            <View style={styles.mapStateOverlay} pointerEvents="none">
                                <ActivityIndicator size="small" color="#f97316" />
                                <Text style={styles.mapStateText}>
                                    {mapError ? 'Map tiles unavailable' : 'Loading MapLibre map...'}
                                </Text>
                            </View>
                        ) : null}

                        <View style={styles.mapTools}>
                            <MapControlButton onPress={cycleMapLayer} active={mapLayerKey !== 'streets'} icon="layers-outline" />
                            <MapControlButton onPress={() => resetNorth()}><NorthArrow bearing={mapBearing} /></MapControlButton>
                            <MapControlButton onPress={handleLocateMe} icon="locate-outline" />
                            <MapControlButton onPress={() => handleFitTasks()} icon="scan-outline" />
                            <MapControlButton onPress={() => handleFullExtent()} icon="expand-outline" />
                            <MapControlButton onPress={() => handleZoomIn()} icon="add" />
                            <MapControlButton onPress={() => handleZoomOut()} icon="remove" />
                        </View>

                        <Pressable style={styles.routeButton} onPress={handleCheckRoute}>
                            <Ionicons name={routeVisible ? 'navigate' : 'navigate-outline'} size={16} color="#ffffff" />
                            <Text style={styles.routeButtonText}>{routeVisible ? 'Hide Routes' : 'Show Routes'}</Text>
                        </Pressable>
                    </View>

                    <View style={styles.legendRow}>
                        <LegendDot color="#0ea5e9" label="In Progress" status="in_progress" />
                        <LegendDot color="#16a34a" label="Completed" status="completed" />
                        <LegendDot color="#f97316" label="Scheduled" status="scheduled" />
                        <LegendDot color="#f59e0b" label="On Hold" status="on_hold" />
                        <LegendDot color="#7c3aed" label="Delayed" status="delayed" />
                    </View>
                </View>

            </ScrollView>

            <Modal
                visible={!!taskActionTask}
                transparent
                animationType="fade"
                onRequestClose={() => setTaskActionTask(null)}
            >
                <View style={styles.dialogOverlay}>
                    <View style={styles.dialogCard}>
                        <Pressable style={styles.dialogCloseButton} onPress={() => setTaskActionTask(null)}>
                            <Ionicons name="close" size={20} color="#0f172a" />
                        </Pressable>
                        <View style={styles.dialogIcon}>
                            <Ionicons name="briefcase-outline" size={22} color="#f97316" />
                        </View>
                        <Text style={styles.dialogTitle}>Task action</Text>
                        <Text style={styles.dialogMessage} numberOfLines={3}>
                            {taskActionTask?.title}
                        </Text>
                        <View style={styles.dialogActions}>
                            <Pressable
                                style={styles.dialogSecondaryButton}
                                onPress={() => {
                                    const selected = taskActionTask;
                                    setTaskActionTask(null);
                                    if (selected) locateTaskOnFullMap(selected);
                                }}
                            >
                                <Ionicons name="locate-outline" size={16} color="#f97316" />
                                <Text style={styles.dialogSecondaryText}>Locate on map</Text>
                            </Pressable>
                            <Pressable
                                style={styles.dialogPrimaryButton}
                                onPress={() => {
                                    const selected = taskActionTask;
                                    setTaskActionTask(null);
                                    if (selected) openTaskDetails(selected);
                                }}
                            >
                                <Text style={styles.dialogPrimaryText}>Open task details</Text>
                                <Ionicons name="arrow-forward" size={16} color="#ffffff" />
                            </Pressable>
                        </View>
                    </View>
                </View>
            </Modal>

            <Modal
                visible={!!directionsPrompt}
                transparent
                animationType="fade"
                onRequestClose={() => setDirectionsPrompt(null)}
            >
                <View style={styles.dialogOverlay}>
                    <View style={styles.dialogCard}>
                        <Pressable style={styles.dialogCloseButton} onPress={() => setDirectionsPrompt(null)}>
                            <Ionicons name="close" size={20} color="#0f172a" />
                        </Pressable>
                        <View style={styles.dialogIcon}>
                            <Ionicons name="navigate-outline" size={22} color="#f97316" />
                        </View>
                        <Text style={styles.dialogTitle}>Open directions?</Text>
                        <Text style={styles.dialogMessage} numberOfLines={4}>
                            Start navigation to {directionsPrompt?.task.title}?
                        </Text>
                        <View style={styles.dialogActions}>
                            <Pressable style={styles.dialogSecondaryButton} onPress={() => setDirectionsPrompt(null)}>
                                <Text style={styles.dialogSecondaryText}>Locate on map</Text>
                            </Pressable>
                            <Pressable
                                style={styles.dialogPrimaryButton}
                                onPress={() => {
                                    const prompt = directionsPrompt;
                                    setDirectionsPrompt(null);
                                    if (prompt) openDirections(prompt.task, prompt.origin);
                                }}
                            >
                                <Text style={styles.dialogPrimaryText}>Open Maps</Text>
                                <Ionicons name="map-outline" size={16} color="#ffffff" />
                            </Pressable>
                        </View>
                    </View>
                </View>
            </Modal>

            <Modal visible={fullMapVisible} animationType="slide" onRequestClose={() => setFullMapVisible(false)}>
                <View style={styles.fullMapScreen}>
                    <View style={styles.fullMapHeader}>
                        <View>
                            <Text style={styles.fullMapEyebrow}>My Task Map</Text>
                            <Text style={styles.fullMapTitle}>{filteredTasks.length} tasks in view</Text>
                        </View>
                        <Pressable style={styles.fullMapCloseButton} onPress={() => setFullMapVisible(false)}>
                            <Ionicons name="close" size={22} color="#0f172a" />
                        </Pressable>
                    </View>

                    <View style={styles.fullMapTabsWrap}>
                        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={styles.fullMapTabs}>
                            {TASK_FILTERS.map((filter) => {
                                const active = taskFilter === filter.key;
                                return (
                                    <Pressable
                                        key={filter.key}
                                        style={[styles.fullMapTab, active && styles.fullMapTabActive]}
                                        onPress={() => setTaskFilter(filter.key)}
                                    >
                                        <Text style={[styles.fullMapTabText, active && styles.fullMapTabTextActive]}>
                                            {filter.label}
                                        </Text>
                                    </Pressable>
                                );
                            })}
                        </ScrollView>
                    </View>

                    <View style={styles.fullMapFrame}>
                        <Map
                            style={styles.map}
                            mapStyle={MAP_STYLES[mapLayerKey]?.style ?? MAP_STYLES.streets.style}
                            androidView="texture"
                            collapsable={false}
                            dragPan
                            touchZoom
                            doubleTapZoom
                            doubleTapHoldZoom
                            touchRotate
                            touchPitch
                            logo={false}
                            scaleBar
                            tintColor="#f97316"
                            attributionPosition={{ bottom: 16, left: 12 }}
                            compassPosition={{ top: 86, right: 12 }}
                            onDidFinishLoadingStyle={() => {
                                setMapReady(true);
                                setMapError(false);
                            }}
                            onDidFailLoadingMap={() => {
                                setMapReady(false);
                                setMapError(true);
                            }}
                            onRegionDidChange={handleRegionDidChange}
                            onPress={() => setSelectedMapItem(null)}
                        >
                            <Camera
                                ref={fullCameraRef}
                                initialViewState={{ center: centerCoordinate, zoom: mapZoom }}
                                minZoom={MIN_ZOOM}
                                maxZoom={MAX_ZOOM}
                            />
                            <ArcgisFeatureLayers
                                idPrefix="full-task-map"
                                collections={arcgisFeatureCollections}
                            />
                            <TechnicianMapMarker
                                coordinate={currentLocation}
                                zoom={mapZoom}
                                onHoverIn={routeVisible ? () => undefined : showTechnicianMapDetails}
                                onHoverOut={() => setSelectedMapItem(null)}
                            />

                            {routeVisible && !selectedRouteTask ? (
                                <GeoJSONSource id="full-all-task-routes-source" data={allTaskRouteShape}>
                                    <Layer
                                        id="full-all-task-routes-line"
                                        type="line"
                                        source="full-all-task-routes-source"
                                        paint={{
                                            'line-color': '#2563eb',
                                            'line-width': 2,
                                            'line-opacity': 0.48,
                                            'line-dasharray': [2, 2],
                                        }}
                                    />
                                </GeoJSONSource>
                            ) : null}

                            {routeVisible && selectedRouteTask ? (
                                <GeoJSONSource id="full-selected-task-route-source" data={routeShape}>
                                    <Layer
                                        id="full-selected-task-route-line"
                                        type="line"
                                        source="full-selected-task-route-source"
                                        paint={{
                                            'line-color': '#f97316',
                                            'line-width': 4,
                                            'line-opacity': 0.82,
                                        }}
                                    />
                                </GeoJSONSource>
                            ) : null}

                            {routeVisible && !selectedRouteTask ? allTaskRouteLabels.map((routeLabel) => (
                                <RouteDistanceLabel
                                    id={`full-${routeLabel.id}`}
                                    key={`full-${routeLabel.id}`}
                                    coordinate={routeLabel.coordinate}
                                    label={routeLabel.distanceLabel}
                                />
                            )) : null}

                            <SearchLocationMarker coordinate={searchLocation} />

                            {locatedTasks.map((task) => (
                                <TaskMapMarker
                                    key={`full-${task.id}`}
                                    task={task}
                                    onHoverIn={routeVisible ? () => undefined : () => showTaskMapDetails(task)}
                                    onHoverOut={() => setSelectedMapItem(null)}
                                    onPress={() => handleTaskMarkerPress(task)}
                                />
                            ))}
                        </Map>

                        <MapDetailPopup item={selectedMapItem} onClose={() => setSelectedMapItem(null)} />

                        {routeVisible && selectedRouteTask ? (
                            <View style={styles.routeSummary} pointerEvents="none">
                                <Text style={styles.routeSummaryLabel} numberOfLines={1}>Route to task</Text>
                                <Text style={styles.routeSummaryTitle} numberOfLines={1}>{selectedRouteTask.title}</Text>
                                <Text style={styles.routeSummaryDistance}>
                                    {roadRouteCoordinates?.length ? activeRouteDistanceLabel : 'Loading road route...'}
                                </Text>
                            </View>
                        ) : null}

                        {!mapReady ? (
                            <View style={styles.mapStateOverlay} pointerEvents="none">
                                <ActivityIndicator size="small" color="#f97316" />
                                <Text style={styles.mapStateText}>
                                    {mapError ? 'Map tiles unavailable' : 'Loading MapLibre map...'}
                                </Text>
                            </View>
                        ) : null}

                        <View style={styles.fullMapTools}>
                            <MapControlButton onPress={cycleMapLayer} active={mapLayerKey !== 'streets'} icon="layers-outline" />
                            <MapControlButton onPress={() => resetNorth(fullCameraRef)}><NorthArrow bearing={mapBearing} /></MapControlButton>
                            <MapControlButton onPress={handleLocateMe} icon="locate-outline" />
                            <MapControlButton onPress={() => handleFitTasks(fullCameraRef)} icon="scan-outline" />
                            <MapControlButton onPress={() => handleFullExtent(fullCameraRef)} icon="expand-outline" />
                            <MapControlButton onPress={() => handleZoomIn(fullCameraRef)} icon="add" />
                            <MapControlButton onPress={() => handleZoomOut(fullCameraRef)} icon="remove" />
                        </View>

                        <Pressable style={styles.fullRouteButton} onPress={handleCheckRoute}>
                            <Ionicons name={routeVisible ? 'navigate' : 'navigate-outline'} size={16} color="#ffffff" />
                            <Text style={styles.routeButtonText}>{routeVisible ? 'Hide Routes' : 'Show Routes'}</Text>
                        </Pressable>
                    </View>
                </View>
            </Modal>

            <TaskBottomSheet
                visible={sheetVisible}
                tasks={filteredTasks}
                onClose={() => setSheetVisible(false)}
                onSelectTask={promptTaskAction}
            />
        </View>
    );
}

const styles = StyleSheet.create({
    dialogOverlay: {
        flex: 1,
        backgroundColor: 'rgba(15, 23, 42, 0.42)',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 20,
    },
    dialogCard: {
        width: '100%',
        maxWidth: 360,
        backgroundColor: '#ffffff',
        borderRadius: 18,
        padding: 18,
        shadowColor: '#0f172a',
        shadowOpacity: 0.18,
        shadowRadius: 18,
        elevation: 10,
    },
    dialogCloseButton: {
        position: 'absolute',
        top: 12,
        right: 12,
        width: 34,
        height: 34,
        borderRadius: 17,
        backgroundColor: '#f8fafc',
        alignItems: 'center',
        justifyContent: 'center',
        zIndex: 2,
    },
    dialogIcon: {
        width: 44,
        height: 44,
        borderRadius: 22,
        backgroundColor: '#fff7ed',
        alignItems: 'center',
        justifyContent: 'center',
        marginBottom: 12,
    },
    dialogTitle: {
        fontSize: 18,
        fontWeight: '800',
        color: '#0f172a',
        marginRight: 42,
    },
    dialogMessage: {
        fontSize: 14,
        lineHeight: 20,
        color: '#334155',
        marginTop: 8,
        marginBottom: 18,
    },
    dialogActions: {
        gap: 10,
    },
    dialogPrimaryButton: {
        height: 46,
        borderRadius: 12,
        backgroundColor: '#f97316',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 8,
    },
    dialogPrimaryText: {
        fontSize: 13,
        fontWeight: '800',
        color: '#ffffff',
        textTransform: 'uppercase',
    },
    dialogSecondaryButton: {
        height: 44,
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#fed7aa',
        backgroundColor: '#fff7ed',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 8,
    },
    dialogSecondaryText: {
        fontSize: 13,
        fontWeight: '800',
        color: '#c2410c',
        textTransform: 'uppercase',
    },
    container: {
        flex: 1,
        backgroundColor: '#fffaf5',
    },
    scrollView: {
        flex: 1,
    },
    content: {
        padding: 16,
        paddingBottom: 8,
        gap: 14,
    },
    loadingState: {
        flex: 1,
        alignItems: 'center',
        justifyContent: 'center',
        paddingHorizontal: 24,
        backgroundColor: '#fffaf5',
    },
    loadingTitle: {
        marginTop: 14,
        fontSize: 24,
        fontWeight: '800',
        color: '#0f172a',
    },
    loadingText: {
        marginTop: 10,
        fontSize: 14,
        color: '#64748b',
        textAlign: 'center',
        lineHeight: 20,
    },
    headerCard: {
        backgroundColor: '#ffffff',
        borderRadius: 24,
        padding: 18,
        marginTop: 40,
    },
    headerCopy: {
        flex: 1,
    },
    headerEyebrow: {
        fontSize: 12,
        fontWeight: '700',
        color: '#f97316',
        textTransform: 'uppercase',
    },
    headerTitle: {
        fontSize: 28,
        fontWeight: '800',
        color: '#0f172a',
        marginTop: 4,
    },
    headerSubtitleName: {
        marginTop: 6,
        fontSize: 15,
        fontWeight: '700',
        color: '#334155',
    },
    headerCount: {
        minWidth: 64,
        borderRadius: 18,
        backgroundColor: '#fff7ed',
        alignItems: 'center',
        paddingVertical: 10,
        paddingHorizontal: 12,
    },
    headerCountValue: {
        fontSize: 24,
        fontWeight: '800',
        color: '#f97316',
    },
    headerCountLabel: {
        fontSize: 11,
        fontWeight: '700',
        color: '#9a3412',
        textTransform: 'uppercase',
    },
    rowBetween: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        alignItems: 'center',
        gap: 12,
    },
    metaRow: {
        flexDirection: 'row',
        flexWrap: 'wrap',
        gap: 8,
        marginTop: 14,
    },
    metaPill: {
        backgroundColor: '#f8fafc',
        color: '#334155',
        borderRadius: 999,
        paddingHorizontal: 12,
        paddingVertical: 8,
        fontSize: 12,
        overflow: 'hidden',
    },
    syncText: {
        marginTop: 10,
        fontSize: 12,
        color: '#64748b',
    },
    searchWrap: {
        flexDirection: 'row',
        alignItems: 'center',
        backgroundColor: '#ffffff',
        borderRadius: 18,
        borderWidth: 1,
        borderColor: '#fed7aa',
        paddingLeft: 16,
        paddingRight: 6,
        minHeight: 50,
    },
    searchInput: {
        flex: 1,
        paddingVertical: 13,
        paddingRight: 10,
        fontSize: 15,
        color: '#0f172a',
    },
    searchIconButton: {
        width: 38,
        height: 38,
        borderRadius: 19,
        backgroundColor: '#f97316',
        alignItems: 'center',
        justifyContent: 'center',
    },
    filterRow: {
        gap: 10,
        paddingRight: 8,
    },
    filterChip: {
        borderRadius: 999,
        paddingHorizontal: 14,
        paddingVertical: 10,
        backgroundColor: '#ffffff',
        borderWidth: 1,
        borderColor: '#fed7aa',
    },
    filterChipActive: {
        backgroundColor: '#f97316',
        borderColor: '#f97316',
    },
    filterChipText: {
        color: '#9a3412',
        fontWeight: '700',
        fontSize: 12,
    },
    filterChipTextActive: {
        color: '#ffffff',
    },
    statsGrid: {
        flexDirection: 'row',
        flexWrap: 'wrap',
        gap: 12,
    },
    statCard: {
        flexBasis: '47%',
        backgroundColor: '#ffffff',
        borderRadius: 22,
        padding: 16,
    },
    statCardActive: {
        borderWidth: 2,
        borderColor: '#f97316',
        backgroundColor: '#fff7ed',
    },
    statLabel: {
        fontSize: 12,
        color: '#64748b',
        textTransform: 'uppercase',
        fontWeight: '700',
    },
    statValue: {
        marginTop: 8,
        fontSize: 30,
        fontWeight: '800',
    },
    distanceCard: {
        backgroundColor: '#ffffff',
        borderRadius: 24,
        padding: 16,
        borderWidth: 1,
        borderColor: '#fed7aa',
        flexDirection: 'row',
        alignItems: 'center',
        gap: 12,
    },
    distanceIcon: {
        width: 42,
        height: 42,
        borderRadius: 21,
        backgroundColor: '#fff7ed',
        alignItems: 'center',
        justifyContent: 'center',
    },
    distanceCopy: {
        flex: 1,
    },
    distanceLabel: {
        color: '#64748b',
        fontSize: 12,
        fontWeight: '800',
        textTransform: 'uppercase',
    },
    distanceValue: {
        marginTop: 4,
        color: '#0f172a',
        fontSize: 18,
        fontWeight: '800',
    },
    statusBadge: {
        borderRadius: 999,
        paddingHorizontal: 12,
        paddingVertical: 8,
        backgroundColor: '#dcfce7',
    },
    statusBadgeText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#166534',
        textTransform: 'capitalize',
    },
    mapCard: {
        backgroundColor: '#ffffff',
        borderRadius: 24,
        padding: 16,
    },
    mapCopy: {
        flex: 1,
    },
    mapTitle: {
        fontSize: 18,
        fontWeight: '800',
        color: '#0f172a',
    },
    mapHeaderActions: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
    },
    iconHeaderButton: {
        width: 38,
        height: 38,
        borderRadius: 19,
        backgroundColor: '#f97316',
        alignItems: 'center',
        justifyContent: 'center',
    },
    sheetButton: {
        backgroundColor: '#f97316',
        borderRadius: 999,
        paddingHorizontal: 14,
        paddingVertical: 10,
    },
    sheetButtonText: {
        color: '#ffffff',
        fontWeight: '700',
        fontSize: 12,
    },
    mapFrame: {
        height: 340,
        minHeight: 340,
        marginTop: 16,
        borderRadius: 20,
        overflow: 'hidden',
        backgroundColor: '#e2e8f0',
        borderWidth: 1,
        borderColor: '#fed7aa',
    },
    map: {
        flex: 1,
        width: '100%',
        height: '100%',
    },
    mapStateOverlay: {
        position: 'absolute',
        top: 0,
        right: 0,
        bottom: 0,
        left: 0,
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: 'rgba(255, 250, 245, 0.72)',
    },
    mapStateText: {
        marginTop: 8,
        color: '#9a3412',
        fontSize: 12,
        fontWeight: '700',
    },
    markerPressTarget: {
        width: 56,
        height: 62,
        alignItems: 'center',
        justifyContent: 'flex-end',
    },
    technicianLivePulse: {
        position: 'absolute',
        backgroundColor: 'rgba(249, 115, 22, 0.18)',
        borderWidth: 1,
        borderColor: 'rgba(249, 115, 22, 0.38)',
    },
    technicianMarkerPin: {
        alignItems: 'center',
        justifyContent: 'center',
        shadowColor: '#000',
        shadowRadius: 8,
        shadowOffset: { width: 0, height: 3 },
        elevation: 6,
    },
    technicianMarkerTail: {
        width: 0,
        height: 0,
        borderLeftWidth: 8,
        borderRightWidth: 8,
        borderTopWidth: 12,
        borderLeftColor: 'transparent',
        borderRightColor: 'transparent',
    },
    taskMapMarker: {
        width: 30,
        height: 30,
        borderRadius: 15,
        borderWidth: 3,
        borderColor: '#ffffff',
        alignItems: 'center',
        justifyContent: 'center',
        shadowColor: '#000',
        shadowOpacity: 0.16,
        shadowRadius: 6,
        shadowOffset: { width: 0, height: 2 },
        elevation: 5,
    },
    taskMapMarkerTail: {
        width: 0,
        height: 0,
        borderLeftWidth: 6,
        borderRightWidth: 6,
        borderTopWidth: 9,
        borderLeftColor: 'transparent',
        borderRightColor: 'transparent',
        marginTop: -2,
    },
    arcgisObjectMarker: {
        alignItems: 'center',
        justifyContent: 'center',
    },
    arcgisObjectMarkerOutline: {
        position: 'absolute',
        textAlign: 'center',
    },
    arcgisObjectMarkerFill: {
        position: 'absolute',
        textAlign: 'center',
    },
    searchLocationMarkerWrap: {
        width: 40,
        height: 48,
        alignItems: 'center',
        justifyContent: 'flex-end',
    },
    searchLocationMarker: {
        width: 32,
        height: 32,
        borderRadius: 16,
        backgroundColor: '#f97316',
        borderWidth: 3,
        borderColor: '#ffffff',
        alignItems: 'center',
        justifyContent: 'center',
        shadowColor: '#000',
        shadowOpacity: 0.18,
        shadowRadius: 7,
        shadowOffset: { width: 0, height: 2 },
        elevation: 5,
    },
    searchLocationMarkerTail: {
        width: 0,
        height: 0,
        borderLeftWidth: 6,
        borderRightWidth: 6,
        borderTopWidth: 9,
        borderLeftColor: 'transparent',
        borderRightColor: 'transparent',
        borderTopColor: '#f97316',
        marginTop: -2,
    },
    mapPopup: {
        position: 'absolute',
        top: 12,
        left: 12,
        maxWidth: 300,
        minWidth: 220,
        backgroundColor: '#ffffff',
        borderRadius: 6,
        paddingHorizontal: 12,
        paddingVertical: 10,
        borderWidth: 1,
        borderColor: '#e2e8f0',
        shadowColor: '#000',
        shadowOpacity: 0.14,
        shadowRadius: 8,
        elevation: 5,
    },
    mapPopupTitle: {
        fontSize: 15,
        fontWeight: '800',
        color: '#0f172a',
    },
    mapPopupSubtitle: {
        marginTop: 3,
        fontSize: 13,
        color: '#64748b',
    },
    mapPopupDistance: {
        marginTop: 6,
        fontSize: 13,
        fontWeight: '800',
        color: '#0f172a',
    },
    mapPopupBadge: {
        alignSelf: 'flex-start',
        marginTop: 8,
        borderRadius: 6,
        paddingHorizontal: 8,
        paddingVertical: 5,
    },
    mapPopupBadgeText: {
        fontSize: 12,
        fontWeight: '800',
    },
    mapTools: {
        position: 'absolute',
        top: 12,
        right: 12,
        gap: 8,
    },
    mapToolButton: {
        width: 38,
        height: 38,
        borderRadius: 19,
        backgroundColor: '#ffffff',
        alignItems: 'center',
        justifyContent: 'center',
        shadowColor: '#000',
        shadowOpacity: 0.12,
        shadowRadius: 6,
        elevation: 3,
    },
    mapToolButtonActive: {
        backgroundColor: '#f97316',
    },
    routeButton: {
        position: 'absolute',
        right: 14,
        bottom: 14,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#f97316',
        borderRadius: 999,
        paddingHorizontal: 14,
        paddingVertical: 10,
    },
    routeButtonText: {
        color: '#ffffff',
        fontWeight: '700',
        fontSize: 12,
    },
    routeSummary: {
        position: 'absolute',
        left: 12,
        right: 140,
        bottom: 14,
        backgroundColor: '#ffffff',
        borderRadius: 8,
        paddingHorizontal: 12,
        paddingVertical: 10,
        borderWidth: 1,
        borderColor: '#fed7aa',
        shadowColor: '#000',
        shadowOpacity: 0.12,
        shadowRadius: 7,
        elevation: 4,
    },
    routeSummaryLabel: {
        color: '#f97316',
        fontSize: 11,
        fontWeight: '800',
        textTransform: 'uppercase',
    },
    routeSummaryTitle: {
        marginTop: 2,
        color: '#0f172a',
        fontSize: 13,
        fontWeight: '800',
    },
    routeSummaryDistance: {
        marginTop: 2,
        color: '#334155',
        fontSize: 12,
        fontWeight: '700',
    },
    routeDistanceLabel: {
        backgroundColor: '#ffffff',
        borderRadius: 999,
        paddingHorizontal: 8,
        paddingVertical: 4,
        borderWidth: 1,
        borderColor: '#bfdbfe',
        shadowColor: '#000',
        shadowOpacity: 0.12,
        shadowRadius: 5,
        elevation: 3,
    },
    routeDistanceText: {
        color: '#1d4ed8',
        fontSize: 11,
        fontWeight: '800',
    },
    fullMapScreen: {
        flex: 1,
        backgroundColor: '#fffaf5',
    },
    fullMapHeader: {
        paddingTop: Platform.select({ ios: 54, android: 38, default: 16 }),
        paddingHorizontal: 16,
        paddingBottom: 10,
        backgroundColor: '#ffffff',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        borderBottomWidth: 1,
        borderBottomColor: '#fed7aa',
        zIndex: 20,
        elevation: 12,
    },
    fullMapEyebrow: {
        fontSize: 12,
        fontWeight: '800',
        color: '#f97316',
        textTransform: 'uppercase',
    },
    fullMapTitle: {
        marginTop: 3,
        fontSize: 20,
        fontWeight: '800',
        color: '#0f172a',
    },
    fullMapCloseButton: {
        width: 42,
        height: 42,
        borderRadius: 21,
        backgroundColor: '#f8fafc',
        alignItems: 'center',
        justifyContent: 'center',
    },
    fullMapTabsWrap: {
        backgroundColor: '#ffffff',
        borderBottomWidth: 1,
        borderBottomColor: '#fed7aa',
        zIndex: 18,
        elevation: 10,
    },
    fullMapTabs: {
        gap: 10,
        paddingHorizontal: 16,
        paddingVertical: 12,
    },
    fullMapTab: {
        borderRadius: 999,
        paddingHorizontal: 14,
        paddingVertical: 10,
        backgroundColor: '#fff7ed',
        borderWidth: 1,
        borderColor: '#fed7aa',
    },
    fullMapTabActive: {
        backgroundColor: '#f97316',
        borderColor: '#f97316',
    },
    fullMapTabText: {
        color: '#9a3412',
        fontSize: 12,
        fontWeight: '800',
    },
    fullMapTabTextActive: {
        color: '#ffffff',
    },
    fullMapFrame: {
        flex: 1,
        backgroundColor: '#e2e8f0',
        overflow: 'hidden',
    },
    fullMapTools: {
        position: 'absolute',
        top: 16,
        right: 12,
        gap: 8,
    },
    fullRouteButton: {
        position: 'absolute',
        right: 14,
        bottom: 24,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#f97316',
        borderRadius: 999,
        paddingHorizontal: 14,
        paddingVertical: 10,
    },
    legendRow: {
        marginTop: 14,
        flexDirection: 'row',
        flexWrap: 'wrap',
        gap: 10,
    },
    legendItem: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
    },
    legendPin: {
        width: 16,
        height: 16,
        borderRadius: 8,
        borderWidth: 2,
        borderColor: '#ffffff',
        alignItems: 'center',
        justifyContent: 'center',
    },
    legendText: {
        fontSize: 12,
        color: '#475569',
    },
    taskSection: {
        gap: 12,
    },
    sectionTitle: {
        fontSize: 18,
        fontWeight: '800',
        color: '#0f172a',
    },
    taskStatusCard: {
        backgroundColor: '#ffffff',
        borderRadius: 22,
        padding: 16,
    },
    taskStatusCopy: {
        flex: 1,
    },
    taskStatusTitle: {
        fontSize: 15,
        fontWeight: '800',
        color: '#111827',
    },
    taskStatusSubtext: {
        marginTop: 4,
        fontSize: 13,
        color: '#64748b',
    },
    taskStatusBadge: {
        borderRadius: 999,
        paddingHorizontal: 12,
        paddingVertical: 8,
    },
    taskStatusBadgeText: {
        color: '#ffffff',
        fontSize: 12,
        fontWeight: '700',
    },
    taskStatusMeta: {
        marginTop: 8,
        fontSize: 13,
        color: '#475569',
    },
    emptyCard: {
        backgroundColor: '#ffffff',
        borderRadius: 22,
        padding: 16,
    },
    emptyTitle: {
        fontSize: 15,
        fontWeight: '700',
        color: '#111827',
    },
    emptyText: {
        marginTop: 6,
        fontSize: 13,
        color: '#64748b',
    },
    overlay: {
        flex: 1,
        backgroundColor: 'rgba(15, 23, 42, 0.45)',
        justifyContent: 'flex-end',
    },
    sheet: {
        backgroundColor: '#ffffff',
        borderTopLeftRadius: 24,
        borderTopRightRadius: 24,
        paddingHorizontal: 18,
        paddingTop: 14,
        paddingBottom: 24,
        maxHeight: '72%',
    },
    handle: {
        alignSelf: 'center',
        width: 54,
        height: 5,
        borderRadius: 4,
        backgroundColor: '#cbd5e1',
        marginBottom: 12,
    },
    sheetTitle: {
        fontSize: 18,
        fontWeight: '700',
        color: '#0f172a',
        marginBottom: 12,
    },
    sheetListContent: {
        paddingBottom: 12,
        gap: 12,
    },
    sheetCard: {
        backgroundColor: '#fff7ed',
        borderRadius: 18,
        padding: 14,
        borderWidth: 1,
        borderColor: '#fdba74',
    },
    sheetCardTitle: {
        flex: 1,
        fontSize: 15,
        fontWeight: '700',
        color: '#111827',
    },
    sheetCardSubtext: {
        fontSize: 12,
        color: '#475569',
        marginTop: 4,
    },
    footerRow: {
        marginTop: 12,
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
    },
    sheetBadge: {
        borderRadius: 999,
        paddingHorizontal: 10,
        paddingVertical: 4,
    },
    sheetBadgeText: {
        color: '#ffffff',
        fontSize: 11,
        fontWeight: '700',
    },
    sheetTechText: {
        fontSize: 12,
        color: '#0f172a',
        fontWeight: '600',
    },
    sheetEmptyText: {
        fontSize: 14,
        color: '#64748b',
        textAlign: 'center',
        paddingVertical: 24,
    },
});
