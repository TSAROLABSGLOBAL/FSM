// Vision API — validation profile and task-scoped photo upload (WFMBackend /api/v1/vision)

import { Platform } from 'react-native';
import { BACKEND_DEV_MOCK_JWT, getTaskApiBaseUrl, isMockMode, taskApiClient, tokenStorage, usesNgrokTunnel } from './apiClient';
import { TaskLocation } from '../../domain/entities/Task';

export interface RequiredPhoto {
    photoSlot: number;
    photoType: string;
    label: string;
    sampleImage?: string | null;
    sampleNote?: string | null;
    minPhotos?: number | null;
    maxPhotos?: number | null;
}

/**
 * The backend answers validation-profile with an empty 200 for tasks that have no vision
 * config, while every other vision endpoint answers 409 — so an empty profile means
 * "vision is not configured", and the remaining endpoints must not be called.
 */
export function hasVisionRules(profile: ValidationProfile | null | undefined): boolean {
    if (!profile) return false;
    return profile.requiredPhotos.length > 0 || (profile.validationRules?.length ?? 0) > 0;
}

export function resolvedMinPhotos(required: RequiredPhoto): number {
    return required.minPhotos != null && required.minPhotos > 0 ? required.minPhotos : 1;
}

export function resolvedMaxPhotos(required: RequiredPhoto): number {
    return required.maxPhotos != null && required.maxPhotos > 0 ? required.maxPhotos : 5;
}

export interface AssignedInventoryResource {
    resourceId?: string;
    serialNumber?: string;
    partNumber?: string;
    name?: string;
    expectedFromLabel?: Record<string, string>;
}

export interface AssignedInventory {
    requiresInventory: boolean;
    reservationNumber?: string | null;
    assignedResources: AssignedInventoryResource[];
}

export interface ValidationProfile {
    taskInstanceId: string;
    taskDefinitionId: string;
    validationProfileId?: string | null;
    taskName: string;
    taskStatus: string;
    processId: string;
    demoMode: boolean;
    requiredPhotos: RequiredPhoto[];
    validationRules?: unknown[];
    assignedInventory?: AssignedInventory | null;
}

/** `GET /api/v1/vision/health` — `providerId` is `demo-stub` until a pixel-reading provider is wired. */
export interface VisionHealth {
    status: string;
    service: string;
    demoMode: boolean;
    providerId?: string;
    validationTasks?: number;
}

export const DEMO_STUB_PROVIDER_ID = 'demo-stub';

/** Backend photo status set when the OpenCV quality gate rejected the upload. */
export const PHOTO_STATUS_QUALITY_FAILED = 'quality_failed';

/** One of the nine OpenCV quality gates, e.g. blur, exposure, corruption. */
export interface ImageQualityCheck {
    id: string;
    label: string;
    pass: boolean;
    skipped: boolean;
    measured?: number;
    requirement?: string;
    reason?: string;
}

export interface ImageQualityReport {
    pass: boolean;
    /** `pass` | `fail` | `skipped` — `skipped` means the gate did not run, not that it succeeded. */
    status: string;
    summary: string;
    analyzer?: string;
    width?: number;
    height?: number;
    megapixels?: number;
    checks: ImageQualityCheck[];
    failureReasons: string[];
    metrics?: Record<string, number | boolean | string>;
    checkedAt?: string;
}

export function qualityFailed(report?: ImageQualityReport | null): boolean {
    return report?.status === 'fail';
}

export function qualityPassed(report?: ImageQualityReport | null): boolean {
    return report?.status === 'pass';
}

export interface TaskVisionPhoto {
    id: string;
    taskInstanceId: string;
    photoSlot: number;
    photoType: string;
    status: string;
    contentHash?: string;
    /** Capture-point GPS for this image (not the task job-site location). */
    gpsLat?: number;
    gpsLng?: number;
    uploadedAt?: string;
    /** Device shutter / pick time when available. */
    capturedAt?: string;
    orientation?: string;
    cameraModel?: string;
    fileSize?: number;
    width?: number;
    height?: number;
    downloadUrl?: string;
    qualityCheck?: ImageQualityReport | null;
    /** Filename the technician uploaded (not the expected sampleImage). */
    originalFileName?: string;
}

/** Capture-time fields sent with POST /photos (in-app camera stamps these at shutter). */
export type PhotoCaptureUploadMeta = {
    gpsLat?: number;
    gpsLng?: number;
    capturedAt?: string;
    orientation?: string;
    cameraModel?: string;
    width?: number;
    height?: number;
    fileSize?: number;
};

