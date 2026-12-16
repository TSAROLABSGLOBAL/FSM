/** Technician-facing copy for the on-device quality gate. Keep these strings stable. */
export const QUALITY_GUIDANCE = {
    MOVE_CLOSER: 'Move closer',
    IMPROVE_LIGHTING: 'Improve lighting',
    CAMERA_SHAKING: 'Camera shaking detected',
    OBJECT_TOO_SMALL: 'Object too small',
    IMAGE_BLURRY: 'Image blurry',
    SERIAL_NOT_VISIBLE: 'Serial number not visible',
    LANDSCAPE: 'Capture in landscape mode',
    PORTRAIT: 'Capture in portrait mode',
} as const;

export type QualityGuidanceMessage = (typeof QUALITY_GUIDANCE)[keyof typeof QUALITY_GUIDANCE];

export type CaptureOrientation = 'portrait' | 'landscape';

/**
 * Preferred shutter orientation by evidence type. Types not listed are not orientation-gated
 * on the device (the server still records whatever was captured).
 */
const PREFERRED_ORIENTATION: Record<string, CaptureOrientation> = {
    ONT_SERIAL_LABEL: 'landscape',
    POWER_METER: 'landscape',
    ACTIVATION_SCREEN: 'portrait',
    ONT_MOUNTED: 'portrait',
    FIBER_CABINET: 'portrait',
    PREMISE: 'landscape',
    DROP_FIBER: 'landscape',
    CABLING_WIRING: 'portrait',
};

export function preferredOrientationForPhotoType(photoType?: string): CaptureOrientation | undefined {
    if (!photoType) return undefined;
    return PREFERRED_ORIENTATION[photoType];
}

export function isSerialPhotoType(photoType?: string): boolean {
    return !!photoType && /SERIAL/i.test(photoType);
}

/** Live viewfinder tips shown before shutter — orientation only; other checks run after capture. */
export function liveCaptureHints(photoType?: string): QualityGuidanceMessage[] {
    const hints: QualityGuidanceMessage[] = [];
    const orientation = preferredOrientationForPhotoType(photoType);
    if (orientation === 'landscape') hints.push(QUALITY_GUIDANCE.LANDSCAPE);
    if (orientation === 'portrait') hints.push(QUALITY_GUIDANCE.PORTRAIT);
    return hints;
}
