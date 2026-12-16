"use client";

import React, { useCallback, useEffect, useState } from 'react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { AlertTriangle, Camera, CheckCircle2, ImageOff, Loader2, XCircle } from 'lucide-react';
import { evaluateGpsBoundary, GPS_FAIL_MESSAGE, GPS_PASS_MESSAGE } from '@/lib/gps-boundary';
import { photoValidationUiFor } from '@/lib/photo-validation-tasks';
import {
  visionService,
  type PhotoValidationResult,
  type RequiredPhoto,
  type TaskEvaluation,
  type TaskLocation,
  type TaskVisionPhoto,
  type ValidationProfile,
  type VisionHealth,
} from '@/lib/vision-service';

const DEMO_STUB_PROVIDER_ID = 'demo-stub';

function photoValidationStatusLabel(
  status: 'pass' | 'fail' | 'review',
  providerId?: string
): string {
  const kind =
    providerId && providerId !== DEMO_STUB_PROVIDER_ID ? 'AI Image Validation' : 'Photo validation';
  if (status === 'pass') return `${kind} success`;
  if (status === 'review') return `${kind} needs review`;
  return `${kind} failed`;
}

interface TaskVisionPanelProps {
  taskId?: string;
  /** When known up front, unregistered task definitions skip the vision requests entirely. */
  taskDefinitionId?: string;
  isOpen: boolean;
  taskLocation?: TaskLocation | null;
}

function isQualityRuleId(ruleId?: string): boolean {
  if (!ruleId) return false;
  return ruleId === 'IMG_QUALITY' || ruleId.includes('IMG_QUALITY') || ruleId === 'DEMO_QUALITY_PASS';
}

function isGpsRuleId(ruleId?: string): boolean {
  return ruleId === 'META_GPS_GEOFENCE';
}

function normalizeFileName(name?: string | null): string {
  if (!name) return '';
  const leaf = name.split(/[\\/]/).pop() ?? name;
  return leaf.toLowerCase().replace(/[^a-z0-9]/g, '');
}

function mockFailMessage(profile: ValidationProfile | null, photoSlot: number): string {
  const rules = (profile?.validationRules ?? []) as Array<{
    photoSlot?: number;
    failMessage?: string;
    decisionMessages?: { fail?: string };
  }>;
  const slotRules = rules.filter((rule) => rule.photoSlot === photoSlot);
  const withFail = slotRules.find((rule) => rule.failMessage?.trim());
  if (withFail?.failMessage) return withFail.failMessage;
  const withDecision = slotRules.find((rule) => rule.decisionMessages?.fail?.trim());
  return withDecision?.decisionMessages?.fail?.trim() || 'Photo validation failed.';
}

function qualityResult(photo: TaskVisionPhoto): { pass: boolean; message: string; reasons: string[] } {
  const failed =
    photo.status === 'quality_failed' ||
    photo.qualityCheck?.status === 'fail' ||
    photo.qualityCheck?.pass === false;
  const reasons = failed ? photo.qualityCheck?.failureReasons ?? [] : [];
  return {
    pass: !failed,
    message: failed ? 'Quality check failed' : 'Quality check success',
    reasons,
  };
}

function aiResult(
  photo: TaskVisionPhoto,
  required: RequiredPhoto,
  validation: PhotoValidationResult | undefined,
  profile: ValidationProfile | null,
  providerId?: string
): { pass: boolean; message: string } | null {
  const aiRule = validation?.evaluatedRules?.find(
    (rule) => !isQualityRuleId(rule.ruleId) && !isGpsRuleId(rule.ruleId)
  );
  if (aiRule) {
    return {
      pass: aiRule.pass,
      message: aiRule.pass
        ? photoValidationStatusLabel('pass', validation?.providerId ?? providerId)
        : aiRule.decisionMessage?.trim() ||
          aiRule.message?.trim() ||
          validation?.message?.trim() ||
          mockFailMessage(profile, required.photoSlot),
    };
  }

  const expected = required.sampleImage;
  const uploaded = photo.originalFileName;
  if (expected?.trim()) {
    const match = Boolean(uploaded) && normalizeFileName(uploaded) === normalizeFileName(expected);
    return {
      pass: match,
      message: match
        ? photoValidationStatusLabel('pass', validation?.providerId ?? providerId)
        : mockFailMessage(profile, required.photoSlot),
    };
  }

  if (!validation) return null;
  return {
    pass: validation.pass,
    message: validation.pass
      ? photoValidationStatusLabel('pass', validation.providerId ?? providerId)
      : validation.message?.trim() || mockFailMessage(profile, required.photoSlot),
  };
}