export interface TaskEvaluationResult {
    taskInstanceId: string;
    taskDefinitionId: string;
    taskName: string;
    pass: boolean;
    canComplete: boolean;
    message: string;
    requiresSupervisorReview?: boolean;
    confidenceScore?: number;
    providerId?: string;
    decisionReport?: DecisionReport;
    slots?: Array<{
        photoSlot: number;
        photoType: string;
        label: string;
        uploadedPhotos: number;
        minPhotos: number;
        complete: boolean;
        pass: boolean;
    }>;
}

export interface DecisionReport {
    approvedReasons?: string[];
    rejectedReasons?: string[];
    warningReasons?: string[];
}

export interface EvaluatedRule {
    ruleId: string;
    name: string;
    pass: boolean;
    outcome?: string;
    severity?: string;
    confidence?: number;
    message?: string;
    decisionMessage?: string;
    expectedValue?: string;
    actualValue?: string;
}

export interface PhotoValidationResult {
    photoId: string;
    photoSlot: number;
    photoType: string;
    pass: boolean;
    supported: boolean;
    message: string;
    extractedValue?: string;
    expectedValue?: string;
    providerId?: string;
    requiresSupervisorReview?: boolean;
    confidenceScore?: number;
    evaluatedRules?: EvaluatedRule[];
    decisionReport?: DecisionReport;
}

const FIBER_DEMO_PROFILES: Record<string, Omit<ValidationProfile, 'taskInstanceId'>> = {
    '5dfff63611e7a5390b75a50f': {
        taskDefinitionId: 'feasibility-step-1',
        taskName: 'Feasibility & Site Survey',
        taskStatus: 'completed',
        processId: 'fiber_feasibility_check',
        demoMode: true,
        requiredPhotos: [
            { photoSlot: 1, photoType: 'FIBER_CABINET', label: 'Fiber Cabinet' },
            { photoSlot: 2, photoType: 'PREMISE', label: 'Customer Premise' },
            { photoSlot: 3, photoType: 'DROP_FIBER', label: 'Drop Fiber Route' },
        ],
        assignedInventory: null,
    },
    '21d8e9246765f02cfb02c525': {
        taskDefinitionId: 'feasibility-step-2',
        taskName: 'Drop Fiber & Splice',
        taskStatus: 'completed',
        processId: 'fiber_feasibility_check',
        demoMode: true,
        requiredPhotos: [
            { photoSlot: 1, photoType: 'DROP_FIBER', label: 'Cable Specification' },
            { photoSlot: 2, photoType: 'DROP_FIBER', label: 'Manufacturer Label' },
            { photoSlot: 3, photoType: 'CABLING_WIRING', label: 'Cable Routing' },
        ],
        assignedInventory: {
            requiresInventory: true,
            assignedResources: [{ partNumber: 'FBR-CABLE-100', name: 'Fiber Cable Drum' }],
        },
    },
    '7ff4f6e53261782ba341ff25': {
        taskDefinitionId: 'feasibility-step-3',
        taskName: 'ONT Install & Activation',
        taskStatus: 'pending',
        processId: 'fiber_feasibility_check',
        demoMode: true,
        requiredPhotos: [
            { photoSlot: 1, photoType: 'ONT_SERIAL_LABEL', label: 'ONT Serial Label', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 2, photoType: 'ONT_MOUNTED', label: 'Mounted ONT', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 3, photoType: 'POWER_METER', label: 'Power Meter', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 4, photoType: 'ACTIVATION_SCREEN', label: 'Activation Screen', minPhotos: 1, maxPhotos: 5 },
        ],
        assignedInventory: {
            requiresInventory: true,
            assignedResources: [{ serialNumber: '41444', name: 'ONT-GPON', partNumber: 'ONT-3200' }],
        },
    },
    capture_evidence: {
        taskDefinitionId: 'capture_evidence',
        taskName: 'ONT/CPE Replacement Evidence',
        taskStatus: 'pending',
        processId: 'fiber_equipment_replacement',
        demoMode: true,
        requiredPhotos: [
            { photoSlot: 1, photoType: 'FAULTY_SERIAL_LABEL', label: 'Faulty Serial (Returned)', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 2, photoType: 'NEW_ONT_SERIAL_LABEL', label: 'New ONT Serial Label', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 3, photoType: 'ONT_MOUNTED', label: 'New Equipment Mounted', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 4, photoType: 'SERVICE_TEST_SCREEN', label: 'Service Test Screen', minPhotos: 1, maxPhotos: 5 },
        ],
        assignedInventory: {
            requiresInventory: true,
            assignedResources: [{ serialNumber: '41444', name: 'ONT-GPON', partNumber: 'ONT-3200' }],
        },
    },
    verify_equipment: {
        taskDefinitionId: 'verify_equipment',
        taskName: 'Verify Equipment (Before)',
        taskStatus: 'pending',
        processId: 'fiber_equipment_replacement',
        demoMode: true,
        requiredPhotos: [
            { photoSlot: 1, photoType: 'FAULTY_SERIAL_LABEL', label: 'Faulty Equipment Serial', minPhotos: 1, maxPhotos: 5 },
            { photoSlot: 2, photoType: 'ONT_MOUNTED', label: 'Equipment Before Replacement', minPhotos: 1, maxPhotos: 5 },
        ],
        assignedInventory: null,
    },
};

