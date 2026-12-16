import React, { useCallback, useEffect, useState } from 'react';
import {
    View,
    Text,
    StyleSheet,
    FlatList,
    TouchableOpacity,
    RefreshControl,
    ActivityIndicator,
    Modal,
    Pressable,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect } from '@react-navigation/native';
import { useAuth } from '../../navigation/AuthContext';
import { notificationService, Notification } from '../../../data/api/notificationService';
import { useNotificationUnread } from '../../navigation/NotificationUnreadContext';

function formatWhen(isoDate: string): string {
    if (!isoDate) return '';
    const date = new Date(isoDate);
    if (Number.isNaN(date.getTime())) return '';
    return `${date.toLocaleDateString()} ${date.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}`;
}

function formatNotificationTitle(item: Notification): string {
    if (item.title?.trim()) {
        return item.title.trim();
    }
    return item.event
        .replace(/_/g, ' ')
        .replace(/^\w/, (char) => char.toUpperCase());
}

export default function NotificationsScreen() {
    const { user } = useAuth();
    const { refreshUnreadCount } = useNotificationUnread();
    const [items, setItems] = useState<Notification[]>([]);
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [filter, setFilter] = useState<'all' | 'unread'>('all');
    const [clearPromptVisible, setClearPromptVisible] = useState(false);
    const [fetchHint, setFetchHint] = useState<string | null>(null);

    const loadNotifications = useCallback(async () => {
        if (!user?.id) {
            setItems([]);
            setFetchHint(null);
            setLoading(false);
            setRefreshing(false);
            return;
        }
        try {
            const data = await notificationService.getMyNotifications(user.id, filter === 'unread');
            setItems(data);
            setFetchHint(
                data.length === 0
                    ? 'No alerts yet. Assignments and test pushes appear here when WFMBackend and Postgres are running.'
                    : null,
            );
            await refreshUnreadCount();
        } catch {
            setFetchHint('Could not load alerts from the server. Pull to refresh after WFMBackend and Postgres are up.');
        } finally {
            setLoading(false);
            setRefreshing(false);
        }
    }, [filter, refreshUnreadCount, user?.id]);

    useEffect(() => {
        setLoading(true);
        loadNotifications();
    }, [loadNotifications]);

    useFocusEffect(
        useCallback(() => {
            loadNotifications();
        }, [loadNotifications]),
    );

    const onRefresh = () => {
        setRefreshing(true);
        loadNotifications();
    };

    const markAsRead = async (id: string) => {
        setItems((prev) => prev.map((n) => (n.id === id ? { ...n, read: true } : n)));
        try {
            await notificationService.markRead(id, user?.id);
        } catch {
            // Keep optimistic UI during demo/offline scenarios.
        } finally {
            refreshUnreadCount();
        }
    };

    const toggleRead = async (item: Notification) => {
        const nextRead = !item.read;
        setItems((prev) => prev.map((n) => (n.id === item.id ? { ...n, read: nextRead } : n)));
        try {
            if (nextRead) {
                await notificationService.markRead(item.id, user?.id);
            } else {
                await notificationService.markUnread(item.id, user?.id);
            }
            if (filter === 'unread' && nextRead) {
                setItems((prev) => prev.filter((n) => n.id !== item.id));
            }
        } catch {
            // Keep optimistic UI during demo/offline scenarios.
        } finally {
            refreshUnreadCount();
        }
    };

    const markAllRead = async () => {
        if (!user?.id || items.length === 0) return;
        setItems((prev) => filter === 'unread' ? [] : prev.map((n) => ({ ...n, read: true })));
        try {
            await notificationService.markAllRead(user.id);
        } catch {
            // Keep optimistic UI during demo/offline scenarios.
        } finally {
            refreshUnreadCount();
        }
    };

    const clearAll = () => {
        if (!user?.id || items.length === 0) return;
        setClearPromptVisible(true);
    };

    const confirmClearAll = async () => {
        if (!user?.id) return;
        setClearPromptVisible(false);
        setItems([]);
        try {
            await notificationService.clearAll(user.id);
        } catch {
            // Keep optimistic UI during demo/offline scenarios.
        } finally {
            refreshUnreadCount();
        }
    };

    const unreadCount = items.filter((n) => !n.read).length;

    return (
        <View style={styles.screen}>
            <View style={styles.header}>
                <View style={styles.headerTop}>
                    <View>
                        <Text style={styles.title}>Notifications</Text>
                        <Text style={styles.subtitle}>{unreadCount} unread</Text>
                    </View>
                    <TouchableOpacity style={styles.clearButton} onPress={clearAll} disabled={items.length === 0}>
                        <Text style={[styles.clearButtonText, items.length === 0 && styles.disabledText]}>Clear All</Text>
                    </TouchableOpacity>
                </View>
                <View style={styles.toolbar}>
                    {(['all', 'unread'] as const).map((mode) => (
                        <TouchableOpacity
                            key={mode}
                            style={[styles.filterButton, filter === mode && styles.filterButtonActive]}
                            onPress={() => setFilter(mode)}
                        >
                            <Text style={[styles.filterText, filter === mode && styles.filterTextActive]}>
                                {mode === 'all' ? 'All' : 'Unread'}
                            </Text>
                        </TouchableOpacity>
                    ))}
                    <TouchableOpacity style={styles.markAllButton} onPress={markAllRead} disabled={unreadCount === 0}>
                        <Text style={[styles.markAllText, unreadCount === 0 && styles.disabledText]}>Mark all read</Text>
                    </TouchableOpacity>
                </View>
            </View>

            {loading ? (
                <View style={styles.centered}>
                    <ActivityIndicator size="large" color="#F97316" />
                </View>
            ) : (
                <FlatList
                    data={items}
                    keyExtractor={(item) => item.id}
                    refreshControl={
                        <RefreshControl refreshing={refreshing} onRefresh={onRefresh} tintColor="#F97316" />
                    }
                    contentContainerStyle={{ padding: 16, paddingBottom: 40 }}
                    renderItem={({ item }) => (
                        <TouchableOpacity
                            style={[styles.card, !item.read && styles.cardUnread]}
                            activeOpacity={0.85}
                            onPress={() => { if (!item.read) markAsRead(item.id); }}
                        >
                            <View style={styles.cardHeader}>
                                <Text style={styles.cardTitle} numberOfLines={1}>
                                    {formatNotificationTitle(item)}
                                </Text>
                                {!item.read ? <View style={styles.unreadDot} /> : null}
                            </View>
                            <Text style={styles.cardMessage}>{item.message || 'No message'}</Text>
                            <View style={styles.cardFooter}>
                                <Text style={styles.cardMeta}>{formatWhen(item.createdAt)}</Text>
                                <TouchableOpacity style={styles.readToggle} onPress={() => toggleRead(item)}>
                                    <Text style={styles.readToggleText}>{item.read ? 'Mark unread' : 'Mark read'}</Text>
                                </TouchableOpacity>
                            </View>
                        </TouchableOpacity>
                    )}
                    ListEmptyComponent={
                        <View style={styles.centered}>
                            <Ionicons name="notifications-outline" size={48} color="#D1D5DB" />
                            <Text style={styles.emptyText}>No notifications yet</Text>
                            {fetchHint ? (
                                <Text style={styles.emptyHint}>{fetchHint}</Text>
                            ) : null}
                        </View>
                    }
                />
            )}

            <Modal visible={clearPromptVisible} transparent animationType="fade" onRequestClose={() => setClearPromptVisible(false)}>
                <View style={styles.dialogOverlay}>
                    <View style={styles.dialogCard}>
                        <View style={styles.dialogIcon}>
                            <Ionicons name="trash-outline" size={22} color="#F97316" />
                        </View>
                        <Text style={styles.dialogTitle}>Clear notifications</Text>
                        <Text style={styles.dialogMessage}>Remove all notifications from Alerts?</Text>
                        <View style={styles.dialogActions}>
                            <Pressable style={styles.dialogSecondaryButton} onPress={() => setClearPromptVisible(false)}>
                                <Text style={styles.dialogSecondaryText}>Cancel</Text>
                            </Pressable>
                            <Pressable style={styles.dialogPrimaryButton} onPress={confirmClearAll}>
                                <Text style={styles.dialogPrimaryText}>Clear All</Text>
                            </Pressable>
                        </View>
                    </View>
                </View>
            </Modal>
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: {
        paddingTop: 56,
        paddingHorizontal: 20,
        paddingBottom: 16,
        backgroundColor: '#fff',
        borderBottomWidth: 1,
        borderBottomColor: '#F3F4F6',
    },
    headerTop: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
    title: { fontSize: 24, fontWeight: '800', color: '#111827' },
    subtitle: { marginTop: 2, fontSize: 13, color: '#6B7280' },
    toolbar: { flexDirection: 'row', alignItems: 'center', gap: 8, marginTop: 14 },
    filterButton: { paddingHorizontal: 14, paddingVertical: 8, borderRadius: 10, backgroundColor: '#F3F4F6' },
    filterButtonActive: { backgroundColor: '#F97316' },
    filterText: { fontSize: 13, fontWeight: '700', color: '#6B7280' },
    filterTextActive: { color: '#fff' },
    markAllButton: { marginLeft: 'auto', paddingVertical: 8 },
    markAllText: { fontSize: 13, fontWeight: '700', color: '#F97316' },
    clearButton: { paddingVertical: 8, paddingLeft: 12 },
    clearButtonText: { fontSize: 13, fontWeight: '700', color: '#EF4444' },
    disabledText: { color: '#D1D5DB' },
    centered: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingTop: 60 },
    emptyText: { marginTop: 12, fontSize: 16, color: '#9CA3AF' },
    emptyHint: { marginTop: 10, fontSize: 13, color: '#9CA3AF', textAlign: 'center', lineHeight: 18, paddingHorizontal: 24 },
    card: {
        backgroundColor: '#fff',
        borderRadius: 12,
        padding: 14,
        marginBottom: 10,
        borderWidth: 1,
        borderColor: '#F3F4F6',
    },
    cardUnread: {
        borderColor: '#FDBA74',
        backgroundColor: '#FFFBF5',
    },
    cardHeader: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
    cardTitle: { flex: 1, marginRight: 8, fontSize: 14, fontWeight: '700', color: '#111827' },
    unreadDot: { width: 8, height: 8, borderRadius: 4, backgroundColor: '#F97316' },
    cardMessage: { marginTop: 6, fontSize: 13, color: '#374151', lineHeight: 18 },
    cardFooter: { marginTop: 8, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: 10 },
    cardMeta: { flex: 1, fontSize: 11, color: '#9CA3AF' },
    readToggle: { paddingVertical: 4, paddingLeft: 8 },
    readToggleText: { fontSize: 12, fontWeight: '700', color: '#F97316' },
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
