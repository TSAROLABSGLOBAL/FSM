import {
    QUALITY_GUIDANCE,
    isSerialPhotoType,
    preferredOrientationForPhotoType,
    type CaptureOrientation,
    type QualityGuidanceMessage,
} from './guidance';

/** Working-size thresholds, aligned with WFMBackend ImageQualityProperties defaults. */
const MIN_BLUR_VARIANCE = 45;
const MIN_SHARPNESS = 8;
const MIN_BRIGHTNESS = 40;
const MAX_BRIGHTNESS = 220;
const MIN_CONTRAST = 20;
const MAX_SHADOW_CLIP_PERCENT = 35;
const MAX_HIGHLIGHT_CLIP_PERCENT = 30;
const SHAKE_AXIS_RATIO = 2.2;
const OBJECT_TOO_SMALL_FILL = 0.14;
const MOVE_CLOSER_FILL = 0.32;
const SERIAL_CENTER_EDGE_DENSITY = 0.035;
const EDGE_MAGNITUDE = 28;
const SHADOW_CLIP_LEVEL = 5;
const HIGHLIGHT_CLIP_LEVEL = 250;

export type DeviceQualityMetrics = {
    width: number;
    height: number;
    blurVariance: number;
    sharpness: number;
    brightness: number;
    contrast: number;
    shadowClipPercent: number;
    highlightClipPercent: number;
    subjectFill: number;
    shakeAxisRatio: number;
    serialCenterEdgeDensity: number;
};

export type DeviceQualityVerdict = {
    pass: boolean;
    /** True when pixels could not be read — caller should not block the technician. */
    skipped: boolean;
    guidance: QualityGuidanceMessage[];
    metrics?: DeviceQualityMetrics;
};

export type PixelBuffer = {
    width: number;
    height: number;
    /** RGBA, 4 bytes per pixel. */
    rgba: Uint8Array | Uint8ClampedArray;
};

/**
 * Runs the on-device quality checks against an already-decoded working-size bitmap.
 * Formulas match BufferedImageQualityAnalyzer (Laplacian variance + Tenengrad).
 */
export function analyzePixels(
    pixels: PixelBuffer,
    options: {
        photoType?: string;
        orientation?: CaptureOrientation;
    } = {},
): DeviceQualityVerdict {
    const { width, height, rgba } = pixels;
    if (width < 8 || height < 8 || rgba.length < width * height * 4) {
        return {
            pass: false,
            skipped: false,
            guidance: [QUALITY_GUIDANCE.IMAGE_BLURRY],
        };
    }

    const gray = new Float32Array(width * height);
    const histogram = new Int32Array(256);
    let brightnessSum = 0;
    let brightnessSq = 0;

    for (let i = 0; i < width * height; i++) {
        const o = i * 4;
        const luminance = 0.299 * rgba[o] + 0.587 * rgba[o + 1] + 0.114 * rgba[o + 2];
        gray[i] = luminance;
        histogram[Math.min(255, Math.max(0, Math.round(luminance)))]++;
        brightnessSum += luminance;
        brightnessSq += luminance * luminance;
    }

    const pixelCount = width * height;
    const brightness = brightnessSum / pixelCount;
    const contrast = Math.sqrt(Math.max(0, brightnessSq / pixelCount - brightness * brightness));
    const blurVariance = laplacianVariance(gray, width, height);
    const sobel = sobelStats(gray, width, height);
    const shadowClipPercent = clippedPercent(histogram, pixelCount, 0, SHADOW_CLIP_LEVEL);
    const highlightClipPercent = clippedPercent(histogram, pixelCount, HIGHLIGHT_CLIP_LEVEL, 255);
    const orientation =
        options.orientation ?? (height >= width ? 'portrait' : 'landscape');

    const metrics: DeviceQualityMetrics = {
        width,
        height,
        blurVariance: round2(blurVariance),
        sharpness: round2(sobel.sharpness),
        brightness: round2(brightness),
        contrast: round2(contrast),
        shadowClipPercent: round2(shadowClipPercent),
        highlightClipPercent: round2(highlightClipPercent),
        subjectFill: round2(sobel.subjectFill),
        shakeAxisRatio: round2(sobel.shakeAxisRatio),
        serialCenterEdgeDensity: round2(sobel.serialCenterEdgeDensity),
    };

    const guidance = collectGuidance(metrics, {
        photoType: options.photoType,
        orientation,
    });

    return {
        pass: guidance.length === 0,
        skipped: false,
        guidance,
        metrics,
    };
}

