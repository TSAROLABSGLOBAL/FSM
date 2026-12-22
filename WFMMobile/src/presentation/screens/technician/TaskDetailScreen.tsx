// Task Detail Screen — complete task management with backend services
import React, { useState, useRef, useEffect, useCallback } from 'react';
import {
    View, Text, StyleSheet, ScrollView, TouchableOpacity, Alert,
    TextInput, ActivityIndicator, FlatList, Linking, Platform,
    Image, Modal, RefreshControl, AppState,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useRoute, useNavigation, useFocusEffect } from '@react-navigation/native';
import { Audio, Video, ResizeMode } from 'expo-av';
import * as ImagePicker from 'expo-image-picker';
import * as DocumentPicker from 'expo-document-picker';
import * as FileSystem from 'expo-file-system/legacy';
import * as IntentLauncher from 'expo-intent-launcher';
import { Task, TaskStatus } from '../../../domain/entities/Task';
import {
    taskService, TaskDocument, TaskNote, AssignedDevice, FaultyDevice, TaskMaterial, isPersistedNoteId,
    materialStatusLabel,
} from '../../../data/api/taskService';
import { isMockMode, orderApiClient, processApiClient, tokenStorage } from '../../../data/api/apiClient';
import { resolveTechnicianTaskId } from '../../../data/api/technicianIdentity';
import { userRepository } from '../../../data/repositories_impl/UserRepositoryImpl';
import { useAuth } from '../../navigation/AuthContext';
import { EvidenceCompleteModal, EvidenceFormValue } from '../../components/technician/EvidenceCompleteModal';
import { AssetReservePanel } from '../../components/technician/AssetReservePanel';
import { TaskPhotoValidationSection } from '../../components/technician/TaskPhotoValidationSection';
import { TaskExternalTestResultsPanel } from '../../components/technician/TaskExternalTestResultsPanel';
import { visionService } from '../../../data/api/visionService';
import { photoValidationUiFor } from '../../../data/vision/photoValidationTasks';
import InventoryDeviceAssignModal from './InventoryDeviceAssignModal';
import FaultyDeviceModal, { FaultyDeviceDetailsModal } from './FaultyDeviceModal';
import MaterialReserveModal, {
    MaterialUnreserveModal, MaterialDetailsModal, materialErrorMessage,
} from './MaterialReserveModal';

// ─── File Preview Helpers ────────────────────────────────────────────────────
const IMG_EXT = ['png', 'jpg', 'jpeg', 'gif', 'bmp', 'webp', 'wmf', 'svg'];
const AUDIO_EXT = ['mp3', 'wav', 'ogg', 'aac', 'm4a', 'webm', 'flac', 'wma'];
const VIDEO_EXT = ['mp4', 'mov', 'avi', 'mkv', 'webm', 'wmv', 'flv'];
const PDF_EXT = ['pdf'];
const OFFICE_EXT = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx'];
const TEXT_EXT = ['txt', 'csv', 'json', 'xml', 'html', 'htm', 'css', 'js', 'ts', 'md', 'log'];
const NGROK_HEADERS = { 'ngrok-skip-browser-warning': 'true' };
const ON_HOLD_DELAY_MS = 24 * 60 * 60 * 1000;
const MAX_PHOTO_SIZE_BYTES = 300 * 1024;
const PHOTO_SIZE_EXCEEDED_MESSAGE = 'Exceeding the size, unable to upload.';

function getExt(name: string): string {
    return (name.split('.').pop() ?? '').toLowerCase();
}

type PreviewKind = 'image' | 'audio' | 'video' | 'pdf' | 'office' | 'text' | 'unknown';

function classifyFile(filename: string, docType?: string): PreviewKind {
    const ext = getExt(filename);
    if (IMG_EXT.includes(ext) || docType === 'photo') return 'image';
    if (AUDIO_EXT.includes(ext) || docType === 'audio') return 'audio';
    if (VIDEO_EXT.includes(ext) || docType === 'video') return 'video';
    if (PDF_EXT.includes(ext)) return 'pdf';
    if (OFFICE_EXT.includes(ext)) return 'office';
    if (TEXT_EXT.includes(ext)) return 'text';
    return 'unknown';
}

function previewIcon(kind: PreviewKind): string {
    switch (kind) {
        case 'image': return 'image-outline';
        case 'audio': return 'musical-notes-outline';
        case 'video': return 'videocam-outline';
        case 'pdf': return 'document-text-outline';
        case 'office': return 'reader-outline';
        case 'text': return 'code-slash-outline';
        default: return 'document-outline';
    }
}

function validatePhotoSize(asset: ImagePicker.ImagePickerAsset): boolean {
    if (typeof asset.fileSize === 'number' && asset.fileSize > MAX_PHOTO_SIZE_BYTES) {
        Alert.alert('Photo size exceeded', PHOTO_SIZE_EXCEEDED_MESSAGE);
        return false;
    }
    return true;
}

async function assertMediaReachable(url: string, headers: Record<string, string>): Promise<void> {
    const response = await fetch(url, { headers });
    if (!response.ok) {
        throw new Error(`File request failed (${response.status}).`);
    }
    const contentType = response.headers.get('content-type') ?? '';
    if (contentType.toLowerCase().includes('text/html')) {
        throw new Error('File URL returned an HTML page instead of the uploaded file.');
    }
}

// Prefer the explicit location.city; otherwise fall back to parsing the city out of an
// address of the form "…, City, State" (e.g. "123 Main St — Install, Chicago, IL").
function deriveTaskCity(task: Task): string | undefined {
    const city = task.location?.city?.trim();
    if (city) return city;
    const address = task.location?.address?.trim();
    if (!address) return undefined;
    const parts = address.split(',').map((p) => p.trim()).filter(Boolean);
    if (parts.length >= 2) return parts[parts.length - 2];
    return undefined;
}

function isDelayedTask(task: Pick<Task, 'status' | 'updatedAt'>): boolean {
    if (task.status !== 'on_hold') return false;
    const updatedAt = new Date(task.updatedAt).getTime();
    return Number.isFinite(updatedAt) && Date.now() - updatedAt > ON_HOLD_DELAY_MS;
}

function formatTaskStatus(status: TaskStatus, delayed = false): string {
    if (delayed) return 'Delayed';
    switch (status) {
        case 'in_progress': return 'In Progress';
        case 'traveling': return 'Traveling';
        case 'arrived': return 'Arrived';
        case 'on_hold': return 'On Hold';
        case 'assigned': return 'Assigned';
        case 'completed': return 'Completed';
        case 'rejected': return 'Rejected';
        case 'scheduled': return 'Scheduled';
        case 'accepted': return 'Assigned';
        case 'unassigned': return 'Unassigned';
        default: return String(status).replace(/_/g, ' ');
    }
}

// ─── Document Preview Modal ──────────────────────────────────────────────────
function DocumentPreviewModal({ visible, doc, onClose }: {
    visible: boolean; doc: TaskDocument | null; onClose: () => void;
}) {
    const [textContent, setTextContent] = useState<string | null>(null);
    const [loadingText, setLoadingText] = useState(false);
    const [audioPlaying, setAudioPlaying] = useState(false);
    const [imageFailed, setImageFailed] = useState(false);
    const [mediaError, setMediaError] = useState<string | null>(null);
    const [mediaHeaders, setMediaHeaders] = useState<Record<string, string>>(NGROK_HEADERS);
    const soundRef = useRef<Audio.Sound | null>(null);

    const kind = doc ? classifyFile(doc.filename, doc.documentType) : 'unknown';
    const url = doc?.url ?? doc?.storagePath ?? '';

    useEffect(() => {
        setImageFailed(false);
        setMediaError(null);
    }, [doc?.id, visible]);

    useEffect(() => {
        let mounted = true;
        tokenStorage.get()
            .then((token) => {
                if (!mounted) return;
                setMediaHeaders(token
                    ? { ...NGROK_HEADERS, Authorization: `Bearer ${token}` }
                    : NGROK_HEADERS);
            })
            .catch(() => {
                if (mounted) setMediaHeaders(NGROK_HEADERS);
            });
        return () => { mounted = false; };
    }, [doc?.id, visible]);

    useEffect(() => {
        if (!visible || !url || !['image', 'audio', 'video'].includes(kind)) return;
        let mounted = true;
        assertMediaReachable(url, mediaHeaders)
            .then(() => {
                if (mounted) setMediaError(null);
            })
            .catch((err: any) => {
                if (mounted) setMediaError(err?.message ?? 'File URL is not reachable.');
            });
        return () => { mounted = false; };
    }, [kind, mediaHeaders, url, visible]);

    useEffect(() => {
        if (visible && doc && kind === 'text' && url) {
            setLoadingText(true);
            fetch(url, { headers: mediaHeaders }).then(r => r.text()).then(t => setTextContent(t))
                .catch(() => setTextContent('Failed to load file content.'))
                .finally(() => setLoadingText(false));
        }
        return () => { setTextContent(null); };
    }, [visible, doc, kind, mediaHeaders, url]);

    useEffect(() => {
        return () => {
            if (soundRef.current) {
                soundRef.current.unloadAsync().catch(() => { });
                soundRef.current = null;
            }
        };
    }, [visible]);

    const toggleAudio = async () => {
        if (!url) return;
        if (soundRef.current) {
            if (audioPlaying) { await soundRef.current.pauseAsync(); setAudioPlaying(false); }
            else { await soundRef.current.playAsync(); setAudioPlaying(true); }
            return;
        }
        try {
            await assertMediaReachable(url, mediaHeaders);
            await Audio.setAudioModeAsync({ allowsRecordingIOS: false, playsInSilentModeIOS: true });
            const { sound } = await Audio.Sound.createAsync({ uri: url, headers: mediaHeaders }, { shouldPlay: true });
            soundRef.current = sound;
            setAudioPlaying(true);
            sound.setOnPlaybackStatusUpdate((status: any) => {
                if (status.didJustFinish) { setAudioPlaying(false); }
            });
        } catch (err: any) {
            Alert.alert('Error', err?.message ?? 'Cannot play audio.');
        }
    };

    const handleClose = async () => {
        if (soundRef.current) {
            await soundRef.current.stopAsync().catch(() => { });
            await soundRef.current.unloadAsync().catch(() => { });
            soundRef.current = null;
            setAudioPlaying(false);
        }
        onClose();
    };

    const openExternal = () => {
        if (url) Linking.openURL(url).catch(() => Alert.alert('Error', 'Cannot open file.'));
    };

    if (!doc) return null;

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={handleClose}>
            <View style={pvStyles.container}>
                <View style={pvStyles.header}>
                    <TouchableOpacity onPress={handleClose} style={pvStyles.closeBtn}>
                        <Ionicons name="close" size={24} color="#374151" />
                    </TouchableOpacity>
                    <Text style={pvStyles.title} numberOfLines={1}>{doc.filename}</Text>
                    <TouchableOpacity onPress={openExternal} style={pvStyles.externalBtn}>
                        <Ionicons name="open-outline" size={22} color="#F97316" />
                    </TouchableOpacity>
                </View>
                {mediaError ? (
                    <View style={pvStyles.errorBanner}>
                        <Ionicons name="alert-circle-outline" size={16} color="#F97316" />
                        <Text style={pvStyles.errorText}>{mediaError}</Text>
                    </View>
                ) : null}
                <View style={pvStyles.body}>
                    {kind === 'image' ? (
                        imageFailed ? (
                            <View style={pvStyles.fallbackContainer}>
                                <Ionicons name="image-outline" size={64} color="#9CA3AF" />
                                <Text style={pvStyles.fallbackText}>Image preview could not be loaded.</Text>
                                <TouchableOpacity style={pvStyles.openBtn} onPress={openExternal}>
                                    <Text style={pvStyles.openBtnText}>Open Externally</Text>
                                </TouchableOpacity>
                            </View>
                        ) : (
                            <Image
                                source={{ uri: url, headers: mediaHeaders }}
                                style={pvStyles.previewImage}
                                resizeMode="contain"
                                onError={() => setImageFailed(true)}
                            />
                        )
                    ) : kind === 'audio' ? (
                        <View style={pvStyles.audioContainer}>
                            <View style={pvStyles.audioCircle}>
                                <Ionicons name="musical-notes" size={48} color="#F97316" />
                            </View>
                            <Text style={pvStyles.audioFilename}>{doc.filename}</Text>
                            <Text style={pvStyles.audioMeta}>{Math.round(doc.fileSize / 1024)} KB</Text>
                            {Platform.OS === 'web' ? (
                                <View style={pvStyles.webPlayerWrap}>
                                    {/* @ts-ignore — HTML audio element on web */}
                                    <audio controls src={url} style={{ width: '100%', maxWidth: 400 }} />
                                </View>
                            ) : (
                                <TouchableOpacity style={pvStyles.playBtn} onPress={toggleAudio}>
                                    <Ionicons name={audioPlaying ? 'pause' : 'play'} size={28} color="#fff" />
                                    <Text style={pvStyles.playBtnText}>{audioPlaying ? 'Pause' : 'Play'}</Text>
                                </TouchableOpacity>
                            )}
                        </View>
                    ) : kind === 'video' ? (
                        Platform.OS === 'web' ? (
                            <View style={pvStyles.videoWrap}>
                                {/* @ts-ignore — HTML video element on web */}
                                <video controls src={url} style={{ width: '100%', maxHeight: '80vh', borderRadius: 12, backgroundColor: '#000' }} />
                            </View>
                        ) : (
                            <Video source={{ uri: url, headers: mediaHeaders }} style={pvStyles.videoNative}
                                useNativeControls resizeMode={ResizeMode.CONTAIN} shouldPlay />
                        )
                    ) : kind === 'pdf' ? (
                        Platform.OS === 'web' ? (
                            // @ts-ignore — HTML iframe element on web
                            <iframe src={url} style={{ width: '100%', height: '100%', border: 'none', borderRadius: 12 }} />
                        ) : (
                            <View style={pvStyles.fallbackContainer}>
                                <Ionicons name="document-text" size={64} color="#EF4444" />
                                <Text style={pvStyles.fallbackText}>PDF preview not available on this device.</Text>
                                <TouchableOpacity style={pvStyles.openBtn} onPress={openExternal}>
                                    <Text style={pvStyles.openBtnText}>Open in Browser</Text>
                                </TouchableOpacity>
                            </View>
                        )
                    ) : kind === 'office' ? (
                        Platform.OS === 'web' ? (
                            // @ts-ignore — HTML iframe element on web
                            <iframe
                                src={`https://docs.google.com/gview?url=${encodeURIComponent(url)}&embedded=true`}
                                style={{ width: '100%', height: '100%', border: 'none', borderRadius: 12 }}
                            />
                        ) : (
                            <View style={pvStyles.fallbackContainer}>
                                <Ionicons name="reader" size={64} color="#6366F1" />
                                <Text style={pvStyles.fallbackText}>Office document preview requires a browser.</Text>
                                <TouchableOpacity style={pvStyles.openBtn} onPress={openExternal}>
                                    <Text style={pvStyles.openBtnText}>Open Externally</Text>
                                </TouchableOpacity>
                            </View>
                        )
                    ) : kind === 'text' ? (
                        <ScrollView style={pvStyles.textScroll} contentContainerStyle={{ padding: 16 }}>
                            {loadingText ? <ActivityIndicator size="large" color="#F97316" /> : (
                                <Text style={pvStyles.textContent}>{textContent ?? ''}</Text>
                            )}
                        </ScrollView>
                    ) : (
                        <View style={pvStyles.fallbackContainer}>
                            <Ionicons name="document-outline" size={64} color="#9CA3AF" />
                            <Text style={pvStyles.fallbackText}>Preview not available for this file type.</Text>
                            <TouchableOpacity style={pvStyles.openBtn} onPress={openExternal}>
                                <Text style={pvStyles.openBtnText}>Download / Open</Text>
                            </TouchableOpacity>
                        </View>
                    )}
                </View>
            </View>
        </Modal>
    );
}