/** Mock-mode profiles for runtime tasks whose instance ids are not fixed, keyed by task definition id. */
const DEMO_PROFILES_BY_TASK_DEFINITION: Record<string, Omit<ValidationProfile, 'taskInstanceId'>> = {
    'roofing-minor-repair': {
        taskDefinitionId: 'roofing-minor-repair',
        validationProfileId: 'TASK-ROOF-MINOR-REPAIR',
        taskName: 'Complete Minor Repair',
        taskStatus: 'pending',
        processId: 'roofing_inspection_repair',
        demoMode: true,
        requiredPhotos: [
            {
                photoSlot: 1,
                photoType: 'REPAIR_DAMAGE_BEFORE',
                label: 'Before Repair – Damage Evidence',
                sampleImage: 'REPAIR-01-Damage-Evidence-Before.jpg',
                sampleNote: 'Damaged area before work starts — missing/lifted shingles and torn flashing visible',
                minPhotos: 1,
                maxPhotos: 5,
            },
            {
                photoSlot: 2,
                photoType: 'REPAIR_COMPLETED_AFTER',
                label: 'After Repair – Completed Work',
                sampleImage: 'REPAIR-02-Completed-Work-After.jpg',
                sampleNote: 'Same area after repair — new shingles aligned, flashing sealed, debris cleared',
                minPhotos: 1,
                maxPhotos: 5,
            },
        ],
        validationRules: [
            {
                ruleId: 'MR_DAMAGE_DETECTED',
                photoSlot: 1,
                failMessage: 'Damage evidence not detected — capture the damaged area before starting the repair',
            },
            {
                ruleId: 'MR_REPAIR_COMPLETED',
                photoSlot: 2,
                failMessage: 'Completed work not confirmed — damage still visible in the after-repair photo',
            },
        ],
        assignedInventory: null,
    },
    'roofing-temporary-mitigation': {
        taskDefinitionId: 'roofing-temporary-mitigation',
        validationProfileId: 'TASK-ROOF-LEAK-MITIGATION',
        taskName: 'Temporary Leak Mitigation',
        taskStatus: 'pending',
        processId: 'roofing_emergency_leak',
        demoMode: true,
        requiredPhotos: [
            {
                photoSlot: 1,
                photoType: 'LEAK_DAMAGE_BEFORE',
                label: 'Before Repair – Leak/Damage Evidence',
                sampleImage: 'LEAK-01-Damage-Evidence-Before.jpg',
                sampleNote: 'Leaking area before work starts — missing shingles, exposed decking or water staining visible',
                minPhotos: 1,
                maxPhotos: 5,
            },
            {
                photoSlot: 2,
                photoType: 'LEAK_MITIGATION_COMPLETED',
                label: 'After Repair – Completed Mitigation',
                sampleImage: 'LEAK-04-Mitigation-Completed-After.jpg',
                sampleNote: 'Same area after mitigation — leak source sealed, no exposed decking, debris cleared',
                minPhotos: 1,
                maxPhotos: 5,
            },
        ],
        validationRules: [
            {
                ruleId: 'LM_DAMAGE_DETECTED',
                photoSlot: 1,
                failMessage: 'Leak/damage evidence not detected — capture the leaking area before starting mitigation',
            },
            {
                ruleId: 'LM_MITIGATION_COMPLETED',
                photoSlot: 2,
                failMessage: 'Completed mitigation not confirmed — leak source still exposed in the after-repair photo',
            },
        ],
        assignedInventory: null,
    },
};

/** BPMN element ids used as the task definition id for runtime tasks, mapped to their seeded keys. */
const BPMN_TASK_DEFINITION_ALIASES: Record<string, string> = {
    Task_MinorRepair: 'roofing-minor-repair',
    Task_LeakMitigation: 'roofing-temporary-mitigation',
};

const mockUploadedPhotos: Record<string, TaskVisionPhoto[]> = {};
const mockProfilesByTaskId: Record<string, ValidationProfile> = {};

