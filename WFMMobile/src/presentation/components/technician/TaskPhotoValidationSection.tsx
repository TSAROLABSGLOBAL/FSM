import React, { useCallback, useEffect, useState } from 'react';
import {
    View,
    Text,
    Image,
    StyleSheet,
    TouchableOpacity,
    ActivityIndicator,
    Alert,
    Platform,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import * as ImagePicker from 'expo-image-picker';
import * as DocumentPicker from 'expo-document-picker';
import { TaskLocation, TaskStatus } from '../../../domain/entities/Task';
import {
    RequiredPhoto,
    PhotoValidationResult,
    EvaluatedRule,
    TaskVisionPhoto,
    ValidationProfile,
    visionService,
    hasVisionRules,
    resolvedMinPhotos,
    resolvedMaxPhotos,
    qualityFailed,
    PHOTO_STATUS_QUALITY_FAILED,
    DEMO_STUB_PROVIDER_ID,
} from '../../../data/api/visionService';
import { isMockMode } from '../../../data/api/apiClient';
import { hasDemoSample, resolveDemoSampleForUpload } from '../../../data/vision/visionDemoAssets';
import { copyUriWithFileName, resolveUploadFileName } from '../../../data/vision/visionUploadFileName';
import { buildCaptureMetadata, type CapturedPhotoResult } from '../../../services/captureMetadata';
import { evaluateDeviceQuality } from '../../../services/imageQuality';
import { evaluateGpsBoundary } from '../../../services/gpsBoundary';
import { InAppCameraModal } from './InAppCameraModal';

type Props = {
    taskId: string;
    taskDefinitionId?: string;
    title?: string;
    taskStatus: TaskStatus;
    taskLocation?: TaskLocation;
    refreshNonce?: number;
};

const PENDING_RULES_MESSAGE =
    'Photo validation rules will be added further. Required photos and checks are not configured for this task yet.';

function photoValidationStatusLabel(
    status: 'pass' | 'fail' | 'review',
    providerId?: string,
): string {
    const kind =
        providerId && providerId !== DEMO_STUB_PROVIDER_ID ? 'AI Image Validation' : 'Photo validation';
    if (status === 'pass') return `${kind} success`;
    if (status === 'review') return `${kind} needs review`;
    return `${kind} failed`;
}

/**
 * A photo the OpenCV quality gate rejected. It stays visible with its reasons so the technician can
 * see what to fix, but it does not count towards the slot and never reaches photo validation.
 */
function isQualityFailed(photo: TaskVisionPhoto): boolean {
    return photo.status === PHOTO_STATUS_QUALITY_FAILED || qualityFailed(photo.qualityCheck);
}

function qualityFailureReasons(photo: TaskVisionPhoto): string[] {
    const reasons = photo.qualityCheck?.failureReasons ?? [];
    return reasons.length > 0
        ? reasons
        : ['This image did not meet the required quality standard.'];
}

function formatPhotoGps(photo: TaskVisionPhoto): string | null {
    if (photo.gpsLat == null || photo.gpsLng == null) return null;
    return `${photo.gpsLat.toFixed(4)}, ${photo.gpsLng.toFixed(4)}`;
}

function formatFileSize(bytes?: number): string | null {
    if (bytes == null || bytes <= 0) return null;
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

function formatQualityGuidance(messages: string[]): string {
    return `${messages.map((message) => `• ${message}`).join('\n')}\n\nThis photo was not uploaded. Retake it and try again.`;
}

function formatCaptureMetaLine(photo: TaskVisionPhoto): string | null {
    const parts = [
        photo.orientation,
        photo.cameraModel,
        photo.width && photo.height ? `${photo.width}×${photo.height}` : null,
        formatFileSize(photo.fileSize),
    ].filter(Boolean);
    return parts.length > 0 ? parts.join(' · ') : null;
}

function isQualityRuleId(ruleId?: string): boolean {
    if (!ruleId) return false;
    return ruleId === 'IMG_QUALITY' || ruleId.includes('IMG_QUALITY') || ruleId === 'DEMO_QUALITY_PASS';
}

function isGpsRuleId(ruleId?: string): boolean {
    return ruleId === 'META_GPS_GEOFENCE';
}

function aiRuleFrom(validation?: PhotoValidationResult): EvaluatedRule | undefined {
    return validation?.evaluatedRules?.find((rule) => !isQualityRuleId(rule.ruleId) && !isGpsRuleId(rule.ruleId));
}

function gpsRuleFrom(validation?: PhotoValidationResult): EvaluatedRule | undefined {
    return validation?.evaluatedRules?.find((rule) => isGpsRuleId(rule.ruleId));
}

function resolveGpsResult(
    photo: TaskVisionPhoto,
    validation: PhotoValidationResult | undefined,
    taskLocation?: TaskLocation,
) {
    const gpsRule = gpsRuleFrom(validation);
    if (gpsRule) {
        return {
            pass: gpsRule.pass,
            message:
                gpsRule.decisionMessage?.trim() ||
                gpsRule.message?.trim() ||
                (gpsRule.pass ? 'GPS within job boundary' : 'GPS outside job boundary'),
        };
    }
    return evaluateGpsBoundary(taskLocation, photo.gpsLat, photo.gpsLng);
}

function photoHasFailedCheck(
    photo: TaskVisionPhoto,
    validation: PhotoValidationResult | undefined,
    taskLocation?: TaskLocation,
): boolean {
    if (isQualityFailed(photo)) return true;
    if (validation?.evaluatedRules?.length) {
        return validation.evaluatedRules.some((rule) => !rule.pass);
    }
    if (validation?.supported && validation.pass === false) return true;
    return !evaluateGpsBoundary(taskLocation, photo.gpsLat, photo.gpsLng).pass;
}

function photoHasAllChecksPassed(
    photo: TaskVisionPhoto,
    validation: PhotoValidationResult | undefined,
    taskLocation?: TaskLocation,
): boolean {
    if (isQualityFailed(photo)) return false;
    if (validation?.evaluatedRules?.length) {
        return validation.evaluatedRules.every((rule) => rule.pass);
    }
    if (!validation) return false;
    return validation.pass === true && evaluateGpsBoundary(taskLocation, photo.gpsLat, photo.gpsLng).pass;
}

function ValidationLine({ pass, message }: { pass: boolean; message: string }) {
    return (
        <View style={styles.validationLine}>
            <Ionicons
                name={pass ? 'checkmark-circle' : 'close-circle'}
                size={18}
                color={pass ? '#059669' : '#DC2626'}
            />
            <Text
                style={[
                    styles.validationLineText,
                    pass ? styles.validationLinePass : styles.validationLineFail,
                ]}
            >
                {message}
            </Text>
        </View>
    );
}

export function TaskPhotoValidationSection({
    taskId,
    taskDefinitionId,
    title = 'Required Photos',
    taskStatus,
    taskLocation,
    refreshNonce = 0,
}: Props) {
    const canUpload = taskStatus === 'in_progress';
    const isCompleted = taskStatus === 'completed';
    const [profile, setProfile] = useState<ValidationProfile | null>(null);
    const [photos, setPhotos] = useState<TaskVisionPhoto[]>([]);
    const [loading, setLoading] = useState(true);
    const [uploadingSlot, setUploadingSlot] = useState<number | null>(null);
    const [validatingPhotoId, setValidatingPhotoId] = useState<string | null>(null);
    const [validationByPhotoId, setValidationByPhotoId] = useState<Record<string, PhotoValidationResult>>({});
    const [loadError, setLoadError] = useState<string | null>(null);
    const [resettingPhotos, setResettingPhotos] = useState(false);
    const [replacingPhotoId, setReplacingPhotoId] = useState<string | null>(null);
    const [cameraTarget, setCameraTarget] = useState<{
        required: RequiredPhoto;
        replacingPhotoId?: string;
    } | null>(null);
    const [providerId, setProviderId] = useState<string | undefined>();

    const validationFromPhotoStatus = (photo: TaskVisionPhoto): PhotoValidationResult | null => {
        if (photo.status === 'validated_pass') {
            return {
                photoId: photo.id,
                photoSlot: photo.photoSlot,
                photoType: photo.photoType,
                pass: true,
                supported: true,
                providerId,
                message: '',
            };
        }
        if (photo.status === 'validated_fail') {
            return {
                photoId: photo.id,
                photoSlot: photo.photoSlot,
                photoType: photo.photoType,
                pass: false,
                supported: true,
                providerId,
                message: '',
            };
        }
        return null;
    };

    const syncValidationFromPhotos = (uploaded: TaskVisionPhoto[]) => {
        const next: Record<string, PhotoValidationResult> = {};
        uploaded.forEach((photo) => {
            const existing = validationFromPhotoStatus(photo);
            if (existing) next[photo.id] = existing;
        });
        setValidationByPhotoId(next);
    };

    const load = useCallback(async () => {
        setLoading(true);
        setLoadError(null);
        try {
            const [nextProfile, nextHealth] = await Promise.all([
                visionService.getValidationProfile(taskId, taskDefinitionId),
                visionService.getHealth(),
            ]);
            setProfile(nextProfile);
            setProviderId(nextHealth?.providerId);
            if (hasVisionRules(nextProfile)) {
                try {
                    const uploaded = await visionService.listPhotos(taskId);
                    setPhotos(uploaded);
                    syncValidationFromPhotos(uploaded);
                } catch (photoErr: any) {
                    setPhotos([]);
                    const detail = photoErr?.response?.data?.detail ?? photoErr?.message;
                    console.warn('[vision] listPhotos failed:', detail);
                }
            } else {
                setPhotos([]);
            }
        } catch (err: any) {
            setProfile(null);
            setPhotos([]);
            const detail = err?.response?.data?.detail ?? err?.message;
            setLoadError(typeof detail === 'string' ? detail : 'Could not load photo requirements.');
        } finally {
            setLoading(false);
        }
    }, [taskId, taskDefinitionId]);

    const runValidation = useCallback(async (_required: RequiredPhoto, uploaded: TaskVisionPhoto) => {
        setValidatingPhotoId(uploaded.id);
        try {
            const result = await visionService.validatePhoto(uploaded.id);
            if (result.providerId) setProviderId(result.providerId);
            setValidationByPhotoId((prev) => ({ ...prev, [uploaded.id]: result }));
            setPhotos((prev) =>
                prev.map((p) => {
                    if (p.id !== uploaded.id) return p;
                    if (isQualityFailed(p)) return p;
                    return { ...p, status: result.pass ? 'validated_pass' : 'validated_fail' };
                }),
            );
        } catch (err: any) {
            const detail = err?.response?.data?.detail ?? err?.message;
            Alert.alert(
                'Validation failed',
                typeof detail === 'string' && detail.trim()
                    ? detail
                    : 'Could not validate photo.',
            );
        } finally {
            setValidatingPhotoId(null);
        }
    }, []);

    useEffect(() => {
        load();
    }, [load, refreshNonce]);

    useEffect(() => {
        if (!profile || loading || isMockMode()) return;

        const latestPerSlot = new Map<number, TaskVisionPhoto>();
        for (const photo of photos) {
            const existing = latestPerSlot.get(photo.photoSlot);
            const photoTime = photo.uploadedAt ? new Date(photo.uploadedAt).getTime() : 0;
            const existingTime = existing?.uploadedAt ? new Date(existing.uploadedAt).getTime() : 0;
            if (!existing || photoTime >= existingTime) {
                latestPerSlot.set(photo.photoSlot, photo);
            }
        }

        latestPerSlot.forEach((photo) => {
            const existing = validationByPhotoId[photo.id];
            if (existing?.message?.trim()) return;
            if (validatingPhotoId === photo.id) return;
            if (
                photo.status !== 'uploaded' &&
                photo.status !== 'validated_pass' &&
                photo.status !== 'validated_fail' &&
                photo.status !== PHOTO_STATUS_QUALITY_FAILED
            ) {
                return;
            }
            const required = profile.requiredPhotos.find((r) => r.photoSlot === photo.photoSlot);
            if (required) runValidation(required, photo);
        });
    }, [photos, profile, loading, validatingPhotoId, runValidation, validationByPhotoId]);

    const photosForSlot = (slot: number) =>
        photos
            .filter((p) => p.photoSlot === slot)
            .sort((a, b) => {
                const at = a.uploadedAt ? new Date(a.uploadedAt).getTime() : 0;
                const bt = b.uploadedAt ? new Date(b.uploadedAt).getTime() : 0;
                return at - bt;
            });

    /** Rejected photos never occupy the slot, so a run of blurry shots cannot lock the slot. */
    const acceptedPhotosForSlot = (slot: number, excludePhotoId?: string) =>
        photosForSlot(slot).filter((p) => !isQualityFailed(p) && p.id !== excludePhotoId);

    const finishUpload = async (required: RequiredPhoto, uploaded: TaskVisionPhoto) => {
        setPhotos((prev) => [...prev, uploaded]);
        await runValidation(required, uploaded);
    };

    const uploadCapturedAsset = async (
        required: RequiredPhoto,
        uri: string,
        fileName: string,
        mimeType: string,
        meta: Awaited<ReturnType<typeof buildCaptureMetadata>>,
        demoFail = false,
        demoPass = false,
    ) => {
        setUploadingSlot(required.photoSlot);
        try {
            const uploaded = await visionService.uploadPhoto(
                taskId,
                uri,
                fileName,
                required.photoSlot,
                required.photoType,
                meta.gpsLatitude != null && meta.gpsLongitude != null
                    ? { latitude: meta.gpsLatitude, longitude: meta.gpsLongitude }
                    : undefined,
                mimeType,
                demoFail,
                demoPass,
                meta.capturedAt,
                {
                    gpsLat: meta.gpsLatitude,
                    gpsLng: meta.gpsLongitude,
                    capturedAt: meta.capturedAt,
                    orientation: meta.orientation,
                    cameraModel: meta.cameraModel,
                    width: meta.imageWidth,
                    height: meta.imageHeight,
                    fileSize: meta.fileSize,
                },
            );
            await finishUpload(required, uploaded);
        } catch (err: any) {
            const detail = err?.response?.data?.detail ?? err?.message;
            Alert.alert(
                'Upload failed',
                typeof detail === 'string' && detail.trim()
                    ? detail
                    : 'Could not upload photo. Check backend connection and try again.',
            );
        } finally {
            setUploadingSlot(null);
        }
    };

    /** Opens the in-app camera so GPS / timestamp / orientation are stamped at shutter time. */
    const capturePhoto = (required: RequiredPhoto, replacingPhotoIdParam?: string) => {
        if (!canUpload || uploadingSlot != null) return;
        if (acceptedPhotosForSlot(required.photoSlot, replacingPhotoIdParam).length >= resolvedMaxPhotos(required)) {
            Alert.alert(
                'Photo limit reached',
                `You can upload up to ${resolvedMaxPhotos(required)} photo(s) for ${required.label}.`,
            );
            return;
        }
        setCameraTarget({ required, replacingPhotoId: replacingPhotoIdParam });
    };

    const handleInAppCaptured = async (result: CapturedPhotoResult) => {
        const target = cameraTarget;
        setCameraTarget(null);
        if (!target) return;
        const ext = result.mimeType.split('/')[1] || 'jpg';
        const fileName = resolveUploadFileName({
            uri: result.uri,
            fallback: `${target.required.photoType.toLowerCase()}_slot${target.required.photoSlot}.${ext}`,
        });
        const uploadUri = await copyUriWithFileName(result.uri, fileName);
        await uploadCapturedAsset(
            target.required,
            uploadUri,
            fileName,
            result.mimeType,
            result.metadata,
        );
    };

    const pickFromLibrary = async (required: RequiredPhoto, replacingPhotoIdParam?: string) => {
        if (!canUpload || uploadingSlot != null) return;
        if (acceptedPhotosForSlot(required.photoSlot, replacingPhotoIdParam).length >= resolvedMaxPhotos(required)) {
            Alert.alert(
                'Photo limit reached',
                `You can upload up to ${resolvedMaxPhotos(required)} photo(s) for ${required.label}.`,
            );
            return;
        }
        if (Platform.OS !== 'web') {
            const { granted } = await ImagePicker.requestMediaLibraryPermissionsAsync();
            if (!granted) {
                Alert.alert('Permission required', 'Photo library access is needed.');
                return;
            }
        }
        // Document picker keeps OpenableColumns.DISPLAY_NAME (e.g. CPS-or-CX-Battery-details.jpeg).
        // expo-image-picker with quality compression copies to cache as 61.jpg and that cache
        // leaf was being stored as original_file_name.
        const result = await DocumentPicker.getDocumentAsync({
            type: ['image/jpeg', 'image/png', 'image/webp', 'image/heic', 'image/*'],
            copyToCacheDirectory: true,
            multiple: false,
        });
        if (result.canceled || !result.assets?.[0]) return;

        const asset = result.assets[0];
        const ext = asset.mimeType?.split('/')[1] || 'jpg';
        const fileName = resolveUploadFileName({
            uri: asset.uri,
            preferred: asset.name,
            fallback: `${required.photoType.toLowerCase()}_slot${required.photoSlot}.${ext}`,
        });
        const size = await new Promise<{ width?: number; height?: number }>((resolve) => {
            Image.getSize(
                asset.uri,
                (width, height) => resolve({ width, height }),
                () => resolve({}),
            );
        });
        const meta = await buildCaptureMetadata({
            uri: asset.uri,
            width: size.width,
            height: size.height,
        });
        if (typeof asset.size === 'number' && asset.size > 0) {
            meta.fileSize = asset.size;
        }
        const verdict = await evaluateDeviceQuality({
            uri: asset.uri,
            width: size.width,
            height: size.height,
            photoType: required.photoType,
            orientation: meta.orientation,
        });
        if (!verdict.pass) {
            Alert.alert('Retake this photo', formatQualityGuidance(verdict.guidance));
            return;
        }
        const uploadUri = await copyUriWithFileName(asset.uri, fileName);
        await uploadCapturedAsset(
            required,
            uploadUri,
            fileName,
            asset.mimeType ?? 'image/jpeg',
            meta,
        );
    };

    /** Drops a rejected photo, then reopens the camera or gallery for a replacement. */
    const reUploadPhoto = async (
        required: RequiredPhoto,
        photo: TaskVisionPhoto,
        source: 'camera' | 'gallery',
    ) => {
        if (replacingPhotoId || uploadingSlot != null) return;
        setReplacingPhotoId(photo.id);
        try {
            await visionService.deletePhoto(photo.id);
            setPhotos((prev) => prev.filter((p) => p.id !== photo.id));
            setValidationByPhotoId((prev) => {
                const next = { ...prev };
                delete next[photo.id];
                return next;
            });
        } catch (err: any) {
            const detail = err?.response?.data?.detail ?? err?.message;
            Alert.alert(
                'Could not remove photo',
                typeof detail === 'string' && detail.trim() ? detail : 'Please try again.',
            );
            return;
        } finally {
            setReplacingPhotoId(null);
        }

        if (source === 'camera') {
            await capturePhoto(required, photo.id);
        } else {
            await pickFromLibrary(required, photo.id);
        }
    };

    const resetAllPhotos = () => {
        if (resettingPhotos) return;
        Alert.alert(
            'Reset all photos?',
            'Removes every uploaded photo for this task so you can demo from a clean slate.',
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: 'Reset',
                    style: 'destructive',
                    onPress: async () => {
                        setResettingPhotos(true);
                        try {
                            const deleted = await visionService.resetTaskPhotos(taskId);
                            setPhotos([]);
                            setValidationByPhotoId({});
                            Alert.alert(
                                'Photos cleared',
                                deleted > 0
                                    ? `Removed ${deleted} photo(s). Tap Demo on each slot to test again.`
                                    : 'No photos were stored for this task.',
                            );
                        } catch (err: any) {
                            const detail = err?.response?.data?.detail ?? err?.message;
                            Alert.alert(
                                'Reset failed',
                                typeof detail === 'string' ? detail : 'Could not clear photos.',
                            );
                        } finally {
                            setResettingPhotos(false);
                        }
                    },
                },
            ],
        );
    };

    const useDemoSample = async (required: RequiredPhoto) => {
        if (!canUpload || uploadingSlot != null) return;
        if (acceptedPhotosForSlot(required.photoSlot).length >= resolvedMaxPhotos(required)) {
            Alert.alert(
                'Photo limit reached',
                `You can upload up to ${resolvedMaxPhotos(required)} photo(s) for ${required.label}.`,
            );
            return;
        }
        const sample = await resolveDemoSampleForUpload(required.photoType);
        if (!sample) {
            Alert.alert('Demo unavailable', 'No bundled sample image for this photo type.');
            return;
        }

        setUploadingSlot(required.photoSlot);
        try {
            const meta = await buildCaptureMetadata({
                uri: sample.uri,
            });
            const uploaded = await visionService.uploadPhoto(
                taskId,
                sample.uri,
                required.sampleImage?.trim() || sample.fileName,
                required.photoSlot,
                required.photoType,
                meta.gpsLatitude != null && meta.gpsLongitude != null
                    ? { latitude: meta.gpsLatitude, longitude: meta.gpsLongitude }
                    : undefined,
                sample.mimeType,
                false,
                true, // demoPass — force quality success so photo validation can run
                meta.capturedAt,
                {
                    gpsLat: meta.gpsLatitude,
                    gpsLng: meta.gpsLongitude,
                    capturedAt: meta.capturedAt,
                    orientation: meta.orientation,
                    cameraModel: meta.cameraModel,
                    width: meta.imageWidth,
                    height: meta.imageHeight,
                    fileSize: meta.fileSize,
                },
            );
            await finishUpload(required, uploaded);
        } catch (err: any) {
            const status = err?.response?.status;
            const detail = err?.response?.data?.detail ?? err?.message;
            const message =
                status === 401 || status === 403
                    ? 'Session expired or not authorized. Log out and sign in again (jordan.hayes@wfm.local / tech123).'
                    : typeof detail === 'string'
                      ? detail
                      : 'Could not upload demo photo.';
            Alert.alert('Upload failed', message);
        } finally {
            setUploadingSlot(null);
        }
    };

    if (loading) {
        return (
            <View style={styles.card}>
                <Text style={styles.sectionTitle}>{title}</Text>
                <ActivityIndicator size="small" color="#F97316" style={{ marginVertical: 8 }} />
            </View>
        );
    }

    if (!profile) {
        return (
            <View style={styles.card}>
                <Text style={styles.sectionTitle}>{title}</Text>
                {loadError ? (
                    <>
                        <Text style={styles.errorText}>{loadError}</Text>
                        <TouchableOpacity style={styles.retryBtn} onPress={load}>
                            <Ionicons name="refresh-outline" size={16} color="#F97316" />
                            <Text style={styles.retryText}>Retry</Text>
                        </TouchableOpacity>
                    </>
                ) : (
                    <View style={styles.pendingBox}>
                        <Ionicons name="time-outline" size={18} color="#92400E" />
                        <Text style={styles.pendingText}>{PENDING_RULES_MESSAGE}</Text>
                    </View>
                )}
            </View>
        );
    }

    if (!hasVisionRules(profile)) {
        return (
            <View style={styles.card}>
                <Text style={styles.sectionTitle}>{title}</Text>
                <View style={styles.pendingBox}>
                    <Ionicons name="time-outline" size={18} color="#92400E" />
                    <Text style={styles.pendingText}>{PENDING_RULES_MESSAGE}</Text>
                </View>
            </View>
        );
    }

    const totalCount = profile.requiredPhotos.length;
    const slotsPassed = profile.requiredPhotos.filter((r) => {
        const accepted = acceptedPhotosForSlot(r.photoSlot);
        return (
            accepted.length > 0 &&
            accepted.every((p) => photoHasAllChecksPassed(p, validationByPhotoId[p.id], taskLocation))
        );
    }).length;
    const rejectedCount = photos.filter(isQualityFailed).length;
    const showDemoActions = profile.demoMode;
    const inventory = profile.assignedInventory;
    const serialHint = inventory?.assignedResources?.find((r) => r.serialNumber)?.serialNumber;

    return (
        <View style={[styles.card, !canUpload && styles.cardDisabled]}>
            <View style={styles.headerRow}>
                <View style={styles.headerTitleBlock}>
                    <Text style={styles.sectionTitle}>{title}</Text>
                    {providerId ? (
                        <Text
                            style={styles.providerBadge}
                            accessibilityLabel={`Vision provider ${providerId}`}
                        >
                            {providerId}
                        </Text>
                    ) : null}
                </View>
                <View style={styles.headerActions}>
                    {showDemoActions && canUpload ? (
                        <TouchableOpacity
                            style={styles.resetBtn}
                            onPress={resetAllPhotos}
                            disabled={resettingPhotos || uploadingSlot != null}
                        >
                            {resettingPhotos ? (
                                <ActivityIndicator size="small" color="#DC2626" />
                            ) : (
                                <>
                                    <Ionicons name="trash-outline" size={14} color="#DC2626" />
                                    <Text style={styles.resetBtnText}>Reset</Text>
                                </>
                            )}
                        </TouchableOpacity>
                    ) : null}
                    <Text style={styles.progressText}>
                        {slotsPassed}/{totalCount} passed
                    </Text>
                </View>
            </View>
            {isCompleted ? (
                <View style={styles.statusBanner}>
                    <Ionicons name="lock-closed-outline" size={16} color="#6B7280" />
                    <Text style={styles.statusBannerText}>
                        Task completed — photo capture is disabled.
                    </Text>
                </View>
            ) : !canUpload ? (
                <View style={styles.statusBanner}>
                    <Ionicons name="information-circle-outline" size={16} color="#0369A1" />
                    <Text style={styles.statusBannerText}>
                        Start the task to capture validation photos.
                    </Text>
                </View>
            ) : null}
            <Text style={styles.subtitle}>
                Capture each required photo with the in-app camera (GPS, timestamp, orientation,
                camera model, and size are stamped at shutter). Quality is checked on the device
                first — blur, lighting, shake, framing, and orientation — so a poor shot can be
                retaken before it is uploaded. Gallery
                {showDemoActions ? ' or Demo sample per slot (demo mode)' : ''} is also available. The
                server still re-checks the uploaded image before validation runs.
            </Text>

            {serialHint ? (
                <View style={styles.hintBox}>
                    <Ionicons name="information-circle-outline" size={16} color="#0369A1" />
                    <Text style={styles.hintText}>Expected ONT serial: {serialHint}</Text>
                </View>
            ) : null}

            {rejectedCount > 0 ? (
                <View style={styles.qualityBanner}>
                    <Ionicons name="alert-circle-outline" size={16} color="#B91C1C" />
                    <Text style={styles.qualityBannerText}>
                        {rejectedCount} photo{rejectedCount > 1 ? 's' : ''} failed the quality check and{' '}
                        {rejectedCount > 1 ? 'do' : 'does'} not count towards this task. Re-upload to continue.
                    </Text>
                </View>
            ) : null}

            {profile.requiredPhotos.map((required) => {
                const slotPhotos = photosForSlot(required.photoSlot);
                const acceptedPhotos = acceptedPhotosForSlot(required.photoSlot);
                const maxPhotos = resolvedMaxPhotos(required);
                const minPhotos = resolvedMinPhotos(required);
                const isUploading = uploadingSlot === required.photoSlot;
                const atMax = acceptedPhotos.length >= maxPhotos;
                const slotMet = acceptedPhotos.length >= minPhotos;
                const anyFailed = slotPhotos.some((p) =>
                    photoHasFailedCheck(p, validationByPhotoId[p.id], taskLocation),
                );
                const allPassed =
                    acceptedPhotos.length > 0 &&
                    acceptedPhotos.every((p) =>
                        photoHasAllChecksPassed(p, validationByPhotoId[p.id], taskLocation),
                    );
                const anyValidating = slotPhotos.some((p) => validatingPhotoId === p.id);
                const awaitingValidation = slotMet && !allPassed && !anyFailed;
                const showDemo = showDemoActions && hasDemoSample(required.photoType);

                return (
                    <View key={`${required.photoSlot}-${required.photoType}`} style={styles.slotCard}>
                        <View style={styles.slotTopRow}>
                            <View
                                style={[
                                    styles.slotIcon,
                                    allPassed && styles.slotIconPass,
                                    anyFailed && styles.slotIconFail,
                                    awaitingValidation && styles.slotIconPending,
                                ]}
                            >
                                {anyValidating ? (
                                    <ActivityIndicator size="small" color="#F97316" />
                                ) : (
                                    <Ionicons
                                        name={
                                            allPassed
                                                ? 'checkmark-circle'
                                                : anyFailed
                                                  ? 'close-circle'
                                                  : awaitingValidation
                                                    ? 'time-outline'
                                                    : 'camera-outline'
                                        }
                                        size={22}
                                        color={
                                            allPassed
                                                ? '#10B981'
                                                : anyFailed
                                                  ? '#EF4444'
                                                  : '#F97316'
                                        }
                                    />
                                )}
                            </View>
                            <View style={styles.slotTitleBlock}>
                                <View style={styles.slotHeaderRow}>
                                    <Text style={styles.slotLabel}>
                                        {required.photoSlot}. {required.label}
                                    </Text>
                                    <Text style={styles.slotCount}>
                                        {acceptedPhotos.length}/{maxPhotos}
                                    </Text>
                                </View>
                                <Text style={styles.slotMeta}>{required.photoType.replace(/_/g, ' ')}</Text>
                            </View>
                        </View>

                        {required.sampleNote ? (
                            <Text style={styles.slotNote}>{required.sampleNote}</Text>
                        ) : null}
                        {required.sampleImage ? (
                            <Text style={styles.slotHint}>Expected file: {required.sampleImage}</Text>
                        ) : null}
                        {acceptedPhotos.length < minPhotos ? (
                            <Text style={styles.slotHint}>
                                At least {minPhotos} photo{minPhotos > 1 ? 's' : ''} required
                            </Text>
                        ) : null}

                        {slotPhotos.map((uploaded, index) => {
                                const validation = validationByPhotoId[uploaded.id];
                                const isValidating = validatingPhotoId === uploaded.id;
                                const qualityRejected = isQualityFailed(uploaded);
                                const isReplacing = replacingPhotoId === uploaded.id;
                                const aiRule = aiRuleFrom(validation);
                                const gpsResult = resolveGpsResult(uploaded, validation, taskLocation);
                                const qualityPass = !qualityRejected;
                                const aiPending = isValidating && !aiRule && !validation;
                                const aiPass = aiRule ? aiRule.pass : validation?.pass === true;
                                const aiFailMessage =
                                    aiRule?.decisionMessage?.trim()
                                    || aiRule?.message?.trim()
                                    || validation?.message?.trim()
                                    || '';
                                const aiMessage = aiPass
                                    ? photoValidationStatusLabel('pass', validation?.providerId ?? providerId)
                                    : aiFailMessage
                                      || photoValidationStatusLabel(
                                          validation?.requiresSupervisorReview ? 'review' : 'fail',
                                          validation?.providerId ?? providerId,
                                      );

                                return (
                                    <View key={uploaded.id} style={styles.photoItem}>
                                        <Text
                                            style={[
                                                styles.uploadedMeta,
                                                qualityRejected && styles.uploadedMetaRejected,
                                            ]}
                                        >
                                            Photo {index + 1}
                                            {uploaded.capturedAt || uploaded.uploadedAt
                                                ? ` · ${new Date(
                                                      uploaded.capturedAt || uploaded.uploadedAt!,
                                                  ).toLocaleString()}`
                                                : ''}
                                        </Text>
                                        {formatPhotoGps(uploaded) ? (
                                            <View style={styles.gpsRow}>
                                                <Ionicons name="location-outline" size={13} color="#0369A1" />
                                                <Text style={styles.gpsText}>
                                                    GPS {formatPhotoGps(uploaded)}
                                                </Text>
                                            </View>
                                        ) : null}
                                        {formatCaptureMetaLine(uploaded) ? (
                                            <Text style={styles.captureMetaText}>
                                                {formatCaptureMetaLine(uploaded)}
                                            </Text>
                                        ) : null}

                                        <View style={styles.validationResults}>
                                            <ValidationLine
                                                pass={qualityPass}
                                                message={qualityPass ? 'Quality check success' : 'Quality check failed'}
                                            />
                                            {qualityRejected
                                                ? qualityFailureReasons(uploaded).map((reason) => (
                                                      <ValidationLine key={reason} pass={false} message={reason} />
                                                  ))
                                                : null}

                                            {aiPending ? (
                                                <View style={styles.validationLine}>
                                                    <ActivityIndicator size="small" color="#F97316" />
                                                    <Text style={styles.validationPendingText}>
                                                        Image validation running…
                                                    </Text>
                                                </View>
                                            ) : validation?.supported || aiRule ? (
                                                <ValidationLine pass={aiPass} message={aiMessage} />
                                            ) : null}

                                            <ValidationLine pass={gpsResult.pass} message={gpsResult.message} />
                                        </View>

                                        {qualityRejected && canUpload ? (
                                            <View style={styles.reUploadRow}>
                                                {isReplacing ? (
                                                    <ActivityIndicator size="small" color="#DC2626" />
                                                ) : (
                                                    <>
                                                        <TouchableOpacity
                                                            style={[
                                                                styles.reUploadBtn,
                                                                styles.reUploadBtnPrimary,
                                                            ]}
                                                            onPress={() =>
                                                                reUploadPhoto(
                                                                    required,
                                                                    uploaded,
                                                                    'camera',
                                                                )
                                                            }
                                                            disabled={isUploading}
                                                        >
                                                            <Ionicons
                                                                name="camera"
                                                                size={14}
                                                                color="#fff"
                                                            />
                                                            <Text
                                                                style={styles.reUploadBtnPrimaryText}
                                                            >
                                                                Retake photo
                                                            </Text>
                                                        </TouchableOpacity>
                                                        <TouchableOpacity
                                                            style={[
                                                                styles.reUploadBtn,
                                                                styles.reUploadBtnSecondary,
                                                            ]}
                                                            onPress={() =>
                                                                reUploadPhoto(
                                                                    required,
                                                                    uploaded,
                                                                    'gallery',
                                                                )
                                                            }
                                                            disabled={isUploading}
                                                        >
                                                            <Ionicons
                                                                name="images-outline"
                                                                size={14}
                                                                color="#B91C1C"
                                                            />
                                                            <Text
                                                                style={styles.reUploadBtnSecondaryText}
                                                            >
                                                                Upload new
                                                            </Text>
                                                        </TouchableOpacity>
                                                    </>
                                                )}
                                            </View>
                                        ) : null}
                                    </View>
                                );
                            })}

                        {canUpload && !atMax ? (
                            <View style={styles.actionRow}>
                                <TouchableOpacity
                                    style={[
                                        styles.actionBtn,
                                        styles.actionBtnPrimary,
                                        (isUploading || anyValidating) && styles.actionBtnDisabled,
                                    ]}
                                    onPress={() => capturePhoto(required)}
                                    disabled={isUploading || anyValidating}
                                >
                                    {isUploading ? (
                                        <ActivityIndicator size="small" color="#fff" />
                                    ) : (
                                        <View style={styles.actionBtnContent}>
                                            <Ionicons name="camera" size={16} color="#fff" />
                                            <Text style={styles.actionBtnPrimaryText}>Camera</Text>
                                        </View>
                                    )}
                                </TouchableOpacity>
                                <TouchableOpacity
                                    style={[
                                        styles.actionBtn,
                                        styles.actionBtnSecondary,
                                        (isUploading || anyValidating) && styles.actionBtnDisabled,
                                    ]}
                                    onPress={() => pickFromLibrary(required)}
                                    disabled={isUploading || anyValidating}
                                >
                                    <Ionicons name="images-outline" size={16} color="#374151" />
                                    <Text style={styles.actionBtnSecondaryText}>Gallery</Text>
                                </TouchableOpacity>
                                {showDemo ? (
                                    <TouchableOpacity
                                        style={[
                                            styles.actionBtn,
                                            styles.actionBtnDemo,
                                            (isUploading || anyValidating) && styles.actionBtnDisabled,
                                        ]}
                                        onPress={() => useDemoSample(required)}
                                        disabled={isUploading || anyValidating}
                                    >
                                        <Ionicons name="sparkles-outline" size={16} color="#7C3AED" />
                                        <Text style={styles.actionBtnDemoText}>Demo</Text>
                                    </TouchableOpacity>
                                ) : null}
                            </View>
                        ) : null}
                    </View>
                );
            })}
            <InAppCameraModal
                visible={cameraTarget != null}
                title={cameraTarget?.required.label ?? 'Capture photo'}
                photoType={cameraTarget?.required.photoType}
                onCancel={() => setCameraTarget(null)}
                onCaptured={(result) => {
                    void handleInAppCaptured(result);
                }}
            />
        </View>
    );
}

