import type { TaskLocation } from '../domain/entities/Task';

export const GPS_BOUNDARY_RADIUS_METERS = 500;
export const GPS_PASS_MESSAGE = 'GPS within job boundary';
export const GPS_FAIL_MESSAGE = 'GPS outside job boundary';

export type GpsBoundaryResult = {
    pass: boolean;
    message: string;
    distanceMeters?: number;
};

/** Haversine distance in meters between two WGS84 points. */
export function haversineMeters(
    lat1: number,
    lng1: number,
    lat2: number,
    lng2: number,
): number {
    const earthRadius = 6371000;
    const dLat = toRadians(lat2 - lat1);
    const dLng = toRadians(lng2 - lng1);
    const a =
        Math.sin(dLat / 2) * Math.sin(dLat / 2) +
        Math.cos(toRadians(lat1)) * Math.cos(toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
    return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

/**
 * Compares the technician's capture GPS (device location at upload/camera) with the
 * task job-site location. Missing either coordinate is outside the 500 m boundary.
 */
export function evaluateGpsBoundary(
    taskLocation?: TaskLocation | null,
    photoLat?: number | null,
    photoLng?: number | null,
    radiusMeters = GPS_BOUNDARY_RADIUS_METERS,
): GpsBoundaryResult {
    if (
        taskLocation == null ||
        !Number.isFinite(taskLocation.latitude) ||
        !Number.isFinite(taskLocation.longitude) ||
        photoLat == null ||
        photoLng == null ||
        !Number.isFinite(photoLat) ||
        !Number.isFinite(photoLng)
    ) {
        return { pass: false, message: GPS_FAIL_MESSAGE };
    }
    const distanceMeters = haversineMeters(
        taskLocation.latitude,
        taskLocation.longitude,
        photoLat,
        photoLng,
    );
    const pass = distanceMeters <= radiusMeters;
    return {
        pass,
        message: pass ? GPS_PASS_MESSAGE : GPS_FAIL_MESSAGE,
        distanceMeters,
    };
}

function toRadians(degrees: number): number {
    return (degrees * Math.PI) / 180;
}