function normalizeFileName(name?: string | null): string {
    if (!name) return '';
    const leaf = name.split(/[\\/]/).pop() ?? name;
    return leaf.toLowerCase().replace(/[^a-z0-9]/g, '');
}

/** Mirrors the backend demo gate: the uploaded file name must match the slot's sampleImage. */
function mockSampleImageMatches(required: RequiredPhoto | undefined, uploadedFileName?: string): boolean {
    const expected = required?.sampleImage?.trim();
    if (!expected) return true;
    return normalizeFileName(uploadedFileName) === normalizeFileName(expected);
}

function mockFailMessage(profile: ValidationProfile | undefined, photoSlot: number): string {
    const rules = (profile?.validationRules ?? []) as Array<{ photoSlot?: number; failMessage?: string }>;
    return rules.find((rule) => rule.photoSlot === photoSlot && rule.failMessage?.trim())?.failMessage
        ?? 'Photo validation failed.';
}

const MOCK_QUALITY_CHECK_IDS: Array<[string, string]> = [
    ['corruption', 'Image corruption'],
    ['resolution', 'Resolution check'],
    ['blur', 'Blur detection'],
    ['sharpness', 'Sharpness'],
    ['brightness', 'Brightness'],
    ['contrast', 'Contrast'],
    ['noise', 'Noise detection'],
    ['color', 'Color validation'],
    ['exposure', 'Exposure check'],
];

/** Mirrors the backend report shape so the mock demo exercises the same UI states. */
function mockQualityReport(failedCheckIds: string[] = []): ImageQualityReport {
    const reasons: Record<string, string> = {
        blur: 'Blurred image — hold the camera steady and let it focus before capturing',
        corruption: 'Image corrupted — the file could not be decoded',
        brightness: 'Image too dark — switch on a light or use the camera flash',
        exposure: 'Overexposed — 42% of the frame is blown out to white',
    };
    const checks: ImageQualityCheck[] = MOCK_QUALITY_CHECK_IDS.map(([id, label]) => ({
        id,
        label,
        pass: !failedCheckIds.includes(id),
        skipped: false,
        reason: failedCheckIds.includes(id) ? (reasons[id] ?? `${label} failed`) : undefined,
    }));
    const failed = failedCheckIds.length > 0;
    return {
        pass: !failed,
        status: failed ? 'fail' : 'pass',
        summary: failed ? 'Quality check failed' : 'Quality check success',
        analyzer: 'opencv-4.9.0 (mock)',
        width: 1920,
        height: 1440,
        megapixels: 2.76,
        checks,
        failureReasons: checks.filter((c) => !c.pass).map((c) => c.reason!),
        checkedAt: new Date().toISOString(),
    };
}

async function buildFilePayload(fileUri: string, fileName: string, mimeType?: string): Promise<any> {
    const type = mimeType || 'image/jpeg';
    if (Platform.OS === 'web') {
        const res = await fetch(fileUri);
        const blob = await res.blob();
        return new File([blob], fileName, { type: blob.type || type });
    }
    if (fileUri.startsWith('data:')) {
        return { uri: fileUri, type, name: fileName };
    }
    if (fileUri.startsWith('http://') || fileUri.startsWith('https://')) {
        const res = await fetch(fileUri);
        if (!res.ok) {
            throw new Error(`Could not read image for upload (${res.status})`);
        }
        const blob = await res.blob();
        const dataUri = await new Promise<string>((resolve, reject) => {
            const reader = new FileReader();
            reader.onload = () => resolve(String(reader.result));
            reader.onerror = () => reject(new Error('Could not read image bytes'));
            reader.readAsDataURL(blob);
        });
        return { uri: dataUri, type, name: fileName };
    }
    return { uri: fileUri, type, name: fileName };
}

function mapDecisionReport(raw: any): DecisionReport | undefined {
    if (!raw) return undefined;
    return {
        approvedReasons: raw.approvedReasons ?? raw.approved_reasons,
        rejectedReasons: raw.rejectedReasons ?? raw.rejected_reasons,
        warningReasons: raw.warningReasons ?? raw.warning_reasons,
    };
}

