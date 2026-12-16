import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface RequiredPhoto {
  photoSlot: number;
  photoType: string;
  label: string;
  sampleImage?: string;
  sampleNote?: string;
  minPhotos?: number;
  maxPhotos?: number;
}

export interface AssignedInventory {
  requiresInventory: boolean;
  reservationNumber?: string;
  assignedResources?: Record<string, unknown>[];
}

export interface ValidationProfile {
  taskInstanceId: string;
  taskDefinitionId: string;
  validationProfileId?: string;
  taskName: string;
  taskStatus: string;
  processId: string;
  demoMode: boolean;
  requiredPhotos: RequiredPhoto[];
  validationRules?: unknown[];
  assignedInventory?: AssignedInventory | null;
}

export interface ImageQualityCheck {
  id: string;
  label: string;
  pass: boolean;
  skipped: boolean;
  measured?: number | null;
  requirement?: string | null;
  reason?: string | null;
}

export interface ImageQualityReport {
  pass: boolean;
  status: string;
  summary: string;
  analyzer?: string;
  failureReasons?: string[];
  checks?: ImageQualityCheck[];
}

export interface TaskLocation {
  latitude: number;
  longitude: number;
}

/** `status` is one of uploaded | quality_failed | validated_pass | validated_fail. */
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
  capturedAt?: string;
  orientation?: string;
  cameraModel?: string;
  fileSize?: number;
  width?: number;
  height?: number;
  downloadUrl?: string;
  qualityCheck?: ImageQualityReport | null;
  originalFileName?: string;
}

/** `outcome` is one of PASS | FAIL | WARNING | SUPERVISOR_REVIEW. */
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

export interface DecisionReport {
  approvedReasons?: string[];
  rejectedReasons?: string[];
  warningReasons?: string[];
}

export interface SlotEvaluation {
  photoSlot: number;
  photoType: string;
  label: string;
  uploadedPhotos: number;
  minPhotos: number;
  complete: boolean;
  pass: boolean;
  rules?: EvaluatedRule[];
}

export interface TaskEvaluation {
  taskInstanceId: string;
  taskDefinitionId: string;
  taskName: string;
  pass: boolean;
  canComplete: boolean;
  message: string;
  slots?: SlotEvaluation[];
  taskRules?: EvaluatedRule[];
  decisionReport?: DecisionReport;
  requiresSupervisorReview?: boolean;
  confidenceScore?: number;
  providerId?: string;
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

/** `GET /api/v1/vision/health` — `providerId` is `demo-stub` until a pixel-reading provider is wired. */
export interface VisionHealth {
  status: string;
  service: string;
  demoMode: boolean;
  providerId?: string;
  validationTasks?: number;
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
    analyzer: raw.analyzer,
    failureReasons: Array.isArray(raw.failureReasons)
      ? raw.failureReasons
      : Array.isArray(raw.failure_reasons)
        ? raw.failure_reasons
        : [],
    checks: Array.isArray(raw.checks) ? raw.checks : [],
  };
}

function mapPhoto(raw: any): TaskVisionPhoto {
  const gpsLat = raw.gpsLat ?? raw.gps_lat;
  const gpsLng = raw.gpsLng ?? raw.gps_lng;
  return {
    id: raw.id ?? raw.photoId,
    taskInstanceId: raw.taskInstanceId ?? raw.task_instance_id,
    photoSlot: raw.photoSlot ?? raw.captureStep ?? raw.capture_step,
    photoType: raw.photoType ?? raw.photo_type,
    status: raw.status ?? 'uploaded',
    contentHash: raw.contentHash ?? raw.content_hash,
    gpsLat: gpsLat != null ? Number(gpsLat) : undefined,
    gpsLng: gpsLng != null ? Number(gpsLng) : undefined,
    uploadedAt: raw.uploadedAt ?? raw.uploaded_at,
    capturedAt: raw.capturedAt ?? raw.captured_at,
    orientation: raw.orientation,
    cameraModel: raw.cameraModel ?? raw.camera_model,
    fileSize: raw.fileSize ?? raw.file_size,
    width: raw.width,
    height: raw.height,
    downloadUrl: raw.downloadUrl ?? raw.download_url,
    qualityCheck: mapQualityReport(raw.qualityCheck ?? raw.quality_check),
    originalFileName: raw.originalFileName ?? raw.original_file_name,
  };
}