type AttachmentDialogState =
    | { type: 'uploaded'; title: string; message: string }
    | { type: 'planning-actions'; doc: TaskDocument }
    | { type: 'delete'; doc: TaskDocument };

const pvStyles = StyleSheet.create({
    container: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 16, paddingTop: 52, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    closeBtn: { width: 36, height: 36, borderRadius: 18, backgroundColor: '#F3F4F6', alignItems: 'center', justifyContent: 'center' },
    externalBtn: { width: 36, height: 36, borderRadius: 18, alignItems: 'center', justifyContent: 'center' },
    title: { flex: 1, fontSize: 16, fontWeight: '700', color: '#111827', marginHorizontal: 12 },
    body: { flex: 1 },
    errorBanner: { flexDirection: 'row', alignItems: 'center', gap: 8, margin: 12, marginBottom: 0, padding: 10, borderRadius: 10, backgroundColor: '#FFF7ED' },
    errorText: { flex: 1, fontSize: 12, lineHeight: 17, color: '#78350F' },
    previewImage: { flex: 1, margin: 12, borderRadius: 12, backgroundColor: '#F3F4F6' },
    audioContainer: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 24 },
    audioCircle: { width: 120, height: 120, borderRadius: 60, backgroundColor: '#FFF7ED', alignItems: 'center', justifyContent: 'center', marginBottom: 24 },
    audioFilename: { fontSize: 16, fontWeight: '700', color: '#111827', textAlign: 'center', marginBottom: 4 },
    audioMeta: { fontSize: 13, color: '#9CA3AF', marginBottom: 24 },
    webPlayerWrap: { width: '100%', alignItems: 'center', paddingHorizontal: 24 },
    playBtn: { flexDirection: 'row', alignItems: 'center', gap: 8, backgroundColor: '#F97316', borderRadius: 30, paddingHorizontal: 32, paddingVertical: 14 },
    playBtnText: { fontSize: 16, fontWeight: '700', color: '#fff' },
    videoWrap: { flex: 1, padding: 12, justifyContent: 'center' },
    videoNative: { flex: 1, margin: 12, borderRadius: 12, backgroundColor: '#000' },
    textScroll: { flex: 1, backgroundColor: '#fff', margin: 12, borderRadius: 12, borderWidth: 1, borderColor: '#E5E7EB' },
    textContent: { fontFamily: Platform.OS === 'web' ? 'monospace' : 'Courier', fontSize: 13, color: '#374151', lineHeight: 20 },
    fallbackContainer: { flex: 1, alignItems: 'center', justifyContent: 'center', padding: 32 },
    fallbackText: { fontSize: 15, color: '#6B7280', textAlign: 'center', marginTop: 16, marginBottom: 24, lineHeight: 22 },
    openBtn: { backgroundColor: '#F97316', borderRadius: 12, paddingHorizontal: 24, paddingVertical: 12 },
    openBtnText: { fontSize: 15, fontWeight: '700', color: '#fff' },
});