function mapValidationResult(raw: any, photoId: string): PhotoValidationResult {
    return {
        photoId: raw.photoId ?? raw.photo_id ?? photoId,
        photoSlot: raw.photoSlot ?? raw.photo_slot ?? 0,
        photoType: raw.photoType ?? raw.photo_type ?? '',
        pass: Boolean(raw.pass),
        supported: raw.supported !== false,
        message: raw.message ?? '',
        extractedValue: raw.extractedValue ?? raw.extracted_value,
        expectedValue: raw.expectedValue ?? raw.expected_value,
        providerId: raw.providerId ?? raw.provider_id,
        requiresSupervisorReview:
            raw.requiresSupervisorReview ?? raw.requires_supervisor_review ?? false,
        confidenceScore: raw.confidenceScore ?? raw.confidence_score,
        evaluatedRules: Array.isArray(raw.evaluatedRules ?? raw.evaluated_rules)
            ? (raw.evaluatedRules ?? raw.evaluated_rules).map((rule: any) => ({
                  ruleId: rule.ruleId ?? rule.rule_id,
                  name: rule.name,
                  pass: Boolean(rule.pass),
                  outcome: rule.outcome,
                  severity: rule.severity,
                  confidence: rule.confidence,
                  message: rule.message,
                  decisionMessage: rule.decisionMessage ?? rule.decision_message,
                  expectedValue: rule.expectedValue ?? rule.expected_value,
                  actualValue: rule.actualValue ?? rule.actual_value,
              }))
            : undefined,
        decisionReport: mapDecisionReport(raw.decisionReport ?? raw.decision_report),
    };
}

function normalizeDownloadUrl(url?: string): string | undefined {
    if (!url) return undefined;
    const base = String(taskApiClient.defaults.baseURL ?? '').replace(/\/$/, '');
    if (url.startsWith('http')) return url;
    if (url.startsWith('/') && base) return `${base}${url}`;
    return url;
}

function mapQualityCheck(raw: any): ImageQualityCheck {
    return {
        id: raw.id,
        label: raw.label,
        pass: raw.pass !== false,
        skipped: raw.skipped === true,
        measured: raw.measured ?? undefined,
        requirement: raw.requirement ?? undefined,
        reason: raw.reason ?? undefined,
    };
}

function mapQualityReport(raw: any): ImageQualityReport | null {
    if (!raw) return null;
    const status = raw.status ?? (raw.pass ? 'pass' : 'fail');
    return {
        pass: raw.pass !== false,
        status,
        summary:
            raw.summary ??
            (status === 'fail' ? 'Quality check failed' : status === 'pass' ? 'Quality check success' : ''),
        analyzer: raw.analyzer ?? undefined,
        width: raw.width ?? undefined,
        height: raw.height ?? undefined,
        megapixels: raw.megapixels ?? undefined,
        checks: Array.isArray(raw.checks) ? raw.checks.map(mapQualityCheck) : [],
        failureReasons: Array.isArray(raw.failureReasons)
            ? raw.failureReasons
            : Array.isArray(raw.failure_reasons)
              ? raw.failure_reasons
              : [],
        metrics: raw.metrics ?? undefined,
        checkedAt: raw.checkedAt ?? raw.checked_at,
    };
}

function mapPhoto(raw: any): TaskVisionPhoto {
    const gpsLat = raw.gpsLat ?? raw.gps_lat ?? raw.gpsLatitude ?? raw.gps_latitude;
    const gpsLng = raw.gpsLng ?? raw.gps_lng ?? raw.gpsLongitude ?? raw.gps_longitude;
    return {
        id: raw.id ?? raw.photoId,
        taskInstanceId: raw.taskInstanceId ?? raw.task_instance_id,
        photoSlot: raw.photoSlot ?? raw.capture_step ?? raw.captureStep,
        photoType: raw.photoType ?? raw.photo_type,
        status: raw.status ?? 'uploaded',
        contentHash: raw.contentHash ?? raw.content_hash,
        gpsLat: gpsLat != null ? Number(gpsLat) : undefined,
        gpsLng: gpsLng != null ? Number(gpsLng) : undefined,
        uploadedAt: raw.uploadedAt ?? raw.uploaded_at,
        capturedAt: raw.capturedAt ?? raw.captured_at ?? raw.captureTime ?? raw.capture_time,
        orientation: raw.orientation,
        cameraModel: raw.cameraModel ?? raw.camera_model,
        fileSize: raw.fileSize ?? raw.file_size,
        width: raw.width,
        height: raw.height,
        downloadUrl: normalizeDownloadUrl(raw.downloadUrl ?? raw.download_url),
        qualityCheck: mapQualityReport(raw.qualityCheck ?? raw.quality_check),
        originalFileName: raw.originalFileName ?? raw.original_file_name ?? undefined,
    };
}

async function ensureVisionAuthToken(): Promise<string | null> {
    const existing = await tokenStorage.get();
    if (existing) return existing;
    if (process.env.EXPO_PUBLIC_ALLOW_AUTH_MOCK_FALLBACK === 'true') {
        await tokenStorage.set(BACKEND_DEV_MOCK_JWT);
        return BACKEND_DEV_MOCK_JWT;
    }
    return null;
}

