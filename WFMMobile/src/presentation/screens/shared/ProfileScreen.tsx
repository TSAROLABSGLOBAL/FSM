// Shared Profile Screen — works for all roles, with edit navigation
import React, { useState, useCallback } from 'react';
import {
    View, Text, StyleSheet, TouchableOpacity, ScrollView, Alert, Platform, ActivityIndicator, Modal, Pressable,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useNavigation, useFocusEffect } from '@react-navigation/native';
import * as Notifications from 'expo-notifications';
import { openSettings } from 'expo-linking';
import { useAuth } from '../../navigation/AuthContext';
import { isMockMode } from '../../../data/api/apiClient';
import { notificationService } from '../../../data/api/notificationService';
import { registerTechnicianPushToken } from '../../../services/pushNotifications';

const DAY_NAMES = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

function toErrorMessage(err: any, fallback: string): string {
    const detail = err?.response?.data?.detail;
    if (typeof detail === 'string' && detail.trim()) return detail;
    if (Array.isArray(detail)) {
        return detail
            .map((d) => (typeof d === 'string' ? d : d?.msg || JSON.stringify(d)))
            .join('; ');
    }
    if (detail && typeof detail === 'object') {
        try {
            return JSON.stringify(detail);
        } catch {
            // ignore
        }
    }
    if (typeof err?.message === 'string' && err.message.trim()) return err.message;
    return fallback;
}