function collectGuidance(
    metrics: DeviceQualityMetrics,
    options: { photoType?: string; orientation: CaptureOrientation },
): QualityGuidanceMessage[] {
    const guidance: QualityGuidanceMessage[] = [];
    const preferred = preferredOrientationForPhotoType(options.photoType);
    if (preferred && preferred !== options.orientation) {
        guidance.push(preferred === 'landscape' ? QUALITY_GUIDANCE.LANDSCAPE : QUALITY_GUIDANCE.PORTRAIT);
    }

    const shaking =
        metrics.shakeAxisRatio >= SHAKE_AXIS_RATIO && metrics.blurVariance < MIN_BLUR_VARIANCE * 1.4;
    if (shaking) {
        guidance.push(QUALITY_GUIDANCE.CAMERA_SHAKING);
    } else if (metrics.blurVariance < MIN_BLUR_VARIANCE || metrics.sharpness < MIN_SHARPNESS) {
        guidance.push(QUALITY_GUIDANCE.IMAGE_BLURRY);
    }

    const lightingIssue =
        metrics.brightness < MIN_BRIGHTNESS ||
        metrics.brightness > MAX_BRIGHTNESS ||
        metrics.contrast < MIN_CONTRAST ||
        metrics.shadowClipPercent > MAX_SHADOW_CLIP_PERCENT ||
        metrics.highlightClipPercent > MAX_HIGHLIGHT_CLIP_PERCENT;
    if (lightingIssue) {
        guidance.push(QUALITY_GUIDANCE.IMPROVE_LIGHTING);
    }

    const serialType = isSerialPhotoType(options.photoType);
    const serialHidden =
        serialType &&
        (metrics.serialCenterEdgeDensity < SERIAL_CENTER_EDGE_DENSITY ||
            metrics.subjectFill < OBJECT_TOO_SMALL_FILL);
    if (serialHidden) {
        guidance.push(QUALITY_GUIDANCE.SERIAL_NOT_VISIBLE);
    } else if (metrics.subjectFill < OBJECT_TOO_SMALL_FILL) {
        guidance.push(QUALITY_GUIDANCE.OBJECT_TOO_SMALL);
    } else if (metrics.subjectFill < MOVE_CLOSER_FILL) {
        guidance.push(QUALITY_GUIDANCE.MOVE_CLOSER);
    }

    return unique(guidance);
}

/** 4-neighbour Laplacian variance — same kernel as the Java analyzer. */
function laplacianVariance(gray: Float32Array, width: number, height: number): number {
    if (width < 3 || height < 3) return 0;
    let sum = 0;
    let sumSq = 0;
    let count = 0;
    for (let y = 1; y < height - 1; y++) {
        const row = y * width;
        for (let x = 1; x < width - 1; x++) {
            const i = row + x;
            const value = gray[i - 1] + gray[i + 1] + gray[i - width] + gray[i + width] - 4 * gray[i];
            sum += value;
            sumSq += value * value;
            count++;
        }
    }
    const mean = sum / count;
    return Math.max(0, sumSq / count - mean * mean);
}

function sobelStats(gray: Float32Array, width: number, height: number) {
    let sharpnessTotal = 0;
    let horizEnergy = 0;
    let vertEnergy = 0;
    let sampleCount = 0;
    let minX = width;
    let minY = height;
    let maxX = 0;
    let maxY = 0;
    let edgePixels = 0;

    const x0 = Math.floor(width * 0.2);
    const x1 = Math.ceil(width * 0.8);
    const y0 = Math.floor(height * 0.2);
    const y1 = Math.ceil(height * 0.8);
    let centerCount = 0;
    let centerEdges = 0;

    for (let y = 1; y < height - 1; y++) {
        const row = y * width;
        for (let x = 1; x < width - 1; x++) {
            const i = row + x;
            const up = i - width;
            const down = i + width;
            const dx =
                gray[up + 1] +
                2 * gray[i + 1] +
                gray[down + 1] -
                (gray[up - 1] + 2 * gray[i - 1] + gray[down - 1]);
            const dy =
                gray[down - 1] +
                2 * gray[down] +
                gray[down + 1] -
                (gray[up - 1] + 2 * gray[up] + gray[up + 1]);
            const mag = Math.sqrt(dx * dx + dy * dy);
            sharpnessTotal += mag;
            horizEnergy += dx * dx;
            vertEnergy += dy * dy;
            sampleCount++;

            if (mag >= EDGE_MAGNITUDE) {
                edgePixels++;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }

            if (x >= x0 && x < x1 && y >= y0 && y < y1) {
                centerCount++;
                if (mag >= EDGE_MAGNITUDE) centerEdges++;
            }
        }
    }

    const subjectFill =
        edgePixels > 12 && maxX >= minX && maxY >= minY
            ? ((maxX - minX + 1) * (maxY - minY + 1)) / (width * height)
            : 0;
    const weaker = Math.min(horizEnergy, vertEnergy);
    const stronger = Math.max(horizEnergy, vertEnergy);
    const shakeAxisRatio = weaker > 1e-3 ? stronger / weaker : 1;

    return {
        sharpness: sampleCount === 0 ? 0 : sharpnessTotal / sampleCount,
        subjectFill,
        shakeAxisRatio,
        serialCenterEdgeDensity: centerCount === 0 ? 0 : centerEdges / centerCount,
    };
}

function clippedPercent(histogram: Int32Array, pixelCount: number, fromLevel: number, toLevel: number): number {
    if (pixelCount === 0) return 0;
    let clipped = 0;
    for (let level = fromLevel; level <= toLevel; level++) {
        clipped += histogram[level];
    }
    return (clipped / pixelCount) * 100;
}

function unique(messages: QualityGuidanceMessage[]): QualityGuidanceMessage[] {
    return [...new Set(messages)];
}

function round2(value: number): number {
    return Number.isFinite(value) ? Math.round(value * 100) / 100 : 0;
}
