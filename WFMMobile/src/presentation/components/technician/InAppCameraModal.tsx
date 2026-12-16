import React, { useEffect, useRef, useState } from 'react';
import {
    ActivityIndicator,
    Image,
    Modal,
    Platform,
    StyleSheet,
    Text,
    TouchableOpacity,
    View,
} from 'react-native';
import { CameraView, useCameraPermissions, type CameraType } from 'expo-camera';
import { Ionicons } from '@expo/vector-icons';
import { buildCaptureMetadata, type CapturedPhotoResult } from '../../../services/captureMetadata';
import { evaluateDeviceQuality, liveCaptureHints } from '../../../services/imageQuality';

type Props = {
    visible: boolean;
    title?: string;
    photoType?: string;
    onCancel: () => void;
    onCaptured: (result: CapturedPhotoResult) => void;
};

type ReviewState =
    | { phase: 'live' }
    | { phase: 'checking'; previewUri: string }
    | { phase: 'failed'; previewUri: string; guidance: string[] };

/**
 * Full-screen in-app camera. Stamps GPS, timestamp, orientation, camera model,
 * and image dimensions at shutter time — not at gallery-pick / upload time.
 * After shutter, an on-device quality gate shows retake guidance before upload.
 */
export function InAppCameraModal({
    visible,
    title = 'Capture photo',
    photoType,
    onCancel,
    onCaptured,
}: Props) {
    const cameraRef = useRef<CameraView>(null);
    const cancelledRef = useRef(false);
    const [permission, requestPermission] = useCameraPermissions();
    const [facing, setFacing] = useState<CameraType>('back');
    const [flash, setFlash] = useState<'off' | 'on'>('off');
    const [ready, setReady] = useState(false);
    const [capturing, setCapturing] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [review, setReview] = useState<ReviewState>({ phase: 'live' });
    const liveHints = liveCaptureHints(photoType);

    useEffect(() => {
        cancelledRef.current = !visible;
        if (!visible) {
            setReady(false);
            setCapturing(false);
            setError(null);
            setReview({ phase: 'live' });
            return;
        }
        if (Platform.OS === 'web') {
            setError('In-app camera is available on Android and iOS devices.');
            return;
        }
        if (!permission?.granted) {
            void requestPermission();
        }
    }, [visible, permission?.granted, requestPermission]);

    const acceptCapture = (captured: CapturedPhotoResult) => {
        setReview({ phase: 'live' });
        onCaptured(captured);
    };

    const takePicture = async () => {
        if (!cameraRef.current || !ready || capturing || review.phase !== 'live') return;
        setCapturing(true);
        setError(null);
        try {
            const capturedAt = new Date().toISOString();
            const photo = await cameraRef.current.takePictureAsync({
                quality: 0.85,
                exif: true,
                skipProcessing: false,
            });
            if (!photo?.uri) {
                setError('Camera did not return an image. Try again.');
                return;
            }

            const metadata = await buildCaptureMetadata({
                uri: photo.uri,
                width: photo.width,
                height: photo.height,
                exif: (photo.exif as Record<string, unknown> | null) ?? null,
                capturedAt,
            });

            const captured: CapturedPhotoResult = {
                uri: photo.uri,
                mimeType: 'image/jpeg',
                metadata,
            };
            setReview({ phase: 'checking', previewUri: photo.uri });

            const verdict = await evaluateDeviceQuality({
                uri: photo.uri,
                width: photo.width,
                height: photo.height,
                photoType,
                orientation: metadata.orientation,
            });

            if (cancelledRef.current) return;
            if (verdict.pass) {
                acceptCapture(captured);
                return;
            }
            setReview({
                phase: 'failed',
                previewUri: photo.uri,
                guidance: verdict.guidance,
            });
        } catch (err: any) {
            setReview({ phase: 'live' });
            setError(typeof err?.message === 'string' ? err.message : 'Failed to capture photo.');
        } finally {
            setCapturing(false);
        }
    };

    const body = () => {
        if (Platform.OS === 'web') {
            return (
                <View style={styles.centered}>
                    <Ionicons name="phone-portrait-outline" size={40} color="#9CA3AF" />
                    <Text style={styles.message}>Use an Android or iOS device for in-app capture.</Text>
                    <TouchableOpacity style={styles.secondaryBtn} onPress={onCancel}>
                        <Text style={styles.secondaryBtnText}>Close</Text>
                    </TouchableOpacity>
                </View>
            );
        }

        if (!permission) {
            return (
                <View style={styles.centered}>
                    <ActivityIndicator color="#F97316" size="large" />
                </View>
            );
        }

        if (!permission.granted) {
            return (
                <View style={styles.centered}>
                    <Ionicons name="camera-outline" size={40} color="#9CA3AF" />
                    <Text style={styles.message}>Camera access is required to capture validation photos with GPS metadata.</Text>
                    <TouchableOpacity style={styles.primaryBtn} onPress={() => void requestPermission()}>
                        <Text style={styles.primaryBtnText}>Allow camera</Text>
                    </TouchableOpacity>
                    <TouchableOpacity style={styles.secondaryBtn} onPress={onCancel}>
                        <Text style={styles.secondaryBtnText}>Cancel</Text>
                    </TouchableOpacity>
                </View>
            );
        }

        const reviewing = review.phase !== 'live';

        return (
            <>
                <CameraView
                    ref={cameraRef}
                    style={StyleSheet.absoluteFill}
                    facing={facing}
                    flash={flash}
                    mode="picture"
                    onCameraReady={() => setReady(true)}
                />
                {reviewing ? (
                    <Image source={{ uri: review.previewUri }} style={StyleSheet.absoluteFill} />
                ) : null}
                <View style={styles.topBar}>
                    <TouchableOpacity style={styles.iconBtn} onPress={onCancel} accessibilityLabel="Cancel">
                        <Ionicons name="close" size={26} color="#fff" />
                    </TouchableOpacity>
                    <Text style={styles.title} numberOfLines={1}>
                        {title}
                    </Text>
                    <TouchableOpacity
                        style={styles.iconBtn}
                        onPress={() => setFlash((prev) => (prev === 'off' ? 'on' : 'off'))}
                        accessibilityLabel="Toggle flash"
                    >
                        <Ionicons name={flash === 'on' ? 'flash' : 'flash-off'} size={22} color="#fff" />
                    </TouchableOpacity>
                </View>

                {!reviewing ? (
                    <View style={styles.metaHint}>
                        <Ionicons name="location-outline" size={14} color="#fff" />
                        <Text style={styles.metaHintText}>
                            GPS · timestamp · orientation · camera model · size
                        </Text>
                    </View>
                ) : null}

                {!reviewing && liveHints.length > 0 ? (
                    <View style={styles.liveHints}>
                        {liveHints.map((hint) => (
                            <View key={hint} style={styles.liveHintChip}>
                                <Ionicons name="information-circle-outline" size={14} color="#FFF7ED" />
                                <Text style={styles.liveHintText}>{hint}</Text>
                            </View>
                        ))}
                    </View>
                ) : null}

                {error ? (
                    <View style={styles.errorBanner}>
                        <Text style={styles.errorText}>{error}</Text>
                    </View>
                ) : null}

                {review.phase === 'checking' ? (
                    <View style={styles.guidanceCard}>
                        <ActivityIndicator color="#F97316" />
                        <Text style={styles.guidanceTitle}>Checking image quality…</Text>
                        <Text style={styles.guidanceBody}>Blur, lighting, shake, and framing are reviewed on this device before upload.</Text>
                    </View>
                ) : null}

                {review.phase === 'failed' ? (
                    <View style={styles.guidanceCard}>
                        <View style={styles.guidanceHeader}>
                            <Ionicons name="alert-circle" size={20} color="#F97316" />
                            <Text style={styles.guidanceTitle}>Retake this photo</Text>
                        </View>
                        {review.guidance.map((message) => (
                            <Text key={message} style={styles.guidanceItem}>
                                •  {message}
                            </Text>
                        ))}
                        <Text style={styles.guidanceBody}>Fix the issue and capture again. This photo was not uploaded.</Text>
                    </View>
                ) : null}

                <View style={[styles.bottomBar, review.phase !== 'live' && styles.bottomBarCentered]}>
                    {review.phase === 'live' ? (
                        <>
                            <TouchableOpacity
                                style={styles.iconBtn}
                                onPress={() => setFacing((prev) => (prev === 'back' ? 'front' : 'back'))}
                                accessibilityLabel="Flip camera"
                            >
                                <Ionicons name="camera-reverse-outline" size={28} color="#fff" />
                            </TouchableOpacity>

                            <TouchableOpacity
                                style={[styles.shutter, (!ready || capturing) && styles.shutterDisabled]}
                                onPress={() => void takePicture()}
                                disabled={!ready || capturing}
                                accessibilityLabel="Take photo"
                            >
                                {capturing ? (
                                    <ActivityIndicator color="#111827" />
                                ) : (
                                    <View style={styles.shutterInner} />
                                )}
                            </TouchableOpacity>

                            <View style={styles.iconBtnPlaceholder} />
                        </>
                    ) : review.phase === 'failed' ? (
                        <TouchableOpacity
                            style={styles.retakeBtn}
                            onPress={() => {
                                setError(null);
                                setReview({ phase: 'live' });
                            }}
                            accessibilityLabel="Retake photo"
                        >
                            <Ionicons name="camera-outline" size={20} color="#111827" />
                            <Text style={styles.retakeBtnText}>Retake photo</Text>
                        </TouchableOpacity>
                    ) : (
                        <View style={styles.iconBtnPlaceholder} />
                    )}
                </View>
            </>
        );
    };

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="fullScreen" onRequestClose={onCancel}>
            <View style={styles.root}>{body()}</View>
        </Modal>
    );
}