function mapEvaluatedRule(raw: any): EvaluatedRule {
  return {
    ruleId: raw.ruleId ?? raw.rule_id,
    name: raw.name,
    pass: Boolean(raw.pass),
    outcome: raw.outcome,
    severity: raw.severity,
    confidence: raw.confidence,
    message: raw.message,
    decisionMessage: raw.decisionMessage ?? raw.decision_message,
    expectedValue: raw.expectedValue ?? raw.expected_value,
    actualValue: raw.actualValue ?? raw.actual_value,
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
    requiresSupervisorReview: raw.requiresSupervisorReview ?? raw.requires_supervisor_review ?? false,
    confidenceScore: raw.confidenceScore ?? raw.confidence_score,
    evaluatedRules: Array.isArray(raw.evaluatedRules ?? raw.evaluated_rules)
      ? (raw.evaluatedRules ?? raw.evaluated_rules).map(mapEvaluatedRule)
      : undefined,
    decisionReport: raw.decisionReport ?? raw.decision_report,
  };
}

class VisionError extends Error {
  constructor(
    message: string,
    readonly status: number
  ) {
    super(message);
    this.name = 'VisionError';
  }
}

class VisionService {
  private baseUrl = API_CONFIG.PROCESS_SERVICE;

  private async request<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
    const response = await fetch(`${this.baseUrl}${endpoint}`, {
      ...options,
      headers: {
        ...authService.getAuthHeaders(),
        ...(options.headers as Record<string, string>),
      },
    });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      let detail = text;
      try {
        detail = JSON.parse(text)?.detail ?? text;
      } catch {
        // non-JSON error body — use the raw text
      }
      throw new VisionError(
        `Vision request failed: ${response.status}${detail ? ` - ${detail}` : ''}`,
        response.status
      );
    }
    return response.json();
  }

  async getHealth(): Promise<VisionHealth | null> {
    try {
      return await this.request<VisionHealth>('/api/v1/vision/health');
    } catch {
      return null;
    }
  }

  /**
   * Returns null when the task has no vision validation configured, which is not an error.
   * That case comes back as an empty 200 rather than 404/409, even though every other
   * vision endpoint answers 409 for the same task — so an empty profile is normalised to
   * null to keep callers from firing requests that are guaranteed to fail.
   */
  async getValidationProfile(taskInstanceId: string): Promise<ValidationProfile | null> {
    let profile: ValidationProfile;
    try {
      profile = await this.request<ValidationProfile>(
        `/api/v1/vision/tasks/${encodeURIComponent(taskInstanceId)}/validation-profile`
      );
    } catch (err) {
      if (err instanceof VisionError && (err.status === 404 || err.status === 409)) return null;
      throw err;
    }
    const configured =
      (profile.requiredPhotos?.length ?? 0) > 0 || (profile.validationRules?.length ?? 0) > 0;
    return configured ? profile : null;
  }

  async listPhotos(taskInstanceId: string): Promise<TaskVisionPhoto[]> {
    const data = await this.request<{ photos?: any[] }>(
      `/api/v1/vision/tasks/${encodeURIComponent(taskInstanceId)}/photos`
    );
    return (data.photos ?? []).map(mapPhoto);
  }

  async validatePhoto(photoId: string): Promise<PhotoValidationResult> {
    const raw = await this.request<any>(
      `/api/v1/vision/photos/${encodeURIComponent(photoId)}/validate`,
      { method: 'POST' }
    );
    return mapValidationResult(raw, photoId);
  }

  /** Read-only on the backend despite being a POST; returns null when vision is not configured. */
  async evaluateTask(taskInstanceId: string): Promise<TaskEvaluation | null> {
    try {
      return await this.request<TaskEvaluation>(
        `/api/v1/vision/tasks/${encodeURIComponent(taskInstanceId)}/evaluate`,
        { method: 'POST' }
      );
    } catch (err) {
      if (err instanceof VisionError && (err.status === 404 || err.status === 409)) return null;
      throw err;
    }
  }

  /**
   * Demo-mode only: force quality-check success and validated_pass for every required slot.
   * Used by the task modal Demo button so a rehearsal can clear both gates in one click.
   */
  async demoApproveTask(taskInstanceId: string): Promise<TaskVisionPhoto[]> {
    const data = await this.request<{ photos?: TaskVisionPhoto[] }>(
      `/api/v1/vision/tasks/${encodeURIComponent(taskInstanceId)}/demo-approve`,
      { method: 'POST' }
    );
    return (data.photos ?? []).map(mapPhoto);
  }

  /**
   * The photo endpoint is Bearer-only, so an <img src> pointing at it would 401.
   * Callers must revoke the returned object URL when the image unmounts.
   */
  async getPhotoObjectUrl(photoId: string): Promise<string> {
    const response = await fetch(`/api/vision/photos/${encodeURIComponent(photoId)}/content`, {
      headers: authService.getAuthHeaders(),
    });
    if (!response.ok) {
      throw new VisionError(`Could not load photo (${response.status})`, response.status);
    }
    return URL.createObjectURL(await response.blob());
  }
}

export const visionService = new VisionService();
