import { Dimensions, Platform } from 'react-native';
import Constants from 'expo-constants';
import * as Location from 'expo-location';
import * as FileSystem from 'expo-file-system/legacy';
import type { TaskLocation } from '../domain/entities/Task';

/** Metadata stamped at shutter time for vision photo integrity checks. */
export type CaptureMetadata = {
    gpsLatitude?: number;
    gpsLongitude?: number;
    capturedAt: string;
    orientation: 'portrait' | 'landscape';
    cameraModel?: string;
    imageWidth?: number;
    imageHeight?: number;
    fileSize?: number;
};

export type CapturedPhotoResult = {
    uri: string;
    mimeType: string;
    metadata: CaptureMetadata;
};

function deviceOrientation(): 'portrait' | 'landscape' {
    const { width, height } = Dimensions.get('window');
    return height >= width ? 'portrait' : 'landscape';
}

function orientationFromSize(width?: number, height?: number): 'portrait' | 'landscape' {
    if (width != null && height != null && width > 0 && height > 0) {
        return height >= width ? 'portrait' : 'landscape';
    }
    return deviceOrientation();
}

/** Prefer EXIF Model, then Expo device name, then a readable OS fallback. */
export function resolveCameraModel(exif?: Record<string, unknown> | null): string | undefined {
    const fromExif =
        (typeof exif?.Model === 'string' && exif.Model.trim()) ||
        (typeof exif?.model === 'string' && exif.model.trim()) ||
        null;
    if (fromExif) return fromExif;

    const deviceName = Constants.deviceName?.trim();
    if (deviceName) return deviceName;

    const brand = Platform.OS === 'ios' ? 'Apple' : Platform.OS === 'android' ? 'Android' : Platform.OS;
    return `${brand} device`;
}

/**
 * Device GPS only. Job-site coordinates must not be used as a fallback —
 * that would make META_GPS_GEOFENCE pass without a real capture location.
 */
async function resolveCaptureGps(): Promise<TaskLocation | undefined> {
    try {
        const permission = await Location.requestForegroundPermissionsAsync();
        if (permission.status !== 'granted') {
            return undefined;
        }
        const position = await Location.getCurrentPositionAsync({
            accuracy: Location.Accuracy.High,
        });
        return {
            latitude: position.coords.latitude,
            longitude: position.coords.longitude,
        };
    } catch {
        return undefined;
    }
}

async function resolveFileSize(uri: string): Promise<number | undefined> {
    try {
        const info = await FileSystem.getInfoAsync(uri);
        if (info.exists && typeof info.size === 'number') {
            return info.size;
        }
    } catch {
        // Best-effort — server still measures from bytes.
    }
    return undefined;
}

/**
 * Builds capture-time metadata for an in-app shutter press.
 * GPS is best-effort; dimensions/orientation prefer the captured image when available.
 */
export async function buildCaptureMetadata(params: {
    uri: string;
    width?: number;
    height?: number;
    exif?: Record<string, unknown> | null;
    capturedAt?: string;
}): Promise<CaptureMetadata> {
    const [location, fileSize] = await Promise.all([
        resolveCaptureGps(),
        resolveFileSize(params.uri),
    ]);

    return {
        gpsLatitude: location?.latitude,
        gpsLongitude: location?.longitude,
        capturedAt: params.capturedAt ?? new Date().toISOString(),
        orientation: orientationFromSize(params.width, params.height),
        cameraModel: resolveCameraModel(params.exif),
        imageWidth: params.width,
        imageHeight: params.height,
        fileSize,
    };
}