async function postVisionMultipart(path: string, form: FormData): Promise<any> {
    const token = await ensureVisionAuthToken();
    if (!token) {
        const err: any = new Error('Session expired. Log out and sign in again.');
        err.response = { status: 401, data: { detail: err.message } };
        throw err;
    }

    const baseUrl = getTaskApiBaseUrl();
    const headers: Record<string, string> = { Authorization: `Bearer ${token}` };
    if (usesNgrokTunnel() || baseUrl.includes('ngrok')) {
        headers['ngrok-skip-browser-warning'] = 'true';
    }

    const uploadWithFetch = async (): Promise<any> => {
        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 120000);
        try {
            const res = await fetch(`${baseUrl}${path}`, {
                method: 'POST',
                headers,
                body: form,
                signal: controller.signal,
            });
            const text = await res.text();
            let data: any = null;
            if (text) {
                try {
                    data = JSON.parse(text);
                } catch {
                    data = { message: text };
                }
            }
            if (!res.ok) {
                const message = data?.detail ?? data?.message ?? `Upload failed (${res.status})`;
                const err: any = new Error(message);
                err.response = { status: res.status, data };
                throw err;
            }
            return data;
        } finally {
            clearTimeout(timeout);
        }
    };

    if (Platform.OS !== 'web') {
        return uploadWithFetch();
    }

    try {
        const resp = await taskApiClient.post(path, form, {
            timeout: 120000,
            maxBodyLength: Infinity,
            maxContentLength: Infinity,
        });
        return resp.data;
    } catch (err: any) {
        if (err?.code === 'ERR_NETWORK' || !err?.response) {
            return uploadWithFetch();
        }
        throw err;
    }
}

function wrapUploadError(err: any): never {
    const status = err?.response?.status;
    const code = err?.code;
    const data = err?.response?.data;
    let message = data?.detail ?? data?.message ?? err?.message;
    // Backends without an explicit multipart limit report an oversized upload as a generic 500.
    if (status === 413 || (status === 500 && message === 'An unexpected error occurred')) {
        message =
            typeof data?.detail === 'string' && status === 413
                ? data.detail
                : 'Photo is too large to upload. Retake it at a lower resolution and try again.';
    } else if (!message || message === 'Network Error') {
        if (status === 401 || status === 403) {
            message = 'Session expired or not authorized. Log out and sign in again.';
        } else if (code === 'ECONNABORTED' || err?.name === 'AbortError') {
            message = 'Upload timed out. Check that the backend is running.';
        } else if (code === 'ERR_NETWORK' || !status) {
            const base = getTaskApiBaseUrl();
            message = `Cannot reach backend at ${base || '(not set)'}. On a physical phone set EXPO_PUBLIC_WFM_BACKEND_URL=http://YOUR_PC_LAN_IP:8080 in WFMMobile/.env.local and restart Expo.`;
        } else {
            message = `Upload failed (${status})`;
        }
    }
    const resolved = typeof message === 'string' ? message : 'Upload failed';
    const wrapped: any = new Error(resolved);
    // Callers read `response.data.detail`, so it has to carry the resolved message, not the raw one.
    wrapped.response = { status, data: { ...(data ?? {}), detail: resolved } };
    throw wrapped;
}

function demoProfileForTask(taskInstanceId: string, taskDefinitionId?: string): ValidationProfile | null {
    const definitionKey = taskDefinitionId
        ? BPMN_TASK_DEFINITION_ALIASES[taskDefinitionId] ?? taskDefinitionId
        : undefined;
    const template =
        FIBER_DEMO_PROFILES[taskInstanceId]
        ?? (definitionKey ? DEMO_PROFILES_BY_TASK_DEFINITION[definitionKey] : undefined);
    if (!template) return null;
    return { taskInstanceId, ...template };
}