export default function ProfileScreen() {
    const { user, logout } = useAuth();
    const navigation = useNavigation<any>();
    const [notifStatus, setNotifStatus] = useState<Notifications.PermissionStatus | null>(null);
    const [notifBusy, setNotifBusy] = useState(false);
    const [testPushBusy, setTestPushBusy] = useState(false);
    const [signOutVisible, setSignOutVisible] = useState(false);
    const pushDisabled = process.env.EXPO_PUBLIC_DISABLE_PUSH === 'true';

    const refreshNotifPermission = useCallback(async () => {
        if (Platform.OS === 'web') {
            setNotifStatus(null);
            return;
        }
        const { status } = await Notifications.getPermissionsAsync();
        setNotifStatus(status);
    }, []);

    useFocusEffect(
        useCallback(() => {
            void refreshNotifPermission();
        }, [refreshNotifPermission]),
    );

    const handleEnableNotifications = async () => {
        if (Platform.OS === 'web' || pushDisabled) return;
        setNotifBusy(true);
        try {
            const { status: existing } = await Notifications.getPermissionsAsync();
            const finalStatus =
                existing === 'granted'
                    ? existing
                    : (await Notifications.requestPermissionsAsync()).status;
            if (finalStatus !== 'granted') {
                Alert.alert('Notifications blocked', 'Enable notifications in system settings.');
            } else {
                await registerTechnicianPushToken();
                Alert.alert(
                    'Notifications enabled',
                    'Permission granted and this device is registered for push alerts.',
                );
            }
        } catch (e: any) {
            const msg = e?.message ?? String(e);
            Alert.alert(
                'Could not enable push',
                `${msg}\n\nIf you use the Android emulator, set EXPO_PUBLIC_* URLs to http://10.0.2.2:PORT (not your LAN IP).`,
            );
        } finally {
            setNotifBusy(false);
            await refreshNotifPermission();
        }
    };

    const handleSendTestPush = async () => {
        if (!user?.id || Platform.OS === 'web' || pushDisabled || isMockMode()) return;
        setTestPushBusy(true);
        try {
            await registerTechnicianPushToken();
            await notificationService.requestTestPush(user.id);
        } catch (e: any) {
            const msg = toErrorMessage(e, 'Failed to send test push.');
            Alert.alert('Test push failed', String(msg));
        } finally {
            setTestPushBusy(false);
        }
    };

    const sections = [
        { icon: 'person-outline', label: 'Full Name', value: user?.name ?? '—' },
        { icon: 'mail-outline', label: 'Email', value: user?.email ?? '—' },
        { icon: 'shield-outline', label: 'Role', value: user?.role ?? '—' },
        { icon: 'build-outline', label: 'Skills', value: (user?.skills ?? []).join(', ') || 'Not set' },
        { icon: 'call-outline', label: 'Phone', value: user?.phone ?? 'Not set' },
        { icon: 'location-outline', label: 'Address', value: user?.address ?? 'Not set' },
    ];

    const scheduleText = (user?.schedule ?? []).length > 0
        ? user!.schedule!.map((s) => ({ day: DAY_NAMES[s.dayOfWeek], hours: `${s.startTime}–${s.endTime}` }))
        : 'Not set';

    return (
        <ScrollView style={styles.screen} contentContainerStyle={styles.content}>
            <View style={styles.topActions}>
                <TouchableOpacity
                    style={styles.topActionButton}
                    onPress={() => navigation.navigate('EditProfile', { targetUser: user })}
                >
                    <Ionicons name="create-outline" size={20} color="#F97316" />
                </TouchableOpacity>
                <TouchableOpacity
                    style={[styles.topActionButton, styles.topActionDanger]}
                    onPress={() => setSignOutVisible(true)}
                >
                    <Ionicons name="log-out-outline" size={20} color="#EF4444" />
                </TouchableOpacity>
            </View>

            {/* Avatar */}
            <View style={styles.avatarSection}>
                <View style={styles.avatar}>
                    <Text style={styles.avatarText}>{(user?.name ?? 'U').charAt(0).toUpperCase()}</Text>
                </View>
                <Text style={styles.name}>{user?.name}</Text>
                <View style={styles.roleBadge}>
                    <Text style={styles.roleText}>{user?.role?.toUpperCase()}</Text>
                </View>
                {user?.vendorName ? (
                    <Text style={styles.vendorText}>{user.vendorName}</Text>
                ) : null}
            </View>

            {/* Technician: task push — explicit control (Phase 1) */}
            {user?.role === 'technician' && Platform.OS !== 'web' ? (
                <View style={styles.card}>
                    {!pushDisabled ? (
                        <View style={[styles.notifActions, styles.notifActionsCompact]}>
                            <TouchableOpacity
                                style={styles.notifPrimaryBtn}
                                onPress={handleEnableNotifications}
                                disabled={notifBusy || notifStatus === 'granted'}
                            >
                                {notifBusy ? (
                                    <ActivityIndicator color="#fff" />
                                ) : (
                                    <Text style={styles.notifPrimaryBtnText}>
                                        {notifStatus === 'granted' ? 'Notifications enabled' : 'Enable notifications'}
                                    </Text>
                                )}
                            </TouchableOpacity>
                            {notifStatus === 'granted' && !isMockMode() ? (
                                <TouchableOpacity
                                    style={styles.notifSecondaryBtn}
                                    onPress={() => void handleSendTestPush()}
                                    disabled={testPushBusy}
                                >
                                    {testPushBusy ? (
                                        <ActivityIndicator color="#374151" />
                                    ) : (
                                        <Text style={styles.notifSecondaryBtnText}>Send test push (no task)</Text>
                                    )}
                                </TouchableOpacity>
                            ) : null}
                            {notifStatus === 'denied' ? (
                                <TouchableOpacity style={styles.notifSecondaryBtn} onPress={() => openSettings()}>
                                    <Text style={styles.notifSecondaryBtnText}>Open app settings</Text>
                                </TouchableOpacity>
                            ) : null}
                        </View>
                    ) : (
                        <Text style={[styles.notifHint, { paddingHorizontal: 16, paddingBottom: 14 }]}>
                            Set EXPO_PUBLIC_DISABLE_PUSH to false and restart Expo.
                        </Text>
                    )}
                </View>
            ) : null}

            {user?.role === 'technician' && Platform.OS === 'web' ? (
                <View style={styles.card}>
                    <View style={styles.row}>
                        <Ionicons name="notifications-off-outline" size={18} color="#9CA3AF" style={{ width: 28 }} />
                        <View style={styles.rowContent}>
                            <Text style={styles.rowLabel}>Task alerts (push)</Text>
                            <Text style={styles.rowValue}>
                                Not available in the browser. Open this project in Expo Go (Android/iOS) to enable alerts.
                            </Text>
                        </View>
                    </View>
                    <View style={styles.notifActions}>
                        <TouchableOpacity
                            style={styles.notifSecondaryBtn}
                            onPress={() =>
                                Alert.alert(
                                    'Enable task alerts',
                                    'You are running the web build. Push uses native notifications and only works in Expo Go or a development build.\n\n' +
                                    '1. On your PC run: npx expo start\n' +
                                    '2. Press a (Android) or i (iOS) — do not open localhost in Chrome\n' +
                                    '3. Log in as a technician → Profile → Enable notifications',
                                )
                            }
                        >
                            <Text style={styles.notifSecondaryBtnText}>How to enable on a device</Text>
                        </TouchableOpacity>
                    </View>
                </View>
            ) : null}

            {/* Info Cards */}
            <View style={styles.card}>
                {sections.map((s, i) => (
                    <View key={s.label} style={[styles.row, i < sections.length - 1 && styles.rowBorder]}>
                        <Ionicons name={s.icon as any} size={18} color="#F97316" style={{ width: 28 }} />
                        <View style={styles.rowContent}>
                            <Text style={styles.rowLabel}>{s.label}</Text>
                            <Text style={styles.rowValue}>{s.value}</Text>
                        </View>
                    </View>
                ))}
            </View>

            {/* Schedule (technician only) */}
            {user?.role === 'technician' ? (
                <View style={styles.card}>
                    <View style={[styles.row, styles.scheduleRow]}>
                        <View style={styles.scheduleIconWrap}>
                            <Ionicons name="time-outline" size={18} color="#F97316" />
                        </View>
                        <View style={styles.scheduleContent}>
                            <Text style={styles.rowLabel}>Work Schedule</Text>
                            {Array.isArray(scheduleText) ? (
                                <View style={styles.scheduleList}>
                                    {scheduleText.map((slot) => (
                                        <View key={slot.day} style={styles.scheduleLine}>
                                            <Text style={styles.scheduleDay}>{slot.day}</Text>
                                            <Text style={styles.scheduleHours}>{slot.hours}</Text>
                                        </View>
                                    ))}
                                </View>
                            ) : (
                                <Text style={styles.rowValue}>{scheduleText}</Text>
                            )}
                        </View>
                    </View>
                    {user.maxConcurrentTasks ? (
                        <View style={[styles.row, styles.rowBorder]}>
                            <Ionicons name="layers-outline" size={18} color="#F97316" style={{ width: 28 }} />
                            <View style={styles.rowContent}>
                                <Text style={styles.rowLabel}>Max Concurrent Tasks</Text>
                                <Text style={styles.rowValue}>{user.maxConcurrentTasks}</Text>
                            </View>
                        </View>
                    ) : null}
                    {user.experienceYears != null ? (
                        <View style={styles.row}>
                            <Ionicons name="ribbon-outline" size={18} color="#F97316" style={{ width: 28 }} />
                            <View style={styles.rowContent}>
                                <Text style={styles.rowLabel}>Experience</Text>
                                <Text style={styles.rowValue}>{user.experienceYears} years</Text>
                            </View>
                        </View>
                    ) : null}
                </View>
            ) : null}

            <Modal visible={signOutVisible} transparent animationType="fade" onRequestClose={() => setSignOutVisible(false)}>
                <View style={styles.dialogOverlay}>
                    <View style={styles.dialogCard}>
                        <View style={styles.dialogIcon}>
                            <Ionicons name="log-out-outline" size={22} color="#F97316" />
                        </View>
                        <Text style={styles.dialogTitle}>Sign Out</Text>
                        <Text style={styles.dialogMessage}>Are you sure?</Text>
                        <View style={styles.dialogActions}>
                            <Pressable style={styles.dialogSecondaryButton} onPress={() => setSignOutVisible(false)}>
                                <Text style={styles.dialogSecondaryText}>Cancel</Text>
                            </Pressable>
                            <Pressable
                                style={styles.dialogPrimaryButton}
                                onPress={() => {
                                    setSignOutVisible(false);
                                    logout();
                                }}
                            >
                                <Text style={styles.dialogPrimaryText}>Sign Out</Text>
                            </Pressable>
                        </View>
                    </View>
                </View>
            </Modal>
        </ScrollView>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    content: { padding: 20, paddingTop: 60, paddingBottom: 40 },
    topActions: { position: 'absolute', top: 48, right: 18, zIndex: 3, flexDirection: 'row', gap: 10 },
    topActionButton: { width: 40, height: 40, borderRadius: 20, backgroundColor: '#FFF7ED', borderWidth: 1, borderColor: '#FED7AA', alignItems: 'center', justifyContent: 'center' },
    topActionDanger: { backgroundColor: '#FEF2F2', borderColor: '#FECACA' },
    avatarSection: { alignItems: 'center', marginBottom: 20 },
    avatar: { width: 80, height: 80, borderRadius: 40, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center', marginBottom: 12 },
    avatarText: { fontSize: 32, fontWeight: '800', color: '#fff' },
    name: { fontSize: 22, fontWeight: '800', color: '#111827' },
    roleBadge: { marginTop: 6, backgroundColor: '#FFF7ED', borderRadius: 8, paddingHorizontal: 12, paddingVertical: 4 },
    roleText: { fontSize: 12, fontWeight: '700', color: '#F97316', letterSpacing: 1 },
    vendorText: { fontSize: 13, color: '#6B7280', marginTop: 4 },
    editBtn: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, backgroundColor: '#fff', borderRadius: 12, height: 48, marginBottom: 16, borderWidth: 1.5, borderColor: '#F97316' },
    editBtnText: { fontSize: 15, fontWeight: '700', color: '#F97316' },
    card: { backgroundColor: '#fff', borderRadius: 14, overflow: 'hidden', marginBottom: 16, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    row: { flexDirection: 'row', alignItems: 'center', padding: 16 },
    scheduleRow: { alignItems: 'flex-start', paddingVertical: 18 },
    scheduleIconWrap: { width: 28, alignItems: 'flex-start', paddingTop: 18 },
    scheduleContent: { flex: 1 },
    scheduleList: { marginTop: 8, gap: 7 },
    scheduleLine: { flexDirection: 'row', alignItems: 'center' },
    scheduleDay: { width: 34, fontSize: 13, fontWeight: '800', color: '#111827' },
    scheduleHours: { flex: 1, fontSize: 13, fontWeight: '700', color: '#111827' },
    rowBorder: { borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    rowContent: { flex: 1 },
    rowLabel: { fontSize: 11, color: '#9CA3AF', fontWeight: '500', marginBottom: 2 },
    rowValue: { fontSize: 14, color: '#111827', fontWeight: '600' },
    logoutBtn: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 8, backgroundColor: '#FEF2F2', borderRadius: 12, height: 52, borderWidth: 1, borderColor: '#FECACA' },
    logoutText: { fontSize: 16, fontWeight: '700', color: '#EF4444' },
    notifHint: { fontSize: 12, color: '#9CA3AF', marginTop: 6, lineHeight: 17 },
    notifActions: { paddingHorizontal: 16, paddingBottom: 16, gap: 10 },
    notifActionsCompact: { paddingTop: 16 },
    notifPrimaryBtn: {
        backgroundColor: '#F97316',
        borderRadius: 12,
        height: 48,
        alignItems: 'center',
        justifyContent: 'center',
        opacity: 1,
    },
    notifPrimaryBtnText: { color: '#fff', fontSize: 15, fontWeight: '700' },
    notifSecondaryBtn: {
        borderRadius: 12,
        height: 44,
        alignItems: 'center',
        justifyContent: 'center',
        borderWidth: 1.5,
        borderColor: '#E5E7EB',
        backgroundColor: '#F9FAFB',
    },
    notifSecondaryBtnText: { color: '#374151', fontSize: 14, fontWeight: '600' },
    dialogOverlay: { flex: 1, backgroundColor: 'rgba(15, 23, 42, 0.42)', alignItems: 'center', justifyContent: 'center', padding: 20 },
    dialogCard: { width: '100%', maxWidth: 340, backgroundColor: '#FFFFFF', borderRadius: 18, padding: 18, shadowColor: '#0F172A', shadowOpacity: 0.18, shadowRadius: 18, elevation: 10 },
    dialogIcon: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#FFF7ED', alignItems: 'center', justifyContent: 'center', marginBottom: 12 },
    dialogTitle: { fontSize: 18, fontWeight: '800', color: '#111827' },
    dialogMessage: { marginTop: 8, fontSize: 14, lineHeight: 20, color: '#374151' },
    dialogActions: { marginTop: 20, flexDirection: 'row', justifyContent: 'flex-end', gap: 10 },
    dialogSecondaryButton: { height: 40, borderRadius: 10, paddingHorizontal: 14, alignItems: 'center', justifyContent: 'center', backgroundColor: '#F9FAFB', borderWidth: 1, borderColor: '#E5E7EB' },
    dialogSecondaryText: { fontSize: 13, fontWeight: '800', color: '#374151', textTransform: 'uppercase' },
    dialogPrimaryButton: { height: 40, borderRadius: 10, paddingHorizontal: 14, alignItems: 'center', justifyContent: 'center', backgroundColor: '#F97316' },
    dialogPrimaryText: { fontSize: 13, fontWeight: '800', color: '#FFFFFF', textTransform: 'uppercase' },
});