const styles = StyleSheet.create({
    root: {
        flex: 1,
        backgroundColor: '#000',
    },
    centered: {
        flex: 1,
        alignItems: 'center',
        justifyContent: 'center',
        paddingHorizontal: 28,
        gap: 14,
        backgroundColor: '#111827',
    },
    message: {
        color: '#E5E7EB',
        textAlign: 'center',
        fontSize: 15,
        lineHeight: 22,
    },
    primaryBtn: {
        marginTop: 8,
        backgroundColor: '#F97316',
        paddingHorizontal: 18,
        paddingVertical: 12,
        borderRadius: 10,
    },
    primaryBtnText: {
        color: '#fff',
        fontWeight: '700',
        fontSize: 15,
    },
    secondaryBtn: {
        paddingHorizontal: 14,
        paddingVertical: 10,
    },
    secondaryBtnText: {
        color: '#D1D5DB',
        fontWeight: '600',
    },
    topBar: {
        position: 'absolute',
        top: 48,
        left: 12,
        right: 12,
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        zIndex: 2,
    },
    title: {
        flex: 1,
        marginHorizontal: 10,
        color: '#fff',
        fontSize: 16,
        fontWeight: '700',
        textAlign: 'center',
        textShadowColor: 'rgba(0,0,0,0.55)',
        textShadowOffset: { width: 0, height: 1 },
        textShadowRadius: 3,
    },
    iconBtn: {
        width: 44,
        height: 44,
        borderRadius: 22,
        backgroundColor: 'rgba(0,0,0,0.45)',
        alignItems: 'center',
        justifyContent: 'center',
    },
    iconBtnPlaceholder: {
        width: 44,
        height: 44,
    },
    metaHint: {
        position: 'absolute',
        top: 108,
        alignSelf: 'center',
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: 'rgba(0,0,0,0.45)',
        paddingHorizontal: 12,
        paddingVertical: 6,
        borderRadius: 999,
        zIndex: 2,
    },
    metaHintText: {
        color: '#F9FAFB',
        fontSize: 12,
        fontWeight: '600',
    },
    liveHints: {
        position: 'absolute',
        top: 146,
        left: 16,
        right: 16,
        gap: 8,
        zIndex: 2,
    },
    liveHintChip: {
        alignSelf: 'center',
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: 'rgba(154, 52, 18, 0.88)',
        paddingHorizontal: 12,
        paddingVertical: 7,
        borderRadius: 999,
    },
    liveHintText: {
        color: '#FFF7ED',
        fontSize: 13,
        fontWeight: '700',
    },
    errorBanner: {
        position: 'absolute',
        left: 16,
        right: 16,
        bottom: 150,
        backgroundColor: 'rgba(220,38,38,0.92)',
        borderRadius: 10,
        paddingHorizontal: 12,
        paddingVertical: 10,
        zIndex: 2,
    },
    errorText: {
        color: '#fff',
        textAlign: 'center',
        fontWeight: '600',
    },
    guidanceCard: {
        position: 'absolute',
        left: 16,
        right: 16,
        bottom: 120,
        backgroundColor: 'rgba(17,24,39,0.92)',
        borderRadius: 14,
        paddingHorizontal: 16,
        paddingVertical: 14,
        gap: 6,
        zIndex: 3,
    },
    guidanceHeader: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        marginBottom: 2,
    },
    guidanceTitle: {
        color: '#fff',
        fontSize: 16,
        fontWeight: '800',
    },
    guidanceItem: {
        color: '#FED7AA',
        fontSize: 15,
        fontWeight: '700',
        lineHeight: 22,
    },
    guidanceBody: {
        marginTop: 4,
        color: '#D1D5DB',
        fontSize: 13,
        lineHeight: 18,
    },
    bottomBar: {
        position: 'absolute',
        left: 0,
        right: 0,
        bottom: 36,
        paddingHorizontal: 28,
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        zIndex: 2,
    },
    bottomBarCentered: {
        justifyContent: 'center',
    },
    shutter: {
        width: 76,
        height: 76,
        borderRadius: 38,
        borderWidth: 4,
        borderColor: '#fff',
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: 'rgba(255,255,255,0.15)',
    },
    shutterDisabled: {
        opacity: 0.55,
    },
    shutterInner: {
        width: 58,
        height: 58,
        borderRadius: 29,
        backgroundColor: '#fff',
    },
    retakeBtn: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        backgroundColor: '#fff',
        paddingHorizontal: 22,
        paddingVertical: 14,
        borderRadius: 999,
    },
    retakeBtnText: {
        color: '#111827',
        fontSize: 16,
        fontWeight: '800',
    },
});