function gpsResult(
  photo: TaskVisionPhoto,
  validation: PhotoValidationResult | undefined,
  taskLocation?: TaskLocation | null
): { pass: boolean; message: string } {
  const gpsRule = validation?.evaluatedRules?.find((rule) => isGpsRuleId(rule.ruleId));
  if (gpsRule) {
    return {
      pass: gpsRule.pass,
      message:
        gpsRule.decisionMessage?.trim() ||
        gpsRule.message?.trim() ||
        (gpsRule.pass ? GPS_PASS_MESSAGE : GPS_FAIL_MESSAGE),
    };
  }
  return evaluateGpsBoundary(taskLocation, photo.gpsLat, photo.gpsLng);
}

function photoChecksPass(
  photo: TaskVisionPhoto,
  required: RequiredPhoto,
  validation: PhotoValidationResult | undefined,
  profile: ValidationProfile | null,
  taskLocation?: TaskLocation | null,
  providerId?: string
): boolean {
  const quality = qualityResult(photo);
  const ai = aiResult(photo, required, validation, profile, providerId);
  const gps = gpsResult(photo, validation, taskLocation);
  return quality.pass && (ai?.pass ?? false) && gps.pass;
}

function ValidationLine({ pass, message }: { pass: boolean; message: string }) {
  return (
    <div
      className={`flex items-start gap-1.5 text-sm font-semibold ${
        pass ? 'text-emerald-600' : 'text-red-600'
      }`}
    >
      {pass ? (
        <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
      ) : (
        <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
      )}
      <span>{message}</span>
    </div>
  );
}

function VisionPhotoThumb({ photo }: { photo: TaskVisionPhoto }) {
  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let revoked = false;
    let created: string | null = null;
    visionService
      .getPhotoObjectUrl(photo.id)
      .then((url) => {
        if (revoked) {
          URL.revokeObjectURL(url);
          return;
        }
        created = url;
        setObjectUrl(url);
      })
      .catch(() => setFailed(true));
    return () => {
      revoked = true;
      if (created) URL.revokeObjectURL(created);
    };
  }, [photo.id]);

  const border =
    photo.status === 'validated_pass'
      ? 'border-green-300'
      : photo.status === 'validated_fail' || photo.status === 'quality_failed'
        ? 'border-red-300'
        : 'border-gray-200';

  const captured = photo.capturedAt || photo.uploadedAt;
  const gpsLabel =
    photo.gpsLat != null && photo.gpsLng != null
      ? `${photo.gpsLat.toFixed(4)}, ${photo.gpsLng.toFixed(4)}`
      : null;
  const title = [
    captured ? new Date(captured).toLocaleString() : photo.id,
    photo.originalFileName,
    gpsLabel ? `GPS ${gpsLabel}` : null,
    photo.orientation,
    photo.cameraModel,
    photo.width && photo.height ? `${photo.width}×${photo.height}` : null,
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <div className="flex w-20 flex-shrink-0 flex-col gap-1">
      <div
        className={`h-20 w-20 overflow-hidden rounded-md border-2 bg-gray-50 ${border}`}
        title={title}
      >
        {objectUrl ? (
          // eslint-disable-next-line @next/next/no-img-element -- blob: URL from an authenticated fetch
          <img src={objectUrl} alt={photo.photoType} className="h-full w-full object-cover" />
        ) : (
          <div className="flex h-full w-full items-center justify-center text-gray-400">
            {failed ? <ImageOff className="h-5 w-5" /> : <Loader2 className="h-4 w-4 animate-spin" />}
          </div>
        )}
      </div>
    </div>
  );
}

function PhotoChecks({
  photo,
  required,
  validation,
  profile,
  taskLocation,
  providerId,
  validating,
}: {
  photo: TaskVisionPhoto;
  required: RequiredPhoto;
  validation?: PhotoValidationResult;
  profile: ValidationProfile | null;
  taskLocation?: TaskLocation | null;
  providerId?: string;
  validating: boolean;
}) {
  const quality = qualityResult(photo);
  const ai = aiResult(photo, required, validation, profile, providerId);
  const gps = gpsResult(photo, validation, taskLocation);
  const captured = photo.capturedAt || photo.uploadedAt;
  const gpsLabel =
    photo.gpsLat != null && photo.gpsLng != null
      ? `${photo.gpsLat.toFixed(4)}, ${photo.gpsLng.toFixed(4)}`
      : null;

  return (
    <div className="min-w-0 flex-1 space-y-2">
      <div className="text-xs text-gray-500">
        {[
          captured ? new Date(captured).toLocaleString() : null,
          photo.originalFileName ? `File ${photo.originalFileName}` : null,
          gpsLabel ? `GPS ${gpsLabel}` : null,
        ]
          .filter(Boolean)
          .join(' · ')}
      </div>
      <div className="space-y-1">
        <ValidationLine pass={quality.pass} message={quality.message} />
        {quality.reasons.map((reason) => (
          <ValidationLine key={reason} pass={false} message={reason} />
        ))}
        {validating && !ai ? (
          <div className="flex items-center gap-1.5 text-sm font-medium text-amber-600">
            <Loader2 className="h-4 w-4 animate-spin" />
            Image validation running…
          </div>
        ) : ai ? (
          <ValidationLine pass={ai.pass} message={ai.message} />
        ) : null}
        <ValidationLine pass={gps.pass} message={gps.message} />
      </div>
    </div>
  );
}

