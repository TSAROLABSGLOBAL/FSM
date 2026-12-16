import { manipulateAsync, SaveFormat, type Action } from 'expo-image-manipulator';
import { decode as decodeJpeg } from 'jpeg-js';
import type { PixelBuffer } from './analyzePixels';

/** Longest edge used for on-device metrics — same working size as the server OpenCV gate. */
const WORKING_MAX_DIMENSION = 1024;

function base64ToUint8Array(base64: string): Uint8Array {
    const binary = globalThis.atob(base64);
    const bytes = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
        bytes[i] = binary.charCodeAt(i);
    }
    return bytes;
}

function resizeActions(width?: number, height?: number): Action[] {
    if (width != null && height != null && width > 0 && height > 0) {
        const longest = Math.max(width, height);
        if (longest <= WORKING_MAX_DIMENSION) return [];
        const scale = WORKING_MAX_DIMENSION / longest;
        return [
            {
                resize: {
                    width: Math.max(1, Math.round(width * scale)),
                    height: Math.max(1, Math.round(height * scale)),
                },
            },
        ];
    }
    return [{ resize: { width: WORKING_MAX_DIMENSION } }];
}

/** Downscale then decode so the Laplacian/Sobel pass stays interactive on a phone. */
export async function loadWorkingPixels(
    uri: string,
    width?: number,
    height?: number,
): Promise<PixelBuffer> {
    const result = await manipulateAsync(uri, resizeActions(width, height), {
        compress: 0.92,
        format: SaveFormat.JPEG,
        base64: true,
    });
    if (!result.base64) {
        throw new Error('Could not read image pixels for quality check.');
    }
    const decoded = decodeJpeg(base64ToUint8Array(result.base64), {
        useTArray: true,
        maxMemoryUsageInMB: 96,
    });
    return {
        width: decoded.width,
        height: decoded.height,
        rgba: decoded.data,
    };
}