export const visionService = {
    async getHealth(): Promise<VisionHealth | null> {
        if (isMockMode()) {
            return {
                status: 'healthy',
                service: 'vision',
                demoMode: true,
                providerId: DEMO_STUB_PROVIDER_ID,
            };
        }
        try {
            const resp = await taskApiClient.get<VisionHealth>('/api/v1/vision/health');
            return resp.data;
        } catch {
            return null;
        }
    },

    /** Returns null when this task has no vision validation (not an error for the UI). */
    async getValidationProfile(taskInstanceId: string, taskDefinitionId?: string): Promise<ValidationProfile | null> {
        if (isMockMode()) {
            const profile = demoProfileForTask(taskInstanceId, taskDefinitionId);
            if (profile) mockProfilesByTaskId[taskInstanceId] = profile;
            return profile;
        }
        try {
            const resp = await taskApiClient.get<ValidationProfile>(
                `/api/v1/vision/tasks/${taskInstanceId}/validation-profile`,
            );
            return resp.data;
        } catch (err: any) {
            const status = err?.response?.status;
            const detail =
                err?.response?.data?.detail ??
                err?.response?.data?.message ??
                err?.message;
            // Known fiber demo tasks: fall back to bundled profile when backend vision is unreachable.
            const demoFallback = demoProfileForTask(taskInstanceId, taskDefinitionId);
            if (demoFallback && (status === 404 || status === 409 || !status)) {
                console.warn(
                    `[vision] validation-profile failed (${status ?? 'network'}); using demo profile for ${taskInstanceId}`,
                    detail,
                );
                return demoFallback;
            }
            if (status === 404 || status === 409) return null;
            if (status === 401 || status === 403) {
                throw new Error('Session expired or not authorized. Log out and sign in again.');
            }
            throw err;
        }
    },

    async listPhotos(taskInstanceId: string): Promise<TaskVisionPhoto[]> {
        if (isMockMode()) {
            return mockUploadedPhotos[taskInstanceId] ?? [];
        }
        const resp = await taskApiClient.get<{ photos: any[]; count: number }>(
            `/api/v1/vision/tasks/${taskInstanceId}/photos`,
        );
        return (resp.data.photos ?? []).map(mapPhoto);
    },

    async uploadPhoto(
        taskInstanceId: string,
        fileUri: string,
        fileName: string,
        photoSlot: number,
        photoType: string,
        location?: TaskLocation,
        mimeType?: string,
        demoFail?: boolean,
        demoPass?: boolean,
        capturedAt?: string,
        captureMeta?: PhotoCaptureUploadMeta,
    ): Promise<TaskVisionPhoto> {
        const meta: PhotoCaptureUploadMeta = {
            gpsLat: captureMeta?.gpsLat ?? location?.latitude,
            gpsLng: captureMeta?.gpsLng ?? location?.longitude,
            capturedAt: captureMeta?.capturedAt ?? capturedAt ?? new Date().toISOString(),
            orientation: captureMeta?.orientation,
            cameraModel: captureMeta?.cameraModel,
            width: captureMeta?.width,
            height: captureMeta?.height,
            fileSize: captureMeta?.fileSize,
        };
        const captureTime = meta.capturedAt ?? new Date().toISOString();
        if (isMockMode()) {
            const quality = demoFail
                ? mockQualityReport(['blur'])
                : mockQualityReport();
            const photo: TaskVisionPhoto = {
                id: `mock_photo_${Date.now()}`,
                taskInstanceId,
                photoSlot,
                photoType,
                status: quality.pass ? 'uploaded' : PHOTO_STATUS_QUALITY_FAILED,
                uploadedAt: new Date().toISOString(),
                capturedAt: captureTime,
                gpsLat: meta.gpsLat,
                gpsLng: meta.gpsLng,
                orientation: meta.orientation,
                cameraModel: meta.cameraModel,
                width: meta.width,
                height: meta.height,
                fileSize: meta.fileSize,
                qualityCheck: quality,
                originalFileName: fileName,
            };
            const existing = mockUploadedPhotos[taskInstanceId] ?? [];
            if (existing.filter((p) => p.photoSlot === photoSlot).length >= 5) {
                const err: any = new Error('Maximum 5 photo(s) allowed for this slot');
                err.response = { status: 409, data: { detail: err.message } };
                throw err;
            }
            mockUploadedPhotos[taskInstanceId] = [...existing, photo];
            return photo;
        }

        const form = new FormData();
        const uploadName = demoFail ? `demo-fail-${fileName}` : fileName;
        try {
            // Filename for sample-image matching must come from the multipart part name only.
            form.append('file', await buildFilePayload(fileUri, uploadName, mimeType));
            form.append('photoSlot', String(photoSlot));
            form.append('photoType', photoType);
            // Per-photo capture GPS — each image may be taken at a different physical location.
            if (meta.gpsLat != null) form.append('gpsLat', String(meta.gpsLat));
            if (meta.gpsLng != null) form.append('gpsLng', String(meta.gpsLng));
            form.append('capturedAt', captureTime);
            if (meta.orientation) form.append('orientation', meta.orientation);
            if (meta.cameraModel) form.append('cameraModel', meta.cameraModel);
            if (meta.width != null) form.append('width', String(meta.width));
            if (meta.height != null) form.append('height', String(meta.height));
            if (meta.fileSize != null) form.append('fileSize', String(meta.fileSize));
            // Demo samples force the OpenCV gate so photo validation always runs afterward.
            if (demoPass && !demoFail) form.append('demoPass', 'true');

            const data = await postVisionMultipart(`/api/v1/vision/tasks/${taskInstanceId}/photos`, form);
            return mapPhoto(data);
        } catch (err: any) {
            wrapUploadError(err);
        }
    },

    async resetTaskPhotos(taskInstanceId: string): Promise<number> {
        if (isMockMode()) {
            mockUploadedPhotos[taskInstanceId] = [];
            return 0;
        }
        const resp = await taskApiClient.delete<{ deletedCount: number }>(
            `/api/v1/vision/tasks/${taskInstanceId}/photos`,
        );
        return resp.data.deletedCount ?? 0;
    },

    /** Discards a rejected photo so the slot is free for a fresh capture. */
    async deletePhoto(photoId: string): Promise<void> {
        if (isMockMode()) {
            Object.keys(mockUploadedPhotos).forEach((taskId) => {
                mockUploadedPhotos[taskId] = (mockUploadedPhotos[taskId] ?? []).filter((p) => p.id !== photoId);
            });
            return;
        }
        await taskApiClient.delete(`/api/v1/vision/photos/${photoId}`);
    },

    /** Re-runs the OpenCV quality gate against an already uploaded photo. */
    async runQualityCheck(photoId: string): Promise<ImageQualityReport | null> {
        if (isMockMode()) {
            return mockQualityReport();
        }
        const resp = await taskApiClient.post(`/api/v1/vision/photos/${photoId}/quality-check`);
        return mapQualityReport(resp.data);
    },

    async validatePhoto(photoId: string): Promise<PhotoValidationResult> {
        if (isMockMode()) {
            let photo: TaskVisionPhoto | undefined;
            for (const list of Object.values(mockUploadedPhotos)) {
                photo = list.find((item) => item.id === photoId);
                if (photo) break;
            }
            const qualityPass = !qualityFailed(photo?.qualityCheck);
            const photoSlot = photo?.photoSlot ?? 1;
            const profile = photo ? mockProfilesByTaskId[photo.taskInstanceId] : undefined;
            const required = profile?.requiredPhotos.find((r) => r.photoSlot === photoSlot);
            const filenamePass = mockSampleImageMatches(required, photo?.originalFileName);
            const aiMessage = filenamePass ? 'Photo validation success' : mockFailMessage(profile, photoSlot);
            const pass = qualityPass && filenamePass;
            const sampleMode = Boolean(required?.sampleImage);
            if (photo && photo.status !== PHOTO_STATUS_QUALITY_FAILED) {
                photo.status = pass ? 'validated_pass' : 'validated_fail';
            }
            return {
                photoId,
                photoSlot,
                photoType: photo?.photoType ?? 'ONT_SERIAL_LABEL',
                pass,
                supported: true,
                message: !qualityPass ? 'Quality check failed' : aiMessage,
                extractedValue: sampleMode ? photo?.originalFileName : '41444',
                expectedValue: sampleMode ? required?.sampleImage ?? undefined : '41444',
                providerId: DEMO_STUB_PROVIDER_ID,
                evaluatedRules: [
                    {
                        ruleId: 'IMG_QUALITY',
                        name: 'Image quality',
                        pass: qualityPass,
                        message: qualityPass ? 'Quality check success' : 'Quality check failed',
                        decisionMessage: qualityPass ? 'Quality check success' : 'Quality check failed',
                    },
                    {
                        ruleId: 'EVIDENCE_SAMPLE_IMAGE',
                        name: 'Photo validation',
                        pass: filenamePass,
                        message: aiMessage,
                        decisionMessage: aiMessage,
                        expectedValue: required?.sampleImage ?? undefined,
                        actualValue: photo?.originalFileName,
                    },
                ],
            };
        }
        const resp = await taskApiClient.post(`/api/v1/vision/photos/${photoId}/validate`);
        return mapValidationResult(resp.data, photoId);
    },

    async evaluateTask(taskInstanceId: string): Promise<TaskEvaluationResult | null> {
        if (isMockMode()) {
            const profile = mockProfilesByTaskId[taskInstanceId];
            return {
                taskInstanceId,
                taskDefinitionId: profile?.taskDefinitionId ?? 'unknown',
                taskName: profile?.taskName ?? 'Task',
                pass: true,
                canComplete: true,
                message: 'All required evidence groups passed validation (mock).',
                providerId: DEMO_STUB_PROVIDER_ID,
            };
        }
        try {
            const resp = await taskApiClient.post<TaskEvaluationResult>(
                `/api/v1/vision/tasks/${taskInstanceId}/evaluate`,
            );
            return resp.data;
        } catch (err: any) {
            const status = err?.response?.status;
            if (status === 404 || status === 409) return null;
            throw err;
        }
    },
};
