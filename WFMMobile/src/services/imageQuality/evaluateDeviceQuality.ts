import { analyzePixels, type DeviceQualityVerdict } from './analyzePixels';
import type { CaptureOrientation } from './guidance';
import { loadWorkingPixels } from './loadWorkingPixels';

export type { DeviceQualityVerdict };

/**
 * On-device quality gate run after shutter (or gallery pick) and before upload.
 * Decode failures skip the gate so a field technician is not blocked; the server
 * OpenCV check remains the authority after upload.
 */
export async function evaluateDeviceQuality(params: {
    uri: string;
    width?: number;
    height?: number;
    photoType?: string;
    orientation?: CaptureOrientation;
}): Promise<DeviceQualityVerdict> {
    try {
        const pixels = await loadWorkingPixels(params.uri, params.width, params.height);
        return analyzePixels(pixels, {
            photoType: params.photoType,
            orientation: params.orientation,
        });
    } catch (err) {
        console.warn('[vision] on-device quality check skipped', err);
        return { pass: true, skipped: true, guidance: [] };
    }
}