export function TaskVisionPanel({ taskId, taskDefinitionId, isOpen, taskLocation }: TaskVisionPanelProps) {
  const registeredUpFront = !taskDefinitionId || photoValidationUiFor(taskDefinitionId) != null;
  const [profile, setProfile] = useState<ValidationProfile | null>(null);
  const [photos, setPhotos] = useState<TaskVisionPhoto[]>([]);
  const [evaluation, setEvaluation] = useState<TaskEvaluation | null>(null);
  const [health, setHealth] = useState<VisionHealth | null>(null);
  const [validationByPhotoId, setValidationByPhotoId] = useState<Record<string, PhotoValidationResult>>(
    {}
  );
  const [validatingPhotoIds, setValidatingPhotoIds] = useState<string[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const runPhotoValidations = useCallback(async (uploaded: TaskVisionPhoto[]) => {
    if (uploaded.length === 0) {
      setValidationByPhotoId({});
      setValidatingPhotoIds([]);
      return;
    }
    setValidatingPhotoIds(uploaded.map((photo) => photo.id));
    const results = await Promise.all(
      uploaded.map(async (photo) => {
        try {
          const result = await visionService.validatePhoto(photo.id);
          return [photo.id, result] as const;
        } catch {
          return [photo.id, undefined] as const;
        }
      })
    );
    const next: Record<string, PhotoValidationResult> = {};
    for (const [id, result] of results) {
      if (result) next[id] = result;
    }
    setValidationByPhotoId(next);
    setValidatingPhotoIds([]);
  }, []);

  const load = useCallback(async () => {
    if (!taskId || !registeredUpFront) return;
    setLoading(true);
    setError(null);
    try {
      const [nextProfile, nextHealth] = await Promise.all([
        visionService.getValidationProfile(taskId),
        visionService.getHealth(),
      ]);
      setProfile(nextProfile);
      setHealth(nextHealth);
      if (!nextProfile) {
        setPhotos([]);
        setEvaluation(null);
        setValidationByPhotoId({});
        return;
      }
      const [nextPhotos, nextEvaluation] = await Promise.all([
        visionService.listPhotos(taskId).catch(() => [] as TaskVisionPhoto[]),
        visionService.evaluateTask(taskId).catch(() => null),
      ]);
      setPhotos(nextPhotos);
      setEvaluation(nextEvaluation);
      await runPhotoValidations(nextPhotos);
    } catch (err) {
      setProfile(null);
      setError(err instanceof Error ? err.message : 'Could not load photo validation results.');
    } finally {
      setLoading(false);
    }
  }, [taskId, registeredUpFront, runPhotoValidations]);

  useEffect(() => {
    if (!isOpen || !taskId) return;
    load();
  }, [isOpen, taskId, load]);

  // Tasks without a validation profile show nothing rather than an empty card.
  if (!profile && !error && !loading) return null;
  const ui = photoValidationUiFor(profile?.taskDefinitionId ?? taskDefinitionId);
  if (!registeredUpFront || (profile && !ui)) return null;

  const requiredPhotos = profile?.requiredPhotos ?? [];
  const providerId = evaluation?.providerId ?? health?.providerId;

  return (
    <Card>
      <CardHeader className="pb-4">
        <CardTitle className="flex items-center justify-between text-xl">
          <span className="flex items-center gap-2">
            <Camera className="h-5 w-5 text-orange-500" />
            {ui?.title ?? 'Photo validation'}
            {providerId ? (
              <Badge
                variant="outline"
                className="font-mono text-[10px] font-medium tracking-wide text-gray-600"
                title={
                  providerId === DEMO_STUB_PROVIDER_ID
                    ? 'Stub facts by photo type — does not read image pixels'
                    : `Active vision provider: ${providerId}`
                }
              >
                {providerId}
              </Badge>
            ) : null}
          </span>
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {error ? (
          <div className="rounded-md border border-red-200 bg-red-50 p-3 text-sm text-red-800">{error}</div>
        ) : loading && !profile ? (
          <div className="flex items-center gap-2 py-6 text-sm text-gray-500">
            <Loader2 className="h-4 w-4 animate-spin" />
            Loading validation results…
          </div>
        ) : (
          <>
            {evaluation && (
              <div
                className={`rounded-md border p-3 ${
                  evaluation.canComplete
                    ? 'border-green-200 bg-green-50'
                    : evaluation.requiresSupervisorReview
                      ? 'border-amber-200 bg-amber-50'
                      : 'border-red-200 bg-red-50'
                }`}
              >
                <div className="flex items-start gap-2">
                  {evaluation.canComplete ? (
                    <CheckCircle2 className="mt-0.5 h-4 w-4 flex-shrink-0 text-green-600" />
                  ) : evaluation.requiresSupervisorReview ? (
                    <AlertTriangle className="mt-0.5 h-4 w-4 flex-shrink-0 text-amber-600" />
                  ) : (
                    <XCircle className="mt-0.5 h-4 w-4 flex-shrink-0 text-red-600" />
                  )}
                  <div className="space-y-1">
                    <div className="text-sm font-medium">
                      {evaluation.canComplete
                        ? 'Evidence accepted — technician can complete this task'
                        : evaluation.requiresSupervisorReview
                          ? 'Supervisor review required'
                          : 'Completion blocked by photo validation'}
                    </div>
                    <div className="text-sm text-gray-700">{evaluation.message}</div>
                    {typeof evaluation.confidenceScore === 'number' && (
                      <div className="text-xs text-gray-500">
                        Confidence {evaluation.confidenceScore}%
                      </div>
                    )}
                  </div>
                </div>
              </div>
            )}

            {requiredPhotos.length === 0 ? (
              <div className="py-4 text-center text-sm text-gray-500">
                No photo requirements are configured for this task yet.
              </div>
            ) : (
              <div className="space-y-3">
                {requiredPhotos.map((required) => {
                  const slotPhotos = photos.filter((photo) => photo.photoSlot === required.photoSlot);
                  const minPhotos = required.minPhotos && required.minPhotos > 0 ? required.minPhotos : 1;
                  const allPassed =
                    slotPhotos.length >= minPhotos &&
                    slotPhotos.every((photo) =>
                      photoChecksPass(
                        photo,
                        required,
                        validationByPhotoId[photo.id],
                        profile,
                        taskLocation,
                        providerId
                      )
                    );
                  const anyFailed = slotPhotos.some((photo) => {
                    const quality = qualityResult(photo);
                    const ai = aiResult(
                      photo,
                      required,
                      validationByPhotoId[photo.id],
                      profile,
                      providerId
                    );
                    const gps = gpsResult(photo, validationByPhotoId[photo.id], taskLocation);
                    return !quality.pass || ai?.pass === false || !gps.pass;
                  });

                  return (
                    <div key={`${required.photoSlot}-${required.photoType}`} className="rounded-lg border p-3">
                      <div className="flex items-start justify-between gap-3">
                        <div>
                          <div className="text-sm font-semibold">
                            {required.photoSlot}. {required.label}
                          </div>
                          <div className="text-xs capitalize text-gray-500">
                            {required.photoType.replace(/_/g, ' ').toLowerCase()} ·{' '}
                            {slotPhotos.length}/{minPhotos} required
                          </div>
                          {required.sampleImage ? (
                            <div className="mt-0.5 text-xs italic text-gray-400">
                              Expected file: {required.sampleImage}
                            </div>
                          ) : null}
                        </div>
                        {slotPhotos.length > 0 ? (
                          <Badge
                            variant="outline"
                            className={
                              allPassed
                                ? 'bg-green-100 text-green-800 border-green-200'
                                : anyFailed
                                  ? 'bg-red-100 text-red-800 border-red-200'
                                  : 'bg-gray-100 text-gray-600 border-gray-200'
                            }
                          >
                            {allPassed
                              ? photoValidationStatusLabel('pass', providerId)
                              : anyFailed
                                ? photoValidationStatusLabel('fail', providerId)
                                : 'Not evaluated'}
                          </Badge>
                        ) : (
                          <Badge variant="outline" className="bg-gray-100 text-gray-600 border-gray-200">
                            Incomplete
                          </Badge>
                        )}
                      </div>

                      {slotPhotos.length > 0 ? (
                        <div className="mt-3 space-y-3">
                          {slotPhotos.map((photo) => (
                            <div key={photo.id} className="flex items-start gap-3 border-t pt-3">
                              <VisionPhotoThumb photo={photo} />
                              <PhotoChecks
                                photo={photo}
                                required={required}
                                validation={validationByPhotoId[photo.id]}
                                profile={profile}
                                taskLocation={taskLocation}
                                providerId={providerId}
                                validating={validatingPhotoIds.includes(photo.id)}
                              />
                            </div>
                          ))}
                        </div>
                      ) : null}
                    </div>
                  );
                })}
              </div>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}

export default TaskVisionPanel;