const styles = StyleSheet.create({
    card: {
        backgroundColor: '#fff',
        borderRadius: 14,
        padding: 16,
        marginBottom: 12,
        shadowColor: '#000',
        shadowOpacity: 0.04,
        shadowRadius: 8,
        elevation: 2,
    },
    cardDisabled: {
        backgroundColor: '#F9FAFB',
        opacity: 0.92,
    },
    headerRow: {
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        marginBottom: 4,
    },
    headerTitleBlock: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        flexShrink: 1,
        marginRight: 8,
    },
    providerBadge: {
        fontSize: 10,
        fontWeight: '700',
        fontFamily: Platform.OS === 'ios' ? 'Menlo' : 'monospace',
        color: '#4B5563',
        backgroundColor: '#F3F4F6',
        borderRadius: 4,
        overflow: 'hidden',
        paddingHorizontal: 6,
        paddingVertical: 2,
        textTransform: 'lowercase',
    },
    headerActions: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 10,
    },
    resetBtn: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 4,
        paddingHorizontal: 8,
        paddingVertical: 4,
        borderRadius: 6,
        borderWidth: 1,
        borderColor: '#FECACA',
        backgroundColor: '#FEF2F2',
    },
    resetBtnText: {
        fontSize: 11,
        fontWeight: '700',
        color: '#DC2626',
    },
    sectionTitle: {
        fontSize: 13,
        fontWeight: '700',
        color: '#374151',
        textTransform: 'uppercase',
        letterSpacing: 0.5,
    },
    progressText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#F97316',
    },
    subtitle: {
        fontSize: 13,
        color: '#6B7280',
        marginBottom: 12,
        lineHeight: 18,
    },
    hintBox: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        backgroundColor: '#EFF6FF',
        borderRadius: 10,
        padding: 10,
        marginBottom: 12,
    },
    hintText: {
        flex: 1,
        fontSize: 12,
        color: '#0369A1',
        fontWeight: '600',
    },
    slotCard: {
        paddingVertical: 14,
        paddingHorizontal: 12,
        marginBottom: 10,
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#F3F4F6',
        backgroundColor: '#FAFAFA',
    },
    slotTopRow: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 10,
    },
    slotTitleBlock: {
        flex: 1,
    },
    slotIcon: {
        width: 36,
        height: 36,
        borderRadius: 18,
        backgroundColor: '#FFF7ED',
        alignItems: 'center',
        justifyContent: 'center',
        marginTop: 2,
    },
    slotIconPending: {
        backgroundColor: '#FFF7ED',
    },
    slotIconPass: {
        backgroundColor: '#ECFDF5',
    },
    slotIconFail: {
        backgroundColor: '#FEF2F2',
    },
    slotHint: {
        fontSize: 11,
        color: '#9CA3AF',
        marginTop: 6,
        fontStyle: 'italic',
    },
    slotHeaderRow: {
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 8,
    },
    slotCount: {
        fontSize: 12,
        fontWeight: '700',
        color: '#6B7280',
    },
    photoItem: {
        marginTop: 8,
        paddingTop: 8,
        borderTopWidth: 1,
        borderTopColor: '#F3F4F6',
    },
    slotLabel: {
        fontSize: 14,
        fontWeight: '700',
        color: '#111827',
    },
    slotMeta: {
        fontSize: 11,
        color: '#9CA3AF',
        marginTop: 2,
        textTransform: 'capitalize',
    },
    slotNote: {
        fontSize: 11,
        color: '#B45309',
        marginTop: 4,
    },
    uploadedMeta: {
        fontSize: 11,
        color: '#10B981',
        marginTop: 4,
        fontWeight: '600',
    },
    uploadedMetaRejected: {
        color: '#B91C1C',
        textDecorationLine: 'line-through',
    },
    gpsRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 4,
        marginTop: 4,
    },
    gpsText: {
        fontSize: 11,
        color: '#0369A1',
        fontWeight: '600',
    },
    captureMetaText: {
        marginTop: 3,
        fontSize: 11,
        color: '#6B7280',
        fontWeight: '500',
    },
    validationResults: {
        marginTop: 8,
        gap: 6,
    },
    validationLine: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 6,
    },
    validationLineText: {
        flex: 1,
        fontSize: 13,
        lineHeight: 18,
        fontWeight: '700',
    },
    validationLinePass: {
        color: '#059669',
    },
    validationLineFail: {
        color: '#DC2626',
    },
    validationPendingText: {
        flex: 1,
        fontSize: 13,
        lineHeight: 18,
        fontWeight: '600',
        color: '#D97706',
    },
    qualityBanner: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 8,
        backgroundColor: '#FEF2F2',
        borderWidth: 1,
        borderColor: '#FECACA',
        borderRadius: 10,
        padding: 10,
        marginBottom: 12,
    },
    qualityBannerText: {
        flex: 1,
        fontSize: 12,
        lineHeight: 17,
        color: '#B91C1C',
        fontWeight: '600',
    },
    qualityBox: {
        marginTop: 8,
        padding: 10,
        borderRadius: 10,
        borderWidth: 1,
    },
    qualityBoxPass: {
        backgroundColor: '#ECFDF5',
        borderColor: '#A7F3D0',
    },
    qualityBoxFail: {
        backgroundColor: '#FEF2F2',
        borderColor: '#FECACA',
    },
    qualityHeaderRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
    },
    qualityTitle: {
        flex: 1,
        fontSize: 13,
        fontWeight: '800',
    },
    qualityTitlePass: {
        color: '#047857',
    },
    qualityTitleFail: {
        color: '#B91C1C',
    },
    qualityReasonRow: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 6,
        marginTop: 6,
        paddingLeft: 2,
    },
    qualityBullet: {
        fontSize: 13,
        lineHeight: 17,
        color: '#B91C1C',
        fontWeight: '800',
    },
    qualityReasonText: {
        flex: 1,
        fontSize: 12,
        lineHeight: 17,
        color: '#991B1B',
        fontWeight: '600',
    },
    reUploadRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        marginTop: 10,
    },
    reUploadBtn: {
        flex: 1,
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
        paddingVertical: 9,
        paddingHorizontal: 10,
        borderRadius: 9,
    },
    reUploadBtnPrimary: {
        backgroundColor: '#DC2626',
    },
    reUploadBtnSecondary: {
        backgroundColor: '#fff',
        borderWidth: 1,
        borderColor: '#FCA5A5',
    },
    reUploadBtnPrimaryText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#fff',
    },
    reUploadBtnSecondaryText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#B91C1C',
    },
    validationBadge: {
        alignSelf: 'flex-start',
        marginTop: 6,
        paddingHorizontal: 8,
        paddingVertical: 3,
        borderRadius: 6,
    },
    validationPass: {
        backgroundColor: '#ECFDF5',
    },
    validationFail: {
        backgroundColor: '#FEF2F2',
    },
    validationReview: {
        backgroundColor: '#FFFBEB',
    },
    validationBadgeText: {
        fontSize: 11,
        fontWeight: '800',
        letterSpacing: 0.5,
    },
    validationPassText: {
        color: '#059669',
    },
    validationFailText: {
        color: '#DC2626',
    },
    validationReviewText: {
        color: '#D97706',
    },
    actionRow: {
        flexDirection: 'row',
        flexWrap: 'wrap',
        gap: 8,
        marginTop: 12,
    },
    actionBtn: {
        flex: 1,
        minWidth: 88,
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
        paddingVertical: 10,
        paddingHorizontal: 10,
        borderRadius: 10,
    },
    actionBtnContent: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
    },
    actionBtnPrimary: {
        backgroundColor: '#F97316',
    },
    actionBtnSecondary: {
        backgroundColor: '#F9FAFB',
        borderWidth: 1,
        borderColor: '#E5E7EB',
    },
    actionBtnDemo: {
        backgroundColor: '#F5F3FF',
        borderWidth: 1,
        borderColor: '#DDD6FE',
    },
    actionBtnDisabled: {
        opacity: 0.65,
    },
    actionBtnPrimaryText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#fff',
    },
    actionBtnSecondaryText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#374151',
    },
    actionBtnDemoText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#7C3AED',
    },
    errorText: {
        fontSize: 13,
        color: '#B45309',
        lineHeight: 18,
    },
    retryBtn: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        marginTop: 10,
        alignSelf: 'flex-start',
        paddingVertical: 6,
        paddingHorizontal: 10,
        borderRadius: 8,
        backgroundColor: '#FFF7ED',
    },
    retryText: {
        fontSize: 13,
        fontWeight: '700',
        color: '#F97316',
    },
    pendingBox: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 10,
        marginTop: 4,
        padding: 12,
        borderRadius: 10,
        backgroundColor: '#FFFBEB',
        borderWidth: 1,
        borderColor: '#FDE68A',
    },
    pendingText: {
        flex: 1,
        fontSize: 13,
        lineHeight: 18,
        color: '#92400E',
        fontWeight: '500',
    },
    statusBanner: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        marginBottom: 10,
        padding: 10,
        borderRadius: 10,
        backgroundColor: '#F3F4F6',
    },
    statusBannerText: {
        flex: 1,
        fontSize: 12,
        lineHeight: 17,
        color: '#4B5563',
        fontWeight: '600',
    },
});