export default function TaskDetailScreen() {
    const route = useRoute<any>();
    const navigation = useNavigation<any>();
    const { user } = useAuth();
    const initialTask: Task = route.params?.task;

    const [task, setTask] = useState<Task>(initialTask);
    const [documents, setDocuments] = useState<TaskDocument[]>([]);
    const [planningDocumentFromApi, setPlanningDocumentFromApi] = useState<TaskDocument | null>(null);
    const [notes, setNotes] = useState<TaskNote[]>([]);
    const [assignedDevices, setAssignedDevices] = useState<AssignedDevice[]>([]);
    const [faultyDevices, setFaultyDevices] = useState<FaultyDevice[]>([]);
    const [noteAuthorNames, setNoteAuthorNames] = useState<Record<string, string>>({});
    const [newNote, setNewNote] = useState('');
    const [editingNoteId, setEditingNoteId] = useState<string | null>(null);
    const [resolvedTechnicianId, setResolvedTechnicianId] = useState<string | null>(null);
    const [saving, setSaving] = useState(false);
    const [uploading, setUploading] = useState(false);
    const [deletingDocumentId, setDeletingDocumentId] = useState<string | null>(null);
    const [removingDeviceId, setRemovingDeviceId] = useState<string | null>(null);
    const [installingDeviceId, setInstallingDeviceId] = useState<string | null>(null);
    const [removingAllDevices, setRemovingAllDevices] = useState(false);
    const [loadingDocs, setLoadingDocs] = useState(true);
    const [loadingNotes, setLoadingNotes] = useState(true);
    const [loadingDevices, setLoadingDevices] = useState(true);
    const [loadingFaultyDevices, setLoadingFaultyDevices] = useState(true);
    const [clearingFaultyId, setClearingFaultyId] = useState<string | null>(null);
    const [refreshing, setRefreshing] = useState(false);
    const [visionRefreshNonce, setVisionRefreshNonce] = useState(0);
    const [previewDoc, setPreviewDoc] = useState<TaskDocument | null>(null);
    const [attachmentDialog, setAttachmentDialog] = useState<AttachmentDialogState | null>(null);
    const [isDeviceAssignOpen, setIsDeviceAssignOpen] = useState(false);
    const [isFaultyDialogOpen, setIsFaultyDialogOpen] = useState(false);
    const [faultyDetails, setFaultyDetails] = useState<FaultyDevice | null>(null);
    const [taskMaterials, setTaskMaterials] = useState<TaskMaterial[]>([]);
    const [loadingMaterials, setLoadingMaterials] = useState(true);
    const [isMaterialReserveOpen, setIsMaterialReserveOpen] = useState(false);
    const [isMaterialUnreserveOpen, setIsMaterialUnreserveOpen] = useState(false);
    const [materialAction, setMaterialAction] = useState<'unreserve-all' | 'confirm' | 'release' | null>(null);
    const [materialDetails, setMaterialDetails] = useState<{ focusMaterialId: string | null } | null>(null);
    const [acceptedActionDone, setAcceptedActionDone] = useState(initialTask?.status === 'accepted');
    const [evidenceModalVisible, setEvidenceModalVisible] = useState(false);
    const [showFaultyDeviceWarehouseReturn, setShowFaultyDeviceWarehouseReturn] = useState(false);
    const hydrateAttemptedRef = useRef(false);

    useEffect(() => {
        if (!initialTask?.id) return;
        hydrateAttemptedRef.current = false;
        setTask(initialTask);
        setDocuments([]);
        setPlanningDocumentFromApi(null);
        setNotes([]);
        setAssignedDevices([]);
        setFaultyDevices([]);
        setTaskMaterials([]);
        setNoteAuthorNames({});
        setNewNote('');
        setEditingNoteId(null);
        setPreviewDoc(null);
        setIsDeviceAssignOpen(false);
        setIsFaultyDialogOpen(false);
        setFaultyDetails(null);
        setAcceptedActionDone(initialTask.status === 'accepted');
        setLoadingDocs(true);
        setLoadingNotes(true);
        setLoadingDevices(true);
        setLoadingFaultyDevices(true);
    }, [initialTask?.id]);

    // Retry load when opened from a notification tap that failed the initial GET (transient errors / race with ingest).
    useEffect(() => {
        if (isMockMode() || hydrateAttemptedRef.current) return;
        if (!route.params?.hydrateTaskFromApi || !initialTask?.id) return;
        hydrateAttemptedRef.current = true;
        (async () => {
            try {
                const full = await taskService.getTaskById(initialTask.id);
                setTask(full);
            } catch {
                Alert.alert(
                    'Task unavailable',
                    'The server could not load this task. The push may be stale, the task may not exist, or it may not be assigned to you.',
                );
            }
        })();
    }, [initialTask?.id, route.params?.hydrateTaskFromApi]);

    // Audio recording state
    const [isRecording, setIsRecording] = useState(false);
    const [recordingDuration, setRecordingDuration] = useState(0);
    const recordingRef = useRef<Audio.Recording | null>(null);
    const timerRef = useRef<ReturnType<typeof setInterval> | null>(null);

    const loadPlanningDocument = useCallback(async (): Promise<TaskDocument | null> => {
        if (isMockMode()) return null;
        try {
            const planningDoc = await taskService.getPlanningDocumentForTask(task);
            setPlanningDocumentFromApi(planningDoc);
            return planningDoc;
        } catch {
            return null;
        }
    }, [task]);

    const loadDocuments = useCallback(async () => {
        if (!isMockMode()) {
            try {
                const [docs, planningDoc] = await Promise.all([
                    taskService.getDocuments(task.id),
                    loadPlanningDocument(),
                ]);
                setDocuments(docs);
                setPlanningDocumentFromApi(planningDoc);
            }
            catch { /* offline — no docs available */ }
        }
        setLoadingDocs(false);
    }, [loadPlanningDocument, task.id]);

    const loadNotes = useCallback(async () => {
        if (!isMockMode()) {
            try { const n = await taskService.getNotes(task.id); setNotes(n); }
            catch { /* offline */ }
        }
        setLoadingNotes(false);
    }, [task.id]);

    const loadDevices = useCallback(async () => {
        if (!isMockMode()) {
            try { const devices = await taskService.getTaskDevices(task.id); setAssignedDevices(devices); }
            catch { /* offline — keep current list */ }
        }
        setLoadingDevices(false);
    }, [task.id]);

    const hasFaultyDevicePane = task.detailPanes?.includes('faulty-device') ?? false;
    const loadFaultyDevices = useCallback(async () => {
        if (!hasFaultyDevicePane) {
            setFaultyDevices([]);
            setLoadingFaultyDevices(false);
            return;
        }
        if (!isMockMode()) {
            try { const devices = await taskService.getFaultyDevices(task.id); setFaultyDevices(devices); }
            catch { /* offline — keep current list */ }
        }
        setLoadingFaultyDevices(false);
    }, [task.id, hasFaultyDevicePane]);

    const hasReserveMaterialPane = task.detailPanes?.includes('reserve-material') ?? false;
    const loadMaterials = useCallback(async () => {
        if (!hasReserveMaterialPane) {
            setTaskMaterials([]);
            setLoadingMaterials(false);
            return;
        }
        if (!isMockMode()) {
            try { const materials = await taskService.getTaskMaterials(task.id); setTaskMaterials(materials); }
            catch { /* offline — keep current list */ }
        }
        setLoadingMaterials(false);
    }, [task.id, hasReserveMaterialPane]);

    useEffect(() => {
        loadDocuments();
        loadNotes();
        loadDevices();
        loadFaultyDevices();
        loadMaterials();
    }, [loadDocuments, loadNotes, loadDevices, loadFaultyDevices, loadMaterials]);

    const runMaterialAction = useCallback(
        async (action: 'unreserve-all' | 'confirm' | 'release') => {
            setMaterialAction(action);
            try {
                const updated = action === 'unreserve-all'
                    ? await taskService.unreserveAllTaskMaterials(task.id)
                    : action === 'confirm'
                        ? await taskService.confirmTaskMaterials(task.id)
                        : await taskService.releaseTaskMaterials(task.id);
                setTaskMaterials(updated);
            } catch (e) {
                const verb = action === 'unreserve-all' ? 'unreserve' : action;
                Alert.alert('Error', materialErrorMessage(e, `Failed to ${verb} materials.`));
            } finally {
                setMaterialAction(null);
            }
        },
        [task.id],
    );

    const handleMaterialAction = (action: 'unreserve-all' | 'confirm' | 'release') => {
        if (action === 'unreserve-all') {
            Alert.alert(
                'Unreserve All',
                'Return all reserved (unconfirmed) materials for this task to inventory?',
                [
                    { text: 'Cancel', style: 'cancel' },
                    { text: 'Unreserve All', style: 'destructive', onPress: () => void runMaterialAction(action) },
                ],
            );
            return;
        }
        void runMaterialAction(action);
    };

    useFocusEffect(
        useCallback(() => {
            void loadPlanningDocument();
        }, [loadPlanningDocument])
    );

    useEffect(() => {
        const subscription = AppState.addEventListener('change', (state) => {
            if (state === 'active') {
                void loadPlanningDocument();
            }
        });

        return () => subscription.remove();
    }, [loadPlanningDocument]);

    useEffect(() => {
        if (isMockMode() || planningDocumentFromApi || !task.id) return;
        let cancelled = false;
        void loadPlanningDocument();
        const interval = setInterval(async () => {
            const planningDoc = await loadPlanningDocument();
            if (!cancelled && planningDoc) {
                setPlanningDocumentFromApi(planningDoc);
            }
        }, 30000);

        return () => {
            cancelled = true;
            clearInterval(interval);
        };
    }, [loadPlanningDocument, planningDocumentFromApi, task.id]);

    const refreshTaskAttachments = useCallback(async () => {
        setRefreshing(true);
        setLoadingDocs(true);
        setLoadingNotes(true);
        setLoadingDevices(true);
        setLoadingFaultyDevices(true);
        setLoadingMaterials(true);
        await Promise.all([loadDocuments(), loadNotes(), loadDevices(), loadFaultyDevices(), loadMaterials()]);
        setVisionRefreshNonce((n) => n + 1);
        setRefreshing(false);
    }, [loadDocuments, loadNotes, loadDevices, loadFaultyDevices, loadMaterials]);

    useEffect(() => {
        let mounted = true;
        const ids = Array.from(new Set(
            notes
                .map((note) => note.createdBy)
                .filter((value): value is string => !!value && value.length > 12 && !value.includes(' ')),
        )).filter((id) => !noteAuthorNames[id]);

        if (ids.length === 0) return;

        (async () => {
            const entries = await Promise.all(ids.map(async (id) => {
                if (id === user?.id) return [id, user.name] as const;
                try {
                    const found = await userRepository.getUserById(id);
                    return [id, found?.name || id] as const;
                } catch {
                    return [id, id] as const;
                }
            }));

            if (mounted) {
                setNoteAuthorNames((prev) => ({ ...prev, ...Object.fromEntries(entries) }));
            }
        })();

        return () => { mounted = false; };
    }, [noteAuthorNames, notes, user?.id, user?.name]);

    useEffect(() => {
        const orderId = task?.orderId;
        if (!orderId || isMockMode()) {
            setShowFaultyDeviceWarehouseReturn(false);
            return;
        }
        let mounted = true;
        const isFiberEquipmentReplacement = (process: any) => {
            const processId = process?.process_id ?? process?.processId;
            return String(processId || '').toLowerCase() === 'fiber_equipment_replacement';
        };
        (async () => {
            try {
                const orderResp = await orderApiClient.get<any>(`/orders/${encodeURIComponent(orderId)}`);
                const linkedIds: string[] = Array.isArray(orderResp.data?.processes) ? orderResp.data.processes : [];
                let matches = false;
                if (linkedIds.length > 0) {
                    const instances = await Promise.all(
                        linkedIds.map((id) =>
                            processApiClient
                                .get<any>(`/process-instances/${encodeURIComponent(id)}`)
                                .then((resp) => resp.data)
                                .catch(() => null),
                        ),
                    );
                    matches = instances.some(isFiberEquipmentReplacement);
                } else {
                    const resp = await processApiClient.get<any[]>(
                        `/orders/${encodeURIComponent(orderId)}/process-instances`,
                    );
                    const linked = Array.isArray(resp.data) ? resp.data : [];
                    matches = linked.some(isFiberEquipmentReplacement);
                }
                if (mounted) setShowFaultyDeviceWarehouseReturn(matches);
            } catch {
                if (mounted) setShowFaultyDeviceWarehouseReturn(false);
            }
        })();
        return () => { mounted = false; };
    }, [task?.orderId]);

    useEffect(() => {
        let mounted = true;
        resolveTechnicianTaskId(user)
            .then((id) => { if (mounted) setResolvedTechnicianId(id); })
            .catch(() => { if (mounted) setResolvedTechnicianId(user?.id ?? null); });
        return () => { mounted = false; };
    }, [user]);

    // ─── Status Updates ─────────────────────────────────────────────────
    const updateStatus = async (status: TaskStatus, options?: { acceptAction?: boolean }) => {
        if (status === 'completed') {
            setEvidenceModalVisible(true);
            return;
        }
        setSaving(true);
        try {
            let nextStatus: TaskStatus = status;
            let nextTechnicianId = task.technicianId;
            if (!isMockMode()) {
                const updated = await taskService.updateTaskStatus(task.id, status, newNote || undefined);
                nextStatus = updated.status;
                nextTechnicianId = updated.technicianId;
            }
            setTask((prev) => ({ ...prev, status: nextStatus, technicianId: nextTechnicianId }));
            if (options?.acceptAction) {
                setAcceptedActionDone(true);
            } else if (
                nextStatus === 'traveling'
                || nextStatus === 'arrived'
                || nextStatus === 'in_progress'
                || nextStatus === 'on_hold'
            ) {
                setAcceptedActionDone(true);
            } else if (status === 'rejected' || nextStatus === 'unassigned') {
                setAcceptedActionDone(false);
            }
            const message =
                status === 'rejected' && nextStatus === 'assigned'
                    ? 'Task rejected and reassigned to another technician'
                    : status === 'rejected' && nextStatus === 'unassigned'
                        ? 'Task rejected — waiting for dispatcher reassignment'
                        : `Task marked as ${formatTaskStatus(nextStatus)}`;
            Alert.alert('Updated', message);
        } catch {
            Alert.alert('Update failed', 'Could not update task status in wfmServices.');
        } finally {
            setSaving(false);
        }
    };

    const promptGatewayDecision = (
        title: string,
        message: string,
        yesLabel: string,
        noLabel: string,
    ): Promise<boolean> =>
        new Promise((resolve) => {
            Alert.alert(title, message, [
                { text: noLabel, style: 'cancel', onPress: () => resolve(false) },
                { text: yesLabel, onPress: () => resolve(true) },
            ]);
        });

    const promptDiagnosisOutcome = (): Promise<'repair' | 'replace' | 'escalate'> =>
        new Promise((resolve) => {
            Alert.alert(
                'Diagnosis outcome',
                'Can this be repaired on site, needs a spare swap, or should it escalate to L2/NOC?',
                [
                    { text: 'Replace', onPress: () => resolve('replace') },
                    { text: 'Escalate L2', onPress: () => resolve('escalate') },
                    { text: 'Repair', onPress: () => resolve('repair') },
                ],
            );
        });

    const resolveEquipmentFaultGatewayVars = async (
        taskTitle: string,
    ): Promise<Record<string, boolean>> => {
        const title = (taskTitle || '').toLowerCase();
        if (title.includes('fault diagnosis')) {
            const outcome = await promptDiagnosisOutcome();
            return {
                repairPossible: outcome === 'repair',
                escalateToL2: outcome === 'escalate',
            };
        }
        if (title.includes('test after repair')) {
            const restored = await promptGatewayDecision(
                'Service restored?',
                'Did repair restore service? If not, continue to replacement.',
                'Yes — restored',
                'No — replace',
            );
            return { serviceRestored: restored };
        }
        return {};
    };

    const submitEvidenceAndComplete = async (evidence: EvidenceFormValue) => {
        setSaving(true);
        try {
            const gatewayVars = await resolveEquipmentFaultGatewayVars(task.title);
            const outputData: Record<string, unknown> = {
                ...gatewayVars,
                evidence: {
                    photos: [],
                    installed_serials: evidence.installedSerials,
                    materials_used: evidence.materialsUsed.map((m) => ({
                        part_number: m.partNumber,
                        quantity: m.quantity,
                        unit: m.unit,
                    })),
                    test_results: evidence.testResults.map((t) => ({
                        name: t.name,
                        value: t.value,
                        passed: t.passed,
                    })),
                    customer_acknowledgement: {
                        name: evidence.customerAcknowledgement.name,
                        signed_at: evidence.customerAcknowledgement.signedAt,
                    },
                    ...(evidence.faultyDeviceReturnedToWarehouse !== undefined
                        ? { faulty_device_returned_to_warehouse: evidence.faultyDeviceReturnedToWarehouse }
                        : {}),
                },
            };
            if (!isMockMode()) {
                try {
                    const evaluation = await visionService.evaluateTask(task.id);
                    if (evaluation && evaluation.canComplete === false) {
                        const failedSlots = (evaluation.slots ?? [])
                            .filter((slot) => !slot.pass || !slot.complete)
                            .map((slot) => `${slot.label} (${slot.uploadedPhotos}/${slot.minPhotos})`)
                            .join('\n');
                        Alert.alert(
                            'Photo validation required',
                            failedSlots
                                ? `Complete required photos before finishing:\n\n${failedSlots}`
                                : evaluation.message || 'Photo audit did not pass',
                        );
                        return;
                    }
                } catch {
                    // Server completeTask enforces audit when enabled.
                }
                await taskService.completeTask(task.id, outputData, newNote || undefined);
            }
            setTask((prev) => ({ ...prev, status: 'completed' }));
            setAcceptedActionDone(false);
            setEvidenceModalVisible(false);
            Alert.alert('Updated', 'Task completed with evidence');
        } catch (err: any) {
            const detail =
                err?.response?.data?.detail
                || err?.response?.data?.title
                || 'Could not complete task. Check required evidence fields.';
            Alert.alert('Completion failed', String(detail));
        } finally {
            setSaving(false);
        }
    };

    // ─── Self-Assign ────────────────────────────────────────────────────
    const handleSelfAssign = async () => {
        if (!user) return;
        setSaving(true);
        try {
            if (!isMockMode()) {
                await taskService.assignTask(task.id, user.id, {
                    taskTitle: task.title,
                    message: `${user.name} self-assigned task: ${task.title}`,
                });
                // in_app + push for task_assigned are sent by process_service after persist.
            }
            setTask((prev) => ({ ...prev, status: 'assigned', technicianId: user.id, technicianName: user.name }));
            Alert.alert('Assigned', 'Task assigned to you. Manager has been notified.');
        } catch {
            Alert.alert('Assignment failed', 'Could not assign task via wfmServices.');
        } finally {
            setSaving(false);
        }
    };

    // ─── Add / Edit / Delete Comment ────────────────────────────────────
    const handleAddNote = async () => {
        if (!newNote.trim()) return;
        if (isMockMode()) {
            if (editingNoteId) {
                setNotes((prev) => prev.map((note) => note.id === editingNoteId ? { ...note, text: newNote.trim(), updatedAt: new Date().toISOString() } : note));
                setEditingNoteId(null);
            } else {
                setNotes((prev) => [...prev, { id: `mock_note_${Date.now()}`, text: newNote.trim(), createdBy: user?.name ?? 'You', createdAt: new Date().toISOString() }]);
            }
            setNewNote('');
            return;
        }
        try {
            if (editingNoteId) {
                await taskService.updateNote(task.id, editingNoteId, newNote.trim());
                await loadNotes();
                setEditingNoteId(null);
            } else {
                await taskService.addNote(task.id, newNote.trim());
                await loadNotes();
            }
            setNewNote('');
        } catch {
            Alert.alert('Comment failed', 'Could not save comment via wfmServices.');
        }
    };

    const handleEditNote = (note: TaskNote) => {
        if (!isPersistedNoteId(note.id)) {
            return Alert.alert(
                'Edit unavailable',
                'This comment cannot be edited. Pull down to refresh the task and try again.',
            );
        }
        setEditingNoteId(note.id);
        setNewNote(note.text);
    };

    const handleCancelEdit = () => {
        setEditingNoteId(null);
        setNewNote('');
    };

    const handleDeleteNote = (note: TaskNote) => {
        if (!isPersistedNoteId(note.id)) {
            return Alert.alert(
                'Delete unavailable',
                'This comment cannot be deleted. Pull down to refresh the task and try again.',
            );
        }
        Alert.alert('Delete comment', 'Delete this comment?', [
            { text: 'Cancel', style: 'cancel' },
            {
                text: 'Delete',
                style: 'destructive',
                onPress: async () => {
                    if (isMockMode()) {
                        setNotes((prev) => prev.filter((item) => item.id !== note.id));
                        if (editingNoteId === note.id) handleCancelEdit();
                        return;
                    }
                    try {
                        await taskService.deleteNote(task.id, note.id!);
                        await loadNotes();
                        if (editingNoteId === note.id) handleCancelEdit();
                    } catch {
                        Alert.alert('Delete failed', 'Could not delete comment via wfmServices.');
                    }
                },
            },
        ]);
    };

    const handleCheckRouteOnMap = () => {
        if (!task.location?.latitude || !task.location?.longitude) {
            Alert.alert('Route unavailable', 'This task does not have map coordinates yet.');
            return;
        }
        const params = { routeTaskId: task.id, routeTask: task, routeRequestId: Date.now() };
        const parent = navigation.getParent?.();
        if (parent) {
            parent.navigate('Map', params);
        } else {
            navigation.navigate('Map', params);
        }
    };

    // ─── Document Upload ────────────────────────────────────────────────
    const uploadFile = async (uri: string, name: string, docType: string, mimeType?: string) => {
        if (isMockMode()) {
            const mockDoc: TaskDocument = { id: `mock_${Date.now()}`, taskId: task.id, filename: name, documentType: docType, storagePath: uri, fileSize: 0, uploadedBy: user?.name ?? 'You', createdAt: new Date().toISOString() };
            setDocuments((prev) => [...prev, mockDoc]);
            setAttachmentDialog({ type: 'uploaded', title: 'Uploaded', message: `${name} saved locally.` });
            return;
        }
        setUploading(true);
        try {
            const doc = await taskService.uploadDocument(task.id, uri, name, docType, mimeType);
            setDocuments((prev) => [...prev, doc]);
            setAttachmentDialog({ type: 'uploaded', title: 'Uploaded', message: `${name} uploaded successfully.` });
        } catch (err: any) {
            console.warn('Upload error:', err?.response?.data ?? err?.message ?? err);
            const status = err?.response?.status;
            const detail = err?.response?.data?.detail ?? err?.response?.data?.message ?? err?.message;
            const detailText = typeof detail === 'string' ? detail.trim() : '';
            // Backends without an explicit multipart limit report an oversized upload as a generic 500.
            const tooLarge = status === 413 || detailText === 'An unexpected error occurred';
            const message = docType === 'photo' && tooLarge
                ? PHOTO_SIZE_EXCEEDED_MESSAGE
                : detailText
                ? detail
                : 'Could not upload file. Check that WFMBackend is running and EXPO_PUBLIC_WFM_BACKEND_URL points to it.';
            Alert.alert('Upload failed', message);
        } finally {
            setUploading(false);
        }
    };

    const handleCameraPhoto = async () => {
        try {
            if (Platform.OS !== 'web') {
                const { granted } = await ImagePicker.requestCameraPermissionsAsync();
                if (!granted) return Alert.alert('Permission required', 'Camera access is needed.');
            }
            const result = await ImagePicker.launchCameraAsync({
                mediaTypes: ['images'],
                quality: 0.7,
            });
            if (!result.canceled && result.assets[0]) {
                const asset = result.assets[0];
                if (!validatePhotoSize(asset)) return;
                const ext = asset.mimeType?.split('/')[1] || 'jpg';
                await uploadFile(asset.uri, `photo_${Date.now()}.${ext}`, 'photo', asset.mimeType);
            }
        } catch (err) {
            console.warn('Camera picker error:', err);
            if (Platform.OS === 'web') {
                const result = await ImagePicker.launchImageLibraryAsync({
                    mediaTypes: ['images'],
                    quality: 0.7,
                });
                if (!result.canceled && result.assets[0]) {
                    const asset = result.assets[0];
                    if (!validatePhotoSize(asset)) return;
                    const ext = asset.mimeType?.split('/')[1] || 'jpg';
                    await uploadFile(asset.uri, `photo_${Date.now()}.${ext}`, 'photo', asset.mimeType);
                }
            } else {
                Alert.alert('Error', 'Failed to open camera.');
            }
        }
    };

    const handlePickMedia = async () => {
        try {
            if (Platform.OS !== 'web') {
                const { granted } = await ImagePicker.requestMediaLibraryPermissionsAsync();
                if (!granted) return Alert.alert('Permission required', 'Media library access needed.');
            }
            const result = await ImagePicker.launchImageLibraryAsync({
                mediaTypes: ['images', 'videos'],
                quality: 0.7,
            });
            if (!result.canceled && result.assets[0]) {
                const asset = result.assets[0];
                const type = asset.type === 'video' ? 'video' : 'photo';
                if (type === 'photo' && !validatePhotoSize(asset)) return;
                const ext = asset.mimeType?.split('/')[1] || (type === 'video' ? 'mp4' : 'jpg');
                await uploadFile(asset.uri, `media_${Date.now()}.${ext}`, type, asset.mimeType);
            }
        } catch (err) {
            console.warn('Media picker error:', err);
            Alert.alert('Error', 'Failed to open gallery.');
        }
    };

    const handlePickDocument = async () => {
        const result = await DocumentPicker.getDocumentAsync({ type: '*/*', copyToCacheDirectory: true });
        if (!result.canceled && result.assets[0]) {
            const asset = result.assets[0];
            await uploadFile(asset.uri, asset.name, 'document', asset.mimeType);
        }
    };

    const handleClearFaultyDevice = (device: FaultyDevice) => {
        Alert.alert(
            'Clear fault',
            `Remove ${device.name} and return it to ASSIGNED?`,
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: 'Remove',
                    style: 'destructive',
                    onPress: async () => {
                        setClearingFaultyId(device.id);
                        try {
                            if (!isMockMode()) {
                                const remaining = await taskService.clearDeviceFault(task.id, device.id);
                                setFaultyDevices(remaining);
                            } else {
                                setFaultyDevices((prev) => prev.filter((d) => d.id !== device.id));
                            }
                        } catch (e: any) {
                            const message = e?.response?.data?.detail || 'Failed to clear the fault.';
                            Alert.alert('Error', String(message));
                        } finally {
                            setClearingFaultyId(null);
                        }
                    },
                },
            ],
        );
    };

    // ─── Inventory Devices ──────────────────────────────────────────────
    const handleDevicesAssigned = (devices: AssignedDevice[]) => {
        if (devices.length === 0) return;
        setAssignedDevices((prev) => {
            const byId = new Map(prev.map((d) => [d.id, d]));
            for (const d of devices) byId.set(d.id, d);
            return Array.from(byId.values());
        });
        const count = devices.length;
        Alert.alert(
            count === 1 ? 'Device assigned' : 'Devices assigned',
            `${count} device${count === 1 ? '' : 's'} assigned to this task.`,
        );
        void loadDevices();
    };

    const handleRemoveDevice = (device: AssignedDevice) => {
        Alert.alert('Unassign device', `Remove ${device.name} from this task?`, [
            { text: 'Cancel', style: 'cancel' },
            {
                text: 'Unassign',
                style: 'destructive',
                onPress: async () => {
                    setRemovingDeviceId(device.id);
                    try {
                        if (!isMockMode()) {
                            await taskService.unassignTaskDevice(task.id, device.id);
                        }
                        setAssignedDevices((prev) => prev.filter((d) => d.id !== device.id));
                    } catch {
                        Alert.alert('Error', 'Failed to remove device.');
                    } finally {
                        setRemovingDeviceId(null);
                    }
                },
            },
        ]);
    };

    const isDeviceInstalled = (device: AssignedDevice) =>
        (device.resourceStatus || '').toLowerCase() === 'installed';
    const hasInstalledDevice = assignedDevices.some(isDeviceInstalled);

    const handleInstallDevice = (device: AssignedDevice) => {
        Alert.alert(
            'Install device',
            `Is this device ${device.name} installed? Proceed to confirm.`,
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: 'Proceed',
                    onPress: async () => {
                        setInstallingDeviceId(device.id);
                        try {
                            if (!isMockMode()) {
                                const updated = await taskService.installTaskDevice(task.id, device.id);
                                setAssignedDevices((prev) =>
                                    prev.map((d) =>
                                        d.id === device.id
                                            ? {
                                                ...d,
                                                ...updated,
                                                resourceStatus: updated.resourceStatus || 'Installed',
                                            }
                                            : d,
                                    ),
                                );
                            } else {
                                setAssignedDevices((prev) =>
                                    prev.map((d) =>
                                        d.id === device.id
                                            ? { ...d, resourceStatus: 'Installed' }
                                            : d,
                                    ),
                                );
                            }
                        } catch {
                            Alert.alert('Error', 'Failed to install device.');
                        } finally {
                            setInstallingDeviceId(null);
                        }
                    },
                },
            ],
        );
    };

    const handleUninstallDevice = (device: AssignedDevice) => {
        Alert.alert(
            'Uninstall device',
            `Is this device ${device.name} uninstalled? Proceed to confirm.`,
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: 'Proceed',
                    onPress: async () => {
                        setInstallingDeviceId(device.id);
                        try {
                            if (!isMockMode()) {
                                const updated = await taskService.uninstallTaskDevice(task.id, device.id);
                                setAssignedDevices((prev) =>
                                    prev.map((d) =>
                                        d.id === device.id
                                            ? {
                                                ...d,
                                                ...updated,
                                                resourceStatus: updated.resourceStatus || 'Reserved',
                                            }
                                            : d,
                                    ),
                                );
                            } else {
                                setAssignedDevices((prev) =>
                                    prev.map((d) =>
                                        d.id === device.id
                                            ? { ...d, resourceStatus: 'Reserved' }
                                            : d,
                                    ),
                                );
                            }
                        } catch {
                            Alert.alert('Error', 'Failed to uninstall device.');
                        } finally {
                            setInstallingDeviceId(null);
                        }
                    },
                },
            ],
        );
    };

    const handleRemoveAllDevices = () => {
        if (assignedDevices.length === 0) return;
        Alert.alert('Remove all devices', 'Unassign all inventory devices from this task?', [
            { text: 'Cancel', style: 'cancel' },
            {
                text: 'Remove All',
                style: 'destructive',
                onPress: async () => {
                    setRemovingAllDevices(true);
                    try {
                        if (!isMockMode()) {
                            await taskService.unassignAllTaskDevices(task.id);
                        }
                        setAssignedDevices([]);
                    } catch {
                        Alert.alert('Error', 'Failed to remove devices.');
                    } finally {
                        setRemovingAllDevices(false);
                    }
                },
            },
        ]);
    };

    // ─── Document Delete ────────────────────────────────────────────────
    const handleDeleteDocument = (doc: TaskDocument) => {
        setAttachmentDialog({ type: 'delete', doc });
    };

    const confirmDeleteDocument = async (doc: TaskDocument) => {
        setDeletingDocumentId(doc.id);
        try {
            if (!isMockMode()) {
                await taskService.deleteDocument(doc.id);
            }
            setDocuments((prev) => prev.filter((d) => d.id !== doc.id));
            setAttachmentDialog(null);
        } catch {
            Alert.alert('Error', 'Failed to delete document.');
        } finally {
            setDeletingDocumentId(null);
        }
    };

    // ─── Document Download ──────────────────────────────────────────────
    const handleDownloadDocument = (doc: TaskDocument) => {
        const url = doc.url ?? doc.storagePath;
        if (url) {
            Linking.openURL(url).catch(() => Alert.alert('Error', 'Cannot open document URL.'));
        } else {
            Alert.alert('Unavailable', 'Document download URL not available.');
        }
    };

    const deleteQuietly = async (fileUri: string) => {
        await FileSystem.deleteAsync(fileUri, { idempotent: true }).catch(() => { });
    };

    const assertValidPdf = async (fileUri: string, status?: number) => {
        if (typeof status === 'number' && (status < 200 || status >= 300)) {
            await deleteQuietly(fileUri);
            throw new Error(`Download failed (HTTP ${status}).`);
        }

        const info = await FileSystem.getInfoAsync(fileUri);
        if (!info.exists || (typeof info.size === 'number' && info.size < 5)) {
            await deleteQuietly(fileUri);
            throw new Error('Downloaded planning document is empty.');
        }

        const header = await FileSystem.readAsStringAsync(fileUri, {
            encoding: FileSystem.EncodingType.Base64,
            position: 0,
            length: 5,
        });
        if (!header.startsWith('JVBERi0')) {
            await deleteQuietly(fileUri);
            throw new Error('Downloaded file is not a valid PDF. Please sign in again and try.');
        }
    };

    const downloadDocumentToInternalStorage = async (doc: TaskDocument): Promise<string> => {
        const url = doc.url ?? doc.storagePath;
        if (!url) {
            throw new Error('Document download URL not available.');
        }
        if (!FileSystem.documentDirectory) {
            throw new Error('Internal storage is not available.');
        }

        const safeFilename = doc.filename.replace(/[\\/:*?"<>|]/g, '_');
        const targetUri = `${FileSystem.documentDirectory}${safeFilename}`;
        const token = await tokenStorage.get();
        const headers: Record<string, string> = { ...NGROK_HEADERS, Accept: 'application/pdf' };
        if (token) headers.Authorization = `Bearer ${token}`;

        const result = await FileSystem.downloadAsync(url, targetUri, { headers });
        await assertValidPdf(result.uri, result.status);
        return result.uri;
    };

    const savePlanningDocumentToDevice = async (doc: TaskDocument): Promise<string> => {
        const fileUri = await downloadDocumentToInternalStorage(doc);
        if (Platform.OS !== 'android') return fileUri;

        const downloadFolderUri = FileSystem.StorageAccessFramework.getUriForDirectoryInRoot('Download');
        const permissions = await FileSystem.StorageAccessFramework.requestDirectoryPermissionsAsync(downloadFolderUri);
        if (!permissions.granted) {
            throw new Error('Folder permission was cancelled.');
        }

        const base64 = await FileSystem.readAsStringAsync(fileUri, {
            encoding: FileSystem.EncodingType.Base64,
        });
        const targetUri = await FileSystem.StorageAccessFramework.createFileAsync(
            permissions.directoryUri,
            doc.filename,
            'application/pdf',
        );
        await FileSystem.StorageAccessFramework.writeAsStringAsync(targetUri, base64, {
            encoding: FileSystem.EncodingType.Base64,
        });
        return targetUri;
    };

    const handlePlanningDocumentView = async (doc: TaskDocument) => {
        try {
            setAttachmentDialog(null);
            const fileUri = await downloadDocumentToInternalStorage(doc);
            if (Platform.OS === 'android') {
                const contentUri = await FileSystem.getContentUriAsync(fileUri);
                await IntentLauncher.startActivityAsync('android.intent.action.VIEW', {
                    data: contentUri,
                    flags: 1,
                    type: 'application/pdf',
                });
            } else {
                await Linking.openURL(fileUri);
            }
        } catch (err: any) {
            Alert.alert('View failed', err?.message ?? 'Could not open planning document.');
        }
    };

    const handlePlanningDocumentDownload = async (doc: TaskDocument) => {
        try {
            setAttachmentDialog(null);
            await savePlanningDocumentToDevice(doc);
            Alert.alert('Downloaded', `${doc.filename} saved to the selected folder.`);
        } catch (err: any) {
            Alert.alert('Download failed', err?.message ?? 'Could not download planning document.');
        }
    };

    // ─── Audio Recording ────────────────────────────────────────────────
    const mediaRecorderRef = useRef<any>(null);
    const audioChunksRef = useRef<Blob[]>([]);

    const startRecording = async () => {
        if (Platform.OS === 'web') {
            try {
                const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
                const mr = new MediaRecorder(stream);
                audioChunksRef.current = [];
                mr.ondataavailable = (e: any) => { if (e.data.size > 0) audioChunksRef.current.push(e.data); };
                mr.start();
                mediaRecorderRef.current = mr;
                setIsRecording(true);
                setRecordingDuration(0);
                timerRef.current = setInterval(() => setRecordingDuration((d) => d + 1), 1000);
            } catch {
                const result = await DocumentPicker.getDocumentAsync({ type: ['audio/*'] });
                if (!result.canceled && result.assets[0]) {
                    await uploadFile(result.assets[0].uri, result.assets[0].name, 'audio', result.assets[0].mimeType);
                }
            }
            return;
        }
        try {
            const { granted } = await Audio.requestPermissionsAsync();
            if (!granted) return Alert.alert('Permission required', 'Microphone access needed.');
            await Audio.setAudioModeAsync({ allowsRecordingIOS: true, playsInSilentModeIOS: true });
            const { recording } = await Audio.Recording.createAsync(Audio.RecordingOptionsPresets.HIGH_QUALITY);
            recordingRef.current = recording;
            setIsRecording(true);
            setRecordingDuration(0);
            timerRef.current = setInterval(() => setRecordingDuration((d) => d + 1), 1000);
        } catch {
            Alert.alert('Error', 'Failed to start recording.');
        }
    };

    const stopRecording = async () => {
        if (timerRef.current) { clearInterval(timerRef.current); timerRef.current = null; }
        setIsRecording(false);

        if (Platform.OS === 'web') {
            const mr = mediaRecorderRef.current as MediaRecorder | null;
            if (!mr) return;
            return new Promise<void>((resolve) => {
                mr.onstop = async () => {
                    const blob = new Blob(audioChunksRef.current, { type: mr.mimeType || 'audio/webm' });
                    const ext = (mr.mimeType || 'audio/webm').includes('webm') ? 'webm' : 'ogg';
                    const url = URL.createObjectURL(blob);
                    await uploadFile(url, `audio_${Date.now()}.${ext}`, 'audio', mr.mimeType || 'audio/webm');
                    mr.stream.getTracks().forEach((t) => t.stop());
                    mediaRecorderRef.current = null;
                    resolve();
                };
                mr.stop();
            });
        }

        if (!recordingRef.current) return;
        try {
            await recordingRef.current.stopAndUnloadAsync();
            await Audio.setAudioModeAsync({ allowsRecordingIOS: false });
            const uri = recordingRef.current.getURI();
            recordingRef.current = null;
            if (uri) await uploadFile(uri, `audio_${Date.now()}.m4a`, 'audio', 'audio/mp4');
        } catch {
            Alert.alert('Error', 'Failed to save recording.');
        }
    };

    const formatDuration = (secs: number) => {
        const m = Math.floor(secs / 60).toString().padStart(2, '0');
        const s = (secs % 60).toString().padStart(2, '0');
        return `${m}:${s}`;
    };

    const isCompleted = task.status === 'completed';
    const showInventoryDevices = task.detailPanes?.includes('inventory-device') ?? false;
    const showFaultyDevices = hasFaultyDevicePane;
    const showReserveMaterials = hasReserveMaterialPane;
    const reservedMaterialQty = taskMaterials.reduce((sum, m) => sum + m.reservedQuantity, 0);
    const confirmedMaterialQty = taskMaterials.reduce((sum, m) => sum + m.confirmedQuantity, 0);
    const materialOpsDisabled = isCompleted || materialAction !== null;
    const isDelayed = isDelayedTask(task);
    const technicianLabel = task.technicianName
        ?? (task.technicianId && (task.technicianId === user?.id || task.technicianId === resolvedTechnicianId)
            ? (user?.name ?? 'Assigned to you')
            : task.technicianId ? 'Assigned' : 'Unassigned');
    const planningDocument = planningDocumentFromApi;
    const infoRows = [
        { icon: 'pricetag-outline', label: 'Status', value: formatTaskStatus(task.status, isDelayed) },
        { icon: 'flash-outline', label: 'Priority', value: task.priority },
        { icon: 'calendar-outline', label: 'Start', value: task.scheduledStart ? new Date(task.scheduledStart).toLocaleString() : 'TBD' },
        { icon: 'time-outline', label: 'Duration', value: task.estimatedDurationMinutes ? `${task.estimatedDurationMinutes} min` : '—' },
        { icon: 'location-outline', label: 'Address', value: task.location?.address ?? '—' },
        { icon: 'build-outline', label: 'Skills', value: (task.requiredSkills ?? []).join(', ') || '—' },
        { icon: 'person-outline', label: 'Technician', value: technicianLabel },
        {
            icon: 'document-text-outline',
            label: 'Planning Document',
            value: planningDocument ? planningDocument.filename : 'Not Available',
            document: planningDocument ?? undefined,
            isPlanningDocument: true,
        },
    ];
    const photoValidationUi = photoValidationUiFor(task.taskDefinitionId);

    return (
        <View style={styles.screen}>
            <View style={styles.header}>
                <TouchableOpacity onPress={() => navigation.goBack()} style={styles.backBtn}>
                    <Ionicons name="arrow-back" size={22} color="#111827" />
                </TouchableOpacity>
                <Text style={styles.headerTitle} numberOfLines={1}>{task.title}</Text>
            </View>

            <ScrollView
                contentContainerStyle={styles.content}
                refreshControl={
                    <RefreshControl
                        refreshing={refreshing}
                        onRefresh={refreshTaskAttachments}
                        tintColor="#F97316"
                    />
                }
            >
                {/* Self-assign for unassigned tasks */}
                {task.status === 'unassigned' ? (
                    <TouchableOpacity style={styles.selfAssignBtn} onPress={handleSelfAssign} disabled={saving}>
                        <Ionicons name="hand-left-outline" size={18} color="#fff" />
                        <Text style={styles.selfAssignText}>Pull Task — Assign to Me</Text>
                    </TouchableOpacity>
                ) : null}

                {/* Info Grid */}
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>Task Details</Text>
                    {infoRows.map((row) => {
                        const rowContent = (
                            <>
                                <Ionicons name={row.icon as any} size={16} color="#F97316" style={{ width: 22 }} />
                                <Text style={styles.infoLabel}>{row.label}</Text>
                                <Text
                                    style={[
                                        styles.infoValue,
                                        row.document && styles.infoValueLink,
                                        row.isPlanningDocument && styles.infoValueFile,
                                    ]}
                                    numberOfLines={1}
                                    ellipsizeMode="tail"
                                >
                                    {row.value}
                                </Text>
                            </>
                        );

                        return row.document && row.isPlanningDocument ? (
                            <TouchableOpacity
                                key={row.label}
                                style={styles.infoRow}
                                activeOpacity={0.7}
                                onPress={() => setAttachmentDialog({ type: 'planning-actions', doc: row.document! })}
                            >
                                {rowContent}
                            </TouchableOpacity>
                        ) : (
                            <View key={row.label} style={styles.infoRow}>
                                {rowContent}
                            </View>
                        );
                    })}
                    {showReserveMaterials ? (
                        <View style={[styles.infoRow, taskMaterials.length > 0 && styles.infoRowTop]}>
                            <Ionicons name="cube-outline" size={16} color="#F97316" style={{ width: 22 }} />
                            <Text style={styles.infoLabel}>Material</Text>
                            {taskMaterials.length > 0 ? (
                                <View style={styles.materialLinks}>
                                    {taskMaterials.map((m) => (
                                        <TouchableOpacity
                                            key={m.materialId}
                                            onPress={() => setMaterialDetails({ focusMaterialId: m.materialId })}
                                            accessibilityRole="link"
                                        >
                                            <Text style={styles.materialLinkText} numberOfLines={1}>
                                                {m.materialName} × {m.reservedQuantity + m.confirmedQuantity}
                                            </Text>
                                        </TouchableOpacity>
                                    ))}
                                </View>
                            ) : (
                                <Text style={styles.infoValue}>None reserved</Text>
                            )}
                        </View>
                    ) : null}
                    {task.description ? (
                        <View style={styles.descBlock}>
                            <Text style={styles.infoLabel}>Description</Text>
                            <Text style={styles.descText}>{task.description}</Text>
                        </View>
                    ) : null}
                </View>

                {photoValidationUi ? (
                    <TaskPhotoValidationSection
                        taskId={task.id}
                        taskDefinitionId={task.taskDefinitionId}
                        title={photoValidationUi.title}
                        taskStatus={task.status}
                        taskLocation={task.location}
                        refreshNonce={visionRefreshNonce}
                    />
                ) : null}

                <TaskExternalTestResultsPanel taskId={task.id} refreshNonce={visionRefreshNonce} />

                {/* Documents Section */}
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>Documents & Attachments ({documents.length})</Text>
                    {loadingDocs ? (
                        <ActivityIndicator size="small" color="#F97316" />
                    ) : documents.length > 0 ? (
                        documents.map((doc) => {
                            const kind = classifyFile(doc.filename, doc.documentType);
                            const canPreview = kind !== 'unknown';
                            return (
                                <TouchableOpacity key={doc.id} style={styles.docRow} activeOpacity={0.7}
                                    onPress={() => canPreview ? setPreviewDoc(doc) : handleDownloadDocument(doc)}>
                                    <View style={styles.docIconWrap}>
                                        <Ionicons name={previewIcon(kind) as any} size={18} color="#6366F1" />
                                    </View>
                                    <View style={{ flex: 1 }}>
                                        <Text style={styles.docName} numberOfLines={1}>{doc.filename}</Text>
                                        <Text style={styles.docMeta}>{doc.documentType} • {Math.round(doc.fileSize / 1024)} KB</Text>
                                    </View>
                                    {canPreview ? (
                                        <TouchableOpacity onPress={() => setPreviewDoc(doc)} style={styles.docAction}>
                                            <Ionicons name="eye-outline" size={18} color="#6366F1" />
                                        </TouchableOpacity>
                                    ) : null}
                                    <TouchableOpacity onPress={() => handleDownloadDocument(doc)} style={styles.docAction}>
                                        <Ionicons name="download-outline" size={18} color="#10B981" />
                                    </TouchableOpacity>
                                    <TouchableOpacity onPress={() => handleDeleteDocument(doc)} style={styles.docAction}>
                                        <Ionicons name="trash-outline" size={18} color="#EF4444" />
                                    </TouchableOpacity>
                                </TouchableOpacity>
                            );
                        })
                    ) : (
                        <Text style={styles.emptyText}>No documents attached yet</Text>
                    )}

                    {/* Upload Buttons */}
                    {uploading ? (
                        <View style={styles.uploadingRow}>
                            <ActivityIndicator size="small" color="#F97316" />
                            <Text style={styles.uploadingText}>Uploading...</Text>
                        </View>
                    ) : (
                        <View style={styles.attachGrid}>
                            <TouchableOpacity style={styles.attachBtn} onPress={handleCameraPhoto}>
                                <Ionicons name="camera" size={22} color="#F97316" />
                                <Text style={styles.attachBtnText}>Photo</Text>
                            </TouchableOpacity>
                            <TouchableOpacity style={styles.attachBtn} onPress={handlePickMedia}>
                                <Ionicons name="images" size={22} color="#6366F1" />
                                <Text style={styles.attachBtnText}>Gallery</Text>
                            </TouchableOpacity>
                            <TouchableOpacity style={styles.attachBtn} onPress={handlePickDocument}>
                                <Ionicons name="document-attach" size={22} color="#10B981" />
                                <Text style={styles.attachBtnText}>File</Text>
                            </TouchableOpacity>
                            <TouchableOpacity
                                style={[styles.attachBtn, isRecording && styles.attachBtnRecording]}
                                onPress={isRecording ? stopRecording : startRecording}
                            >
                                <Ionicons name={isRecording ? 'stop-circle' : 'mic'} size={22} color={isRecording ? '#EF4444' : '#EC4899'} />
                                <Text style={styles.attachBtnText}>{isRecording ? formatDuration(recordingDuration) : 'Audio'}</Text>
                            </TouchableOpacity>
                        </View>
                    )}
                </View>

                {/* Faulty Devices */}
                {showFaultyDevices ? (
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>
                        Faulty Device(s){faultyDevices.length > 0 ? ` (${faultyDevices.length})` : ''}
                    </Text>
                    {loadingFaultyDevices ? (
                        <ActivityIndicator size="small" color="#DC2626" />
                    ) : faultyDevices.length > 0 ? (
                        <>
                            {faultyDevices.map((device) => {
                                const isClearing = clearingFaultyId === device.id;
                                return (
                                    <View key={device.id} style={styles.deviceRow}>
                                        <View style={styles.faultyIconWrap}>
                                            <Ionicons name="warning-outline" size={18} color="#DC2626" />
                                        </View>
                                        <TouchableOpacity style={{ flex: 1 }} onPress={() => setFaultyDetails(device)}>
                                            <Text style={styles.faultyDeviceLink} numberOfLines={1}>{device.name}</Text>
                                            <Text style={styles.deviceMeta} numberOfLines={1}>
                                                {[
                                                    device.faultReason,
                                                    device.serialNumber && `SN: ${device.serialNumber}`,
                                                    device.macId && `MAC: ${device.macId}`,
                                                ].filter(Boolean).join(' · ')}
                                            </Text>
                                        </TouchableOpacity>
                                        {!isCompleted ? (
                                            <TouchableOpacity
                                                style={styles.docAction}
                                                onPress={() => handleClearFaultyDevice(device)}
                                                disabled={isClearing}
                                                accessibilityLabel={`Remove faulty device ${device.name}`}
                                            >
                                                {isClearing ? (
                                                    <ActivityIndicator size="small" color="#EF4444" />
                                                ) : (
                                                    <Ionicons name="close" size={18} color="#EF4444" />
                                                )}
                                            </TouchableOpacity>
                                        ) : null}
                                    </View>
                                );
                            })}
                            {!isCompleted ? (
                                <TouchableOpacity
                                    style={styles.faultyAssignBtn}
                                    onPress={() => setIsFaultyDialogOpen(true)}
                                >
                                    <Ionicons name="warning-outline" size={16} color="#DC2626" />
                                    <Text style={styles.faultyAssignBtnText}>Mark Device(s) Faulty</Text>
                                </TouchableOpacity>
                            ) : null}
                        </>
                    ) : (
                        <>
                            <Text style={styles.emptyText}>No devices have been marked faulty on this task.</Text>
                            {!isCompleted ? (
                                <TouchableOpacity
                                    style={styles.faultyAssignBtn}
                                    onPress={() => setIsFaultyDialogOpen(true)}
                                >
                                    <Ionicons name="warning-outline" size={16} color="#DC2626" />
                                    <Text style={styles.faultyAssignBtnText}>Mark Device(s) Faulty</Text>
                                </TouchableOpacity>
                            ) : null}
                        </>
                    )}
                </View>
                ) : null}

                {/* Inventory Devices */}
                {showInventoryDevices ? (
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>
                        Inventory Devices{assignedDevices.length > 0 ? ` (${assignedDevices.length})` : ''}
                    </Text>
                    {loadingDevices ? (
                        <ActivityIndicator size="small" color="#F97316" />
                    ) : assignedDevices.length > 0 ? (
                        <>
                            {assignedDevices.map((device) => {
                                const isRemoving = removingDeviceId === device.id;
                                const isTogglingInstall = installingDeviceId === device.id;
                                const installed = isDeviceInstalled(device);
                                return (
                                    <View key={device.id || device.name} style={styles.deviceRow}>
                                        <View style={styles.deviceIconWrap}>
                                            <Ionicons name="hardware-chip-outline" size={18} color="#F97316" />
                                        </View>
                                        <View style={{ flex: 1 }}>
                                            <Text style={styles.deviceName} numberOfLines={1}>{device.name}</Text>
                                            <Text style={styles.deviceMeta} numberOfLines={1}>
                                                {[
                                                    device.partNumber && `Part: ${device.partNumber}`,
                                                    device.serialNumber && `SN: ${device.serialNumber}`,
                                                    device.id && `ID: ${device.id}`,
                                                    device.resourceStatus && `Status: ${device.resourceStatus}`,
                                                ].filter(Boolean).join(' · ') || 'Assigned device'}
                                            </Text>
                                        </View>
                                        {!isCompleted ? (
                                            <>
                                                <TouchableOpacity
                                                    style={[
                                                        styles.deviceStatusBtn,
                                                        installed && styles.deviceStatusBtnUninstall,
                                                    ]}
                                                    onPress={() =>
                                                        installed
                                                            ? handleUninstallDevice(device)
                                                            : handleInstallDevice(device)
                                                    }
                                                    disabled={
                                                        isTogglingInstall
                                                        || isRemoving
                                                        || removingAllDevices
                                                        || installingDeviceId !== null
                                                    }
                                                >
                                                    {isTogglingInstall ? (
                                                        <ActivityIndicator
                                                            size="small"
                                                            color={installed ? '#B45309' : '#059669'}
                                                        />
                                                    ) : (
                                                        <Text
                                                            style={[
                                                                styles.deviceStatusBtnText,
                                                                installed && styles.deviceStatusBtnTextUninstall,
                                                            ]}
                                                        >
                                                            {installed ? 'Uninstalled' : 'Installed'}
                                                        </Text>
                                                    )}
                                                </TouchableOpacity>
                                                {/* Disable Unassign when the device is Installed. */}
                                                <TouchableOpacity
                                                    style={[styles.docAction, installed && { opacity: 0.4 }]}
                                                    onPress={() => handleRemoveDevice(device)}
                                                    disabled={
                                                        installed
                                                        || isRemoving
                                                        || removingAllDevices
                                                        || isTogglingInstall
                                                    }
                                                    accessibilityLabel={`Unassign ${device.name}`}
                                                    accessibilityState={{
                                                        disabled:
                                                            installed
                                                            || isRemoving
                                                            || removingAllDevices
                                                            || isTogglingInstall,
                                                    }}
                                                >
                                                    {isRemoving ? (
                                                        <ActivityIndicator size="small" color="#EF4444" />
                                                    ) : (
                                                        <Ionicons name="close" size={18} color="#EF4444" />
                                                    )}
                                                </TouchableOpacity>
                                            </>
                                        ) : null}
                                    </View>
                                );
                            })}
                            {!isCompleted ? (
                                <View style={styles.deviceActionsRow}>
                                    <TouchableOpacity
                                        style={styles.devicePrimaryBtn}
                                        onPress={() => setIsDeviceAssignOpen(true)}
                                    >
                                        <Ionicons name="hardware-chip-outline" size={16} color="#F97316" />
                                        <Text style={styles.devicePrimaryBtnText}>Add Devices</Text>
                                    </TouchableOpacity>
                                    <TouchableOpacity
                                        style={[
                                            styles.deviceDangerBtn,
                                            hasInstalledDevice && { opacity: 0.45 },
                                        ]}
                                        onPress={handleRemoveAllDevices}
                                        disabled={
                                            removingAllDevices
                                            || removingDeviceId !== null
                                            || hasInstalledDevice
                                        }
                                        accessibilityState={{
                                            disabled:
                                                removingAllDevices
                                                || removingDeviceId !== null
                                                || hasInstalledDevice,
                                        }}
                                    >
                                        {removingAllDevices ? (
                                            <ActivityIndicator size="small" color="#EF4444" />
                                        ) : (
                                            <Ionicons name="trash-outline" size={16} color="#EF4444" />
                                        )}
                                        <Text style={styles.deviceDangerBtnText}>Remove All</Text>
                                    </TouchableOpacity>
                                </View>
                            ) : null}
                        </>
                    ) : (
                        <>
                            <Text style={styles.emptyText}>No inventory devices are assigned to this task.</Text>
                            {!isCompleted ? (
                                <TouchableOpacity
                                    style={styles.deviceAssignBtn}
                                    onPress={() => setIsDeviceAssignOpen(true)}
                                >
                                    <Ionicons name="hardware-chip-outline" size={16} color="#F97316" />
                                    <Text style={styles.devicePrimaryBtnText}>Search & Assign Devices</Text>
                                </TouchableOpacity>
                            ) : null}
                        </>
                    )}
                </View>
                ) : null}

                {/* Reserve Materials */}
                {showReserveMaterials ? (
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>
                        Reserve Materials{taskMaterials.length > 0 ? ` (${taskMaterials.length})` : ''}
                    </Text>
                    {loadingMaterials ? (
                        <ActivityIndicator size="small" color="#F97316" />
                    ) : (
                        <>
                            {taskMaterials.length > 0 ? (
                                taskMaterials.map((m) => (
                                    <TouchableOpacity
                                        key={m.materialId}
                                        style={styles.deviceRow}
                                        onPress={() => setMaterialDetails({ focusMaterialId: m.materialId })}
                                        activeOpacity={0.7}
                                    >
                                        <View style={styles.deviceIconWrap}>
                                            <Ionicons name="cube-outline" size={18} color="#F97316" />
                                        </View>
                                        <View style={{ flex: 1 }}>
                                            <Text style={[styles.deviceName, styles.infoValueLink]} numberOfLines={1}>
                                                {m.materialName}
                                            </Text>
                                            <Text style={styles.deviceMeta} numberOfLines={1}>
                                                {[
                                                    `ID: ${m.materialId}`,
                                                    m.packSize,
                                                    `Reserved: ${m.reservedQuantity}`,
                                                    m.confirmedQuantity > 0 && `Confirmed: ${m.confirmedQuantity}`,
                                                ].filter(Boolean).join(' · ')}
                                            </Text>
                                        </View>
                                        <View
                                            style={[
                                                styles.materialStatusBadge,
                                                m.status !== 'RESERVED' && styles.materialStatusBadgeConfirmed,
                                            ]}
                                        >
                                            <Text
                                                style={[
                                                    styles.materialStatusText,
                                                    m.status !== 'RESERVED' && styles.materialStatusTextConfirmed,
                                                ]}
                                            >
                                                {materialStatusLabel(m.status)}
                                            </Text>
                                        </View>
                                    </TouchableOpacity>
                                ))
                            ) : (
                                <Text style={styles.emptyText}>No materials are reserved for this task.</Text>
                            )}

                            {taskMaterials.length > 0 ? (
                                <TouchableOpacity
                                    style={styles.deviceAssignBtn}
                                    onPress={() => setMaterialDetails({ focusMaterialId: null })}
                                >
                                    <Ionicons name="eye-outline" size={16} color="#F97316" />
                                    <Text style={styles.devicePrimaryBtnText}>Show Material(s) Details</Text>
                                </TouchableOpacity>
                            ) : null}

                            <View style={styles.deviceActionsRow}>
                                <TouchableOpacity
                                    style={[styles.devicePrimaryBtn, materialOpsDisabled && { opacity: 0.45 }]}
                                    onPress={() => setIsMaterialReserveOpen(true)}
                                    disabled={materialOpsDisabled}
                                >
                                    <Ionicons name="cube-outline" size={16} color="#F97316" />
                                    <Text style={styles.devicePrimaryBtnText}>
                                        {taskMaterials.length > 0 ? 'Add Materials' : 'Search & Reserve'}
                                    </Text>
                                </TouchableOpacity>
                                <TouchableOpacity
                                    style={[
                                        styles.devicePrimaryBtn,
                                        (materialOpsDisabled || reservedMaterialQty === 0) && { opacity: 0.45 },
                                    ]}
                                    onPress={() => setIsMaterialUnreserveOpen(true)}
                                    disabled={materialOpsDisabled || reservedMaterialQty === 0}
                                >
                                    <Ionicons name="arrow-undo-outline" size={16} color="#F97316" />
                                    <Text style={styles.devicePrimaryBtnText}>Unreserve</Text>
                                </TouchableOpacity>
                            </View>
                            <View style={styles.deviceActionsRow}>
                                <TouchableOpacity
                                    style={[
                                        styles.deviceDangerBtn,
                                        { flex: 1 },
                                        (materialOpsDisabled || reservedMaterialQty === 0) && { opacity: 0.45 },
                                    ]}
                                    onPress={() => handleMaterialAction('unreserve-all')}
                                    disabled={materialOpsDisabled || reservedMaterialQty === 0}
                                >
                                    {materialAction === 'unreserve-all' ? (
                                        <ActivityIndicator size="small" color="#EF4444" />
                                    ) : (
                                        <Ionicons name="close-circle-outline" size={16} color="#EF4444" />
                                    )}
                                    <Text style={styles.deviceDangerBtnText}>Unreserve All</Text>
                                </TouchableOpacity>
                                <TouchableOpacity
                                    style={[
                                        styles.materialConfirmBtn,
                                        (materialOpsDisabled || reservedMaterialQty === 0) && { opacity: 0.45 },
                                    ]}
                                    onPress={() => handleMaterialAction('confirm')}
                                    disabled={materialOpsDisabled || reservedMaterialQty === 0}
                                >
                                    {materialAction === 'confirm' ? (
                                        <ActivityIndicator size="small" color="#fff" />
                                    ) : (
                                        <Ionicons name="checkmark-circle-outline" size={16} color="#fff" />
                                    )}
                                    <Text style={styles.materialConfirmBtnText}>Confirm</Text>
                                </TouchableOpacity>
                            </View>
                            {confirmedMaterialQty > 0 ? (
                                <TouchableOpacity
                                    style={[styles.materialReleaseBtn, materialOpsDisabled && { opacity: 0.45 }]}
                                    onPress={() => handleMaterialAction('release')}
                                    disabled={materialOpsDisabled}
                                >
                                    {materialAction === 'release' ? (
                                        <ActivityIndicator size="small" color="#B45309" />
                                    ) : (
                                        <Ionicons name="refresh-outline" size={16} color="#B45309" />
                                    )}
                                    <Text style={styles.materialReleaseBtnText}>Release</Text>
                                </TouchableOpacity>
                            ) : null}
                        </>
                    )}
                </View>
                ) : null}

                {/* Comments / Notes Section */}
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>Comments & Notes ({notes.length})</Text>
                    {loadingNotes ? (
                        <ActivityIndicator size="small" color="#F97316" />
                    ) : notes.length > 0 ? (
                        notes.map((note, idx) => {
                            const authorName = noteAuthorNames[note.createdBy] ?? note.createdBy;
                            return (
                                <View key={note.id ?? idx} style={styles.noteRow}>
                                    <View style={styles.noteAvatar}>
                                        <Text style={styles.noteAvatarText}>{(authorName ?? 'U').charAt(0).toUpperCase()}</Text>
                                    </View>
                                    <View style={{ flex: 1 }}>
                                        <Text style={styles.noteAuthor}>{authorName}</Text>
                                        <Text style={styles.noteText}>{note.text}</Text>
                                        <Text style={styles.noteTime}>{new Date(note.updatedAt ?? note.createdAt).toLocaleString()}{note.updatedAt ? ' edited' : ''}</Text>
                                        {!isCompleted ? (
                                            <View style={styles.noteActions}>
                                                <TouchableOpacity style={styles.noteActionBtn} onPress={() => handleEditNote(note)}>
                                                    <Ionicons name="create-outline" size={14} color="#6366F1" />
                                                    <Text style={[styles.noteActionText, { color: '#6366F1' }]}>Edit</Text>
                                                </TouchableOpacity>
                                                <TouchableOpacity style={styles.noteActionBtn} onPress={() => handleDeleteNote(note)}>
                                                    <Ionicons name="trash-outline" size={14} color="#EF4444" />
                                                    <Text style={[styles.noteActionText, { color: '#EF4444' }]}>Delete</Text>
                                                </TouchableOpacity>
                                            </View>
                                        ) : null}
                                    </View>
                                </View>
                            );
                        })
                    ) : (
                        <Text style={styles.emptyText}>No comments yet</Text>
                    )}

                    {/* Add comment (only if task is not completed) */}
                    {!isCompleted ? (
                        <View style={styles.addNoteRow}>
                            <View style={styles.noteInputWrap}>
                                {editingNoteId ? (
                                    <View style={styles.editingRow}>
                                        <Text style={styles.editingText}>Editing comment</Text>
                                        <TouchableOpacity onPress={handleCancelEdit}>
                                            <Text style={styles.cancelEditText}>Cancel</Text>
                                        </TouchableOpacity>
                                    </View>
                                ) : null}
                                <TextInput
                                    style={styles.noteInput}
                                    multiline
                                    placeholder="Add a comment..."
                                    placeholderTextColor="#9CA3AF"
                                    value={newNote}
                                    onChangeText={setNewNote}
                                />
                            </View>
                            <TouchableOpacity
                                style={[styles.sendBtn, !newNote.trim() && { opacity: 0.4 }]}
                                onPress={handleAddNote}
                                disabled={!newNote.trim()}
                            >
                                <Ionicons name="send" size={18} color="#fff" />
                            </TouchableOpacity>
                        </View>
                    ) : null}
                </View>

                {/* Action Buttons */}
                <View style={styles.card}>
                    <Text style={styles.sectionTitle}>Route</Text>
                    <TouchableOpacity style={styles.routeMapButton} onPress={handleCheckRouteOnMap}>
                        <Ionicons name="navigate-outline" size={18} color="#fff" />
                        <Text style={styles.routeMapButtonText}>Check Route on Map</Text>
                    </TouchableOpacity>
                </View>

                {!isCompleted ? (
                    <AssetReservePanel taskId={task.id} taskTitle={task.title} />
                ) : null}

                {!isCompleted ? (
                    <View style={styles.card}>
                        <Text style={styles.sectionTitle}>Actions</Text>
                        <View style={styles.actionsGrid}>
                            {[
                                { label: 'Accept', status: 'assigned' as TaskStatus, color: '#10B981', icon: 'checkmark-circle-outline' },
                                { label: 'Traveling', status: 'traveling' as TaskStatus, color: '#0EA5E9', icon: 'car-outline' },
                                { label: 'Arrived', status: 'arrived' as TaskStatus, color: '#14B8A6', icon: 'location-outline' },
                                { label: 'Start', status: 'in_progress' as TaskStatus, color: '#F97316', icon: 'play-outline' },
                                { label: 'On Hold', status: 'on_hold' as TaskStatus, color: '#F59E0B', icon: 'pause-outline' },
                                { label: 'Delayed', status: 'on_hold' as TaskStatus, color: '#7C3AED', icon: 'time-outline' },
                                { label: 'Complete', status: 'completed' as TaskStatus, color: '#6366F1', icon: 'checkmark-done-outline' },
                                { label: 'Reject', status: 'rejected' as TaskStatus, color: '#EF4444', icon: 'close-circle-outline' },
                            ].map((a) => {
                                const canBeginField =
                                    (task.status === 'assigned' && acceptedActionDone)
                                    || task.status === 'accepted'
                                    || task.status === 'on_hold'
                                    || task.status === 'traveling'
                                    || task.status === 'arrived';
                                const disabled =
                                    saving ||
                                    (a.label === 'Accept' && (task.status !== 'assigned' || acceptedActionDone)) ||
                                    (a.label === 'Traveling' && !(
                                        (task.status === 'assigned' && acceptedActionDone)
                                        || task.status === 'accepted'
                                        || task.status === 'on_hold'
                                    )) ||
                                    (a.label === 'Arrived' && task.status !== 'traveling' && !(
                                        (task.status === 'assigned' && acceptedActionDone)
                                        || task.status === 'accepted'
                                        || task.status === 'on_hold'
                                    )) ||
                                    (a.label === 'Start' && !(
                                        canBeginField
                                        || task.status === 'arrived'
                                    )) ||
                                    (a.label === 'On Hold' && !(
                                        task.status === 'in_progress'
                                        || task.status === 'traveling'
                                        || task.status === 'arrived'
                                    )) ||
                                    (a.label === 'Delayed') ||
                                    (a.label === 'Complete' && task.status !== 'in_progress' && task.status !== 'on_hold') ||
                                    (a.label === 'Reject' && task.status === 'completed');
                                return (
                                    <TouchableOpacity
                                        key={a.label}
                                        style={[
                                            styles.actionButton,
                                            {
                                                borderColor: a.label === 'Delayed' && isDelayed ? a.color : disabled ? '#D1D5DB' : a.color,
                                                backgroundColor: a.label === 'Delayed' && isDelayed ? `${a.color}15` : disabled ? '#F3F4F6' : `${a.color}15`,
                                            },
                                        ]}
                                        onPress={() => updateStatus(a.status, { acceptAction: a.label === 'Accept' })}
                                        disabled={disabled}
                                    >
                                        <Ionicons name={a.icon as any} size={16} color={a.label === 'Delayed' && isDelayed ? a.color : disabled ? '#9CA3AF' : a.color} />
                                        <Text style={[styles.actionButtonText, { color: a.label === 'Delayed' && isDelayed ? a.color : disabled ? '#9CA3AF' : a.color }]}>{a.label}</Text>
                                    </TouchableOpacity>
                                );
                            })}
                        </View>
                    </View>
                ) : (
                    <View style={styles.completedBanner}>
                        <Ionicons name="checkmark-circle" size={24} color="#10B981" />
                        <Text style={styles.completedText}>Task Completed</Text>
                    </View>
                )}
            </ScrollView>

            <EvidenceCompleteModal
                visible={evidenceModalVisible}
                onCancel={() => setEvidenceModalVisible(false)}
                onSubmit={submitEvidenceAndComplete}
                submitting={saving}
                showFaultyDeviceWarehouseReturn={showFaultyDeviceWarehouseReturn}
            />
            <DocumentPreviewModal visible={!!previewDoc} doc={previewDoc} onClose={() => setPreviewDoc(null)} />
            {showInventoryDevices ? (
                <InventoryDeviceAssignModal
                    visible={isDeviceAssignOpen}
                    taskId={task.id}
                    currentDevices={assignedDevices}
                    defaultCity={deriveTaskCity(task)}
                    onClose={() => setIsDeviceAssignOpen(false)}
                    onAssigned={handleDevicesAssigned}
                />
            ) : null}
            {showFaultyDevices ? (
                <>
                    <FaultyDeviceModal
                        visible={isFaultyDialogOpen}
                        taskId={task.id}
                        currentDeviceIds={faultyDevices.map((d) => d.id)}
                        onClose={() => setIsFaultyDialogOpen(false)}
                        onMarked={(device) => {
                            setFaultyDevices((prev) => [...prev.filter((d) => d.id !== device.id), device]);
                            void loadFaultyDevices();
                        }}
                    />
                    <FaultyDeviceDetailsModal device={faultyDetails} onClose={() => setFaultyDetails(null)} />
                </>
            ) : null}
            {showReserveMaterials ? (
                <>
                    <MaterialReserveModal
                        visible={isMaterialReserveOpen}
                        taskId={task.id}
                        currentMaterials={taskMaterials}
                        onClose={() => setIsMaterialReserveOpen(false)}
                        onReserved={setTaskMaterials}
                        defaultCity={deriveTaskCity(task)}
                    />
                    <MaterialUnreserveModal
                        visible={isMaterialUnreserveOpen}
                        taskId={task.id}
                        materials={taskMaterials}
                        onClose={() => setIsMaterialUnreserveOpen(false)}
                        onUnreserved={setTaskMaterials}
                    />
                    <MaterialDetailsModal
                        visible={!!materialDetails}
                        taskId={task.id}
                        materials={taskMaterials}
                        focusMaterialId={materialDetails?.focusMaterialId}
                        onClose={() => setMaterialDetails(null)}
                    />
                </>
            ) : null}
            <Modal
                visible={!!attachmentDialog}
                transparent
                animationType="fade"
                onRequestClose={() => {
                    if (!deletingDocumentId) setAttachmentDialog(null);
                }}
            >
                <View style={styles.dialogOverlay}>
                    <View style={styles.dialogCard}>
                        <View style={styles.dialogIcon}>
                            <Ionicons
                                name={
                                    attachmentDialog?.type === 'delete'
                                        ? 'trash-outline'
                                        : attachmentDialog?.type === 'planning-actions'
                                          ? 'document-text-outline'
                                          : 'checkmark-outline'
                                }
                                size={22}
                                color={attachmentDialog?.type === 'delete' ? '#EF4444' : '#F97316'}
                            />
                        </View>
                        <Text style={styles.dialogTitle}>
                            {attachmentDialog?.type === 'delete'
                                ? 'Delete Attachment'
                                : attachmentDialog?.type === 'planning-actions'
                                  ? 'Planning Document'
                                  : attachmentDialog?.title}
                        </Text>
                        <Text style={styles.dialogMessage}>
                            {attachmentDialog?.type === 'delete'
                                ? `Delete ${attachmentDialog.doc.filename}?`
                                : attachmentDialog?.type === 'planning-actions'
                                  ? attachmentDialog.doc.filename
                                  : attachmentDialog?.message}
                        </Text>
                        <View style={styles.dialogActions}>
                            {attachmentDialog?.type === 'delete' ? (
                                <>
                                    <TouchableOpacity
                                        style={styles.dialogSecondaryButton}
                                        onPress={() => setAttachmentDialog(null)}
                                        disabled={!!deletingDocumentId}
                                    >
                                        <Text style={styles.dialogSecondaryText}>Cancel</Text>
                                    </TouchableOpacity>
                                    <TouchableOpacity
                                        style={[styles.dialogDangerButton, deletingDocumentId && { opacity: 0.7 }]}
                                        onPress={() => confirmDeleteDocument(attachmentDialog.doc)}
                                        disabled={!!deletingDocumentId}
                                    >
                                        {deletingDocumentId ? (
                                            <ActivityIndicator size="small" color="#FFFFFF" />
                                        ) : (
                                            <Text style={styles.dialogPrimaryText}>Delete</Text>
                                        )}
                                    </TouchableOpacity>
                                </>
                            ) : attachmentDialog?.type === 'planning-actions' ? (
                                <>
                                    <TouchableOpacity
                                        style={styles.dialogSecondaryButton}
                                        onPress={() => setAttachmentDialog(null)}
                                    >
                                        <Text style={styles.dialogSecondaryText}>Cancel</Text>
                                    </TouchableOpacity>
                                    <TouchableOpacity
                                        style={styles.dialogSecondaryButton}
                                        onPress={() => handlePlanningDocumentDownload(attachmentDialog.doc)}
                                    >
                                        <Text style={styles.dialogSecondaryText}>Download</Text>
                                    </TouchableOpacity>
                                    <TouchableOpacity
                                        style={styles.dialogPrimaryButton}
                                        onPress={() => handlePlanningDocumentView(attachmentDialog.doc)}
                                    >
                                        <Text style={styles.dialogPrimaryText}>View</Text>
                                    </TouchableOpacity>
                                </>
                            ) : (
                                <TouchableOpacity style={styles.dialogPrimaryButton} onPress={() => setAttachmentDialog(null)}>
                                    <Text style={styles.dialogPrimaryText}>OK</Text>
                                </TouchableOpacity>
                            )}
                        </View>
                    </View>
                </View>
            </Modal>
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', alignItems: 'center', padding: 16, paddingTop: 52, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6', gap: 12 },
    backBtn: { width: 36, height: 36, borderRadius: 18, backgroundColor: '#F3F4F6', alignItems: 'center', justifyContent: 'center' },
    headerTitle: { flex: 1, fontSize: 18, fontWeight: '700', color: '#111827' },
    content: { padding: 16, paddingBottom: 40 },
    selfAssignBtn: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, backgroundColor: '#F97316', borderRadius: 12, height: 48, marginBottom: 12, shadowColor: '#F97316', shadowOpacity: 0.35, shadowRadius: 8, elevation: 4 },
    selfAssignText: { fontSize: 16, fontWeight: '700', color: '#fff' },
    card: { backgroundColor: '#fff', borderRadius: 14, padding: 16, marginBottom: 12, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    sectionTitle: { fontSize: 13, fontWeight: '700', color: '#374151', marginBottom: 12, textTransform: 'uppercase', letterSpacing: 0.5 },
    infoRow: { flexDirection: 'row', alignItems: 'center', marginBottom: 10 },
    infoLabel: { fontSize: 13, color: '#9CA3AF', width: 80, fontWeight: '500' },
    infoValue: { fontSize: 13, color: '#111827', flex: 1, fontWeight: '600', textTransform: 'capitalize' },
    infoValueLink: { color: '#6366F1' },
    infoValueFile: { textTransform: 'none' },
    descBlock: { marginTop: 8 },
    descText: { fontSize: 14, color: '#374151', lineHeight: 20, marginTop: 4 },
    docRow: { flexDirection: 'row', alignItems: 'center', paddingVertical: 10, borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    docIconWrap: { width: 32, height: 32, borderRadius: 8, backgroundColor: '#EEF2FF', alignItems: 'center', justifyContent: 'center', marginRight: 10 },
    docName: { fontSize: 14, fontWeight: '600', color: '#111827' },
    docMeta: { fontSize: 11, color: '#9CA3AF', marginTop: 2 },
    docAction: { width: 36, height: 36, borderRadius: 8, alignItems: 'center', justifyContent: 'center', marginLeft: 4 },
    emptyText: { fontSize: 13, color: '#9CA3AF', textAlign: 'center', paddingVertical: 12 },
    uploadingRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, paddingVertical: 12 },
    uploadingText: { fontSize: 13, color: '#F97316', fontWeight: '600' },
    attachGrid: { flexDirection: 'row', gap: 8, marginTop: 12 },
    attachBtn: { flex: 1, borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 10, paddingVertical: 12, alignItems: 'center', gap: 4, backgroundColor: '#F9FAFB' },
    attachBtnRecording: { borderColor: '#EF4444', backgroundColor: '#FEF2F2' },
    attachBtnText: { fontSize: 11, fontWeight: '600', color: '#374151' },
    deviceRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 10,
        paddingVertical: 10,
        borderBottomWidth: 1,
        borderBottomColor: '#F3F4F6',
    },
    faultyIconWrap: {
        width: 36,
        height: 36,
        borderRadius: 8,
        backgroundColor: '#FEF2F2',
        alignItems: 'center',
        justifyContent: 'center',
    },
    faultyDeviceLink: { fontSize: 14, fontWeight: '700', color: '#EA580C', textDecorationLine: 'underline' },
    faultyAssignBtn: {
        marginTop: 4,
        height: 44,
        borderRadius: 10,
        borderWidth: 1.5,
        borderColor: '#FECACA',
        backgroundColor: '#FEF2F2',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 8,
    },
    faultyAssignBtnText: { fontSize: 13, fontWeight: '800', color: '#DC2626' },
    deviceIconWrap: {
        width: 36,
        height: 36,
        borderRadius: 8,
        backgroundColor: '#FFF7ED',
        alignItems: 'center',
        justifyContent: 'center',
    },
    deviceName: { fontSize: 14, fontWeight: '700', color: '#111827' },
    deviceMeta: { fontSize: 11, color: '#9CA3AF', marginTop: 2 },
    deviceStatusBtn: {
        minWidth: 88,
        height: 32,
        paddingHorizontal: 10,
        borderRadius: 8,
        borderWidth: 1.5,
        borderColor: '#A7F3D0',
        backgroundColor: '#ECFDF5',
        alignItems: 'center',
        justifyContent: 'center',
    },
    deviceStatusBtnUninstall: {
        borderColor: '#FDE68A',
        backgroundColor: '#FFFBEB',
    },
    deviceStatusBtnText: { fontSize: 12, fontWeight: '800', color: '#059669' },
    deviceStatusBtnTextUninstall: { color: '#B45309' },
    deviceActionsRow: { flexDirection: 'row', gap: 8, marginTop: 12 },
    devicePrimaryBtn: {
        flex: 1,
        height: 42,
        borderRadius: 10,
        borderWidth: 1.5,
        borderColor: '#FED7AA',
        backgroundColor: '#FFF7ED',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
    },
    devicePrimaryBtnText: { fontSize: 13, fontWeight: '800', color: '#EA580C' },
    deviceDangerBtn: {
        height: 42,
        borderRadius: 10,
        paddingHorizontal: 12,
        backgroundColor: '#FEF2F2',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
    },
    deviceDangerBtnText: { fontSize: 13, fontWeight: '800', color: '#EF4444' },
    infoRowTop: { alignItems: 'flex-start' },
    // No flex on the link text: flex in this auto-height column collapses it inside the ScrollView.
    materialLinks: { flex: 1, gap: 4 },
    materialLinkText: { fontSize: 13, fontWeight: '600', color: '#6366F1' },
    materialStatusBadge: {
        backgroundColor: '#FFF7ED',
        borderRadius: 6,
        paddingHorizontal: 6,
        paddingVertical: 2,
        borderWidth: 1,
        borderColor: '#FED7AA',
        marginLeft: 6,
    },
    materialStatusBadgeConfirmed: { backgroundColor: '#ECFDF5', borderColor: '#A7F3D0' },
    materialStatusText: { fontSize: 10, fontWeight: '700', color: '#C2410C' },
    materialStatusTextConfirmed: { color: '#047857' },
    materialConfirmBtn: {
        flex: 1,
        height: 42,
        borderRadius: 10,
        backgroundColor: '#059669',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
    },
    materialConfirmBtnText: { fontSize: 13, fontWeight: '800', color: '#fff' },
    materialReleaseBtn: {
        marginTop: 8,
        height: 42,
        borderRadius: 10,
        borderWidth: 1.5,
        borderColor: '#FCD34D',
        backgroundColor: '#FFFBEB',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 6,
    },
    materialReleaseBtnText: { fontSize: 13, fontWeight: '800', color: '#B45309' },
    deviceAssignBtn: {
        marginTop: 4,
        height: 44,
        borderRadius: 10,
        borderWidth: 1.5,
        borderColor: '#FED7AA',
        backgroundColor: '#FFF7ED',
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'center',
        gap: 8,
    },
    noteRow: { flexDirection: 'row', paddingVertical: 10, borderBottomWidth: 1, borderBottomColor: '#F3F4F6', gap: 10 },
    noteAvatar: { width: 32, height: 32, borderRadius: 16, backgroundColor: '#EEF2FF', alignItems: 'center', justifyContent: 'center' },
    noteAvatarText: { fontSize: 13, fontWeight: '700', color: '#6366F1' },
    noteAuthor: { fontSize: 12, fontWeight: '700', color: '#374151' },
    noteText: { fontSize: 14, color: '#111827', lineHeight: 20, marginTop: 2 },
    noteTime: { fontSize: 10, color: '#9CA3AF', marginTop: 4 },
    noteActions: { flexDirection: 'row', gap: 12, marginTop: 8 },
    noteActionBtn: { flexDirection: 'row', alignItems: 'center', gap: 4 },
    noteActionText: { fontSize: 12, fontWeight: '700' },
    addNoteRow: { flexDirection: 'row', alignItems: 'flex-end', gap: 8, marginTop: 12 },
    noteInputWrap: { flex: 1, borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 10, backgroundColor: '#F9FAFB' },
    editingRow: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 10, paddingTop: 8 },
    editingText: { fontSize: 11, color: '#6366F1', fontWeight: '700' },
    cancelEditText: { fontSize: 11, color: '#EF4444', fontWeight: '700' },
    noteInput: { padding: 10, fontSize: 14, color: '#111827', textAlignVertical: 'top', minHeight: 44, maxHeight: 100 },
    sendBtn: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center' },
    routeMapButton: { height: 46, borderRadius: 10, backgroundColor: '#F97316', flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8 },
    routeMapButtonText: { fontSize: 14, fontWeight: '800', color: '#fff' },
    actionsGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
    actionButton: { flexDirection: 'row', alignItems: 'center', gap: 6, borderWidth: 1.5, borderRadius: 10, paddingHorizontal: 14, paddingVertical: 10 },
    actionButtonText: { fontSize: 14, fontWeight: '700' },
    completedBanner: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, backgroundColor: '#ECFDF5', borderRadius: 14, paddingVertical: 16, marginBottom: 12 },
    completedText: { fontSize: 16, fontWeight: '700', color: '#10B981' },
    dialogOverlay: { flex: 1, backgroundColor: 'rgba(15, 23, 42, 0.42)', alignItems: 'center', justifyContent: 'center', padding: 22 },
    dialogCard: { width: '100%', maxWidth: 340, backgroundColor: '#FFFFFF', borderRadius: 18, padding: 18, shadowColor: '#0F172A', shadowOpacity: 0.18, shadowRadius: 18, elevation: 10 },
    dialogIcon: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#FFF7ED', alignItems: 'center', justifyContent: 'center', marginBottom: 12 },
    dialogTitle: { fontSize: 18, fontWeight: '800', color: '#111827' },
    dialogMessage: { marginTop: 8, fontSize: 14, lineHeight: 20, color: '#374151' },
    dialogActions: { marginTop: 20, flexDirection: 'row', justifyContent: 'flex-end', gap: 10 },
    dialogSecondaryButton: { height: 40, borderRadius: 10, paddingHorizontal: 14, alignItems: 'center', justifyContent: 'center', backgroundColor: '#F9FAFB', borderWidth: 1, borderColor: '#E5E7EB' },
    dialogSecondaryText: { fontSize: 13, fontWeight: '800', color: '#374151', textTransform: 'uppercase' },
    dialogPrimaryButton: { height: 40, borderRadius: 10, paddingHorizontal: 18, alignItems: 'center', justifyContent: 'center', backgroundColor: '#F97316' },
    dialogDangerButton: { height: 40, borderRadius: 10, paddingHorizontal: 18, alignItems: 'center', justifyContent: 'center', backgroundColor: '#EF4444' },
    dialogPrimaryText: { fontSize: 13, fontWeight: '800', color: '#FFFFFF', textTransform: 'uppercase' },
});
