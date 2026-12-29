// Task List Screen — My Tasks + Unassigned
import React, { useCallback, useEffect, useState } from 'react';
import {
    View, Text, StyleSheet, FlatList, TouchableOpacity,
    RefreshControl, Alert, ActivityIndicator, TextInput, Modal,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useNavigation } from '@react-navigation/native';
import { Task, TaskStatus } from '../../../domain/entities/Task';
import { taskService } from '../../../data/api/taskService';
import { mockTaskService } from '../../../data/mock/MockTaskService';
import { isMockMode } from '../../../data/api/apiClient';
import { resolveTechnicianTaskId } from '../../../data/api/technicianIdentity';
import { useAuth } from '../../navigation/AuthContext';

const STATUS_COLORS: Record<string, { bg: string; text: string }> = {
    unassigned: { bg: '#F3F4F6', text: '#6B7280' },
    assigned: { bg: '#EEF2FF', text: '#6366F1' },
    accepted: { bg: '#ECFDF5', text: '#10B981' },
    rejected: { bg: '#FEF2F2', text: '#EF4444' },
    scheduled: { bg: '#EEF2FF', text: '#8B5CF6' },
    pending: { bg: '#FFF7ED', text: '#F97316' },
    ready: { bg: '#EEF2FF', text: '#6366F1' },
    traveling: { bg: '#E0F2FE', text: '#0284C7' },
    arrived: { bg: '#CCFBF1', text: '#0F766E' },
    in_progress: { bg: '#FFF7ED', text: '#F97316' },
    on_hold: { bg: '#FFFBEB', text: '#F59E0B' },
    completed: { bg: '#ECFDF5', text: '#10B981' },
    failed: { bg: '#FEF2F2', text: '#EF4444' },
    cancelled: { bg: '#F3F4F6', text: '#6B7280' },
};

const PRIORITY_DOT: Record<string, string> = {
    urgent: '#EF4444', critical: '#EF4444', high: '#F97316', medium: '#F59E0B', low: '#10B981',
};

function StatusBadge({ status }: { status: string }) {
    const c = STATUS_COLORS[status] ?? STATUS_COLORS.assigned;
    const label = status === 'accepted' ? 'assigned' : status;
    return (
        <View style={[styles.badge, { backgroundColor: c.bg }]}>
            <Text style={[styles.badgeText, { color: c.text }]}>{label.replace(/_/g, ' ')}</Text>
        </View>
    );
}

function TaskCard({ task, onPress, onStatusChange }: {
    task: Task;
    onPress: () => void;
    onStatusChange: (id: string, status: TaskStatus) => void;
}) {
    const [menuOpen, setMenuOpen] = useState(false);
    const [acceptedActionDone, setAcceptedActionDone] = useState(task.status === 'accepted');
    const quickActions: { label: string; status: TaskStatus; icon: string }[] = [
        { label: 'Accept', status: 'assigned', icon: 'checkmark-circle-outline' },
        { label: 'Traveling', status: 'traveling', icon: 'car-outline' },
        { label: 'Arrived', status: 'arrived', icon: 'location-outline' },
        { label: 'Start', status: 'in_progress', icon: 'play-outline' },
        { label: 'On Hold', status: 'on_hold', icon: 'pause-outline' },
        { label: 'Complete', status: 'completed', icon: 'checkmark-done-outline' },
        { label: 'Reject', status: 'rejected', icon: 'close-circle-outline' },
    ];

    const isActionDisabled = (action: { label: string; status: TaskStatus }) =>
        (action.label === 'Accept' && (task.status !== 'assigned' || acceptedActionDone)) ||
        (action.label === 'Traveling' && !(
            (task.status === 'assigned' && acceptedActionDone)
            || task.status === 'accepted'
            || task.status === 'on_hold'
        )) ||
        (action.label === 'Arrived' && task.status !== 'traveling' && !(
            (task.status === 'assigned' && acceptedActionDone)
            || task.status === 'accepted'
            || task.status === 'on_hold'
        )) ||
        (action.label === 'Start' && !(
            (task.status === 'assigned' && acceptedActionDone)
            || task.status === 'on_hold'
            || task.status === 'accepted'
            || task.status === 'traveling'
            || task.status === 'arrived'
        )) ||
        (action.label === 'On Hold' && !(
            task.status === 'in_progress'
            || task.status === 'traveling'
            || task.status === 'arrived'
        )) ||
        (action.label === 'Complete' && task.status !== 'in_progress' && task.status !== 'on_hold') ||
        (action.label === 'Reject' && task.status === 'completed');

    const handleActionPress = (action: { label: string; status: TaskStatus }) => {
        if (action.label === 'Accept') {
            setAcceptedActionDone(true);
        }
        if (
            action.status === 'traveling'
            || action.status === 'arrived'
            || action.status === 'in_progress'
            || action.status === 'on_hold'
        ) {
            setAcceptedActionDone(true);
        }
        if (action.status === 'rejected' || action.status === 'completed') {
            setAcceptedActionDone(false);
        }
        onStatusChange(task.id, action.status);
        setMenuOpen(false);
    };

    return (
        <TouchableOpacity style={styles.card} onPress={onPress} activeOpacity={0.8}>
            <View style={styles.cardHeader}>
                <View style={styles.cardTitleRow}>
                    <View style={[styles.priorityDot, { backgroundColor: PRIORITY_DOT[task.priority] ?? '#9CA3AF' }]} />
                    <Text style={styles.cardTitle} numberOfLines={1}>{task.title}</Text>
                </View>
                <StatusBadge status={task.status} />
            </View>

            {task.externalOrderId || task.orderId ? (
                <Text style={styles.cardDesc} numberOfLines={1}>
                    Work order {task.externalOrderId ?? task.orderId}
                </Text>
            ) : null}
            {task.description ? <Text style={styles.cardDesc} numberOfLines={2}>{task.description}</Text> : null}

            {(task.requiredSkills ?? []).length > 0 ? (
                <View style={styles.skillsRow}>
                    <Ionicons name="build-outline" size={12} color="#F97316" style={{ marginRight: 4 }} />
                    {task.requiredSkills!.slice(0, 4).map(s => (
                        <View key={s} style={styles.skillChip}><Text style={styles.skillChipText}>{s}</Text></View>
                    ))}
                    {task.requiredSkills!.length > 4 ? <Text style={styles.skillMore}>+{task.requiredSkills!.length - 4}</Text> : null}
                </View>
            ) : null}

            <View style={styles.cardFooter}>
                <View style={styles.metaRow}>
                    {task.scheduledStart ? (
                        <View style={styles.metaItem}>
                            <Ionicons name="calendar-outline" size={12} color="#9CA3AF" />
                            <Text style={styles.metaText}>{new Date(task.scheduledStart).toLocaleDateString()}</Text>
                        </View>
                    ) : null}
                    {task.location?.address ? (
                        <View style={styles.metaItem}>
                            <Ionicons name="location-outline" size={12} color="#9CA3AF" />
                            <Text style={styles.metaText} numberOfLines={1}>{task.location.address}</Text>
                        </View>
                    ) : null}
                    {task.technicianName ? (
                        <View style={styles.metaItem}>
                            <Ionicons name="person-outline" size={12} color="#9CA3AF" />
                            <Text style={styles.metaText}>{task.technicianName}</Text>
                        </View>
                    ) : null}
                    {(task.attachments ?? []).length > 0 ? (
                        <View style={styles.metaItem}>
                            <Ionicons name="attach-outline" size={12} color="#6366F1" />
                            <Text style={[styles.metaText, { color: '#6366F1' }]}>{task.attachments!.length}</Text>
                        </View>
                    ) : null}
                    {task.outputNotes ? (
                        <View style={styles.metaItem}>
                            <Ionicons name="chatbubble-outline" size={12} color="#10B981" />
                            <Text style={[styles.metaText, { color: '#10B981' }]}>Notes</Text>
                        </View>
                    ) : null}
                </View>
                <TouchableOpacity style={styles.actionBtn} onPress={() => setMenuOpen(true)}>
                    <Ionicons name="ellipsis-horizontal" size={16} color="#F97316" />
                </TouchableOpacity>
            </View>

            <Modal visible={menuOpen} transparent animationType="slide" onRequestClose={() => setMenuOpen(false)}>
                <TouchableOpacity style={styles.overlay} onPress={() => setMenuOpen(false)}>
                    <View style={styles.actionSheet}>
                        <Text style={styles.actionSheetTitle}>Update Task Status</Text>
                        {quickActions.map((a) => {
                            const disabled = isActionDisabled(a);
                            return (
                                <TouchableOpacity
                                    key={a.label}
                                    style={[styles.actionSheetItem, disabled && styles.actionSheetItemDisabled]}
                                    onPress={() => handleActionPress(a)}
                                    disabled={disabled}
                                >
                                    <Ionicons name={a.icon as any} size={18} color={disabled ? '#9CA3AF' : '#374151'} style={{ marginRight: 10 }} />
                                    <Text style={[styles.actionSheetText, disabled && styles.actionSheetTextDisabled]}>{a.label}</Text>
                                </TouchableOpacity>
                            );
                        })}
                        <TouchableOpacity style={styles.actionSheetCancel} onPress={() => setMenuOpen(false)}>
                            <Text style={styles.actionSheetCancelText}>Cancel</Text>
                        </TouchableOpacity>
                    </View>
                </TouchableOpacity>
            </Modal>
        </TouchableOpacity>
    );
}

// ─── Main Screen ───────────────────────────────────────────────────────────────
export default function TaskListScreen() {
    const { user } = useAuth();
    const navigation = useNavigation<any>();

    const [activeTab, setActiveTab] = useState<'mine' | 'unassigned'>('mine');
    const [tasks, setTasks] = useState<Task[]>([]);
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [search, setSearch] = useState('');

    const loadTasks = useCallback(async () => {
        try {
            let t: Task[];
            if (activeTab === 'mine') {
                const technicianId = await resolveTechnicianTaskId(user);
                t = isMockMode()
                    ? await mockTaskService.getMyTasks(technicianId)
                    : await taskService.getMyTasks(technicianId);
            } else {
                t = isMockMode()
                    ? await mockTaskService.getUnassignedTasks()
                    : await taskService.getUnassignedTasks(user?.skills);
            }
            setTasks(t);
        } catch (e) {
            console.warn('Failed to load tasks', e);
            setTasks([]);
            Alert.alert('Unable to load tasks', 'Could not reach wfmServices. Please check backend connectivity and try again.');
        } finally {
            setLoading(false);
            setRefreshing(false);
        }
    }, [activeTab, user, user?.skills]);

    useEffect(() => { setLoading(true); loadTasks(); }, [loadTasks]);

    const handleRefresh = () => { setRefreshing(true); loadTasks(); };

    const handleStatusChange = async (taskId: string, status: TaskStatus) => {
        setTasks((prev) => prev.map((t) => t.id === taskId ? { ...t, status } : t));
        if (isMockMode()) return;
        try {
            if (status === 'completed') {
                await taskService.completeTask(taskId);
            } else {
                await taskService.updateTaskStatus(taskId, status);
            }
        } catch {
            Alert.alert('Update failed', 'Could not update task status in wfmServices.');
            await loadTasks();
        }
    };

    const filteredTasks = tasks.filter((t) =>
        t.title.toLowerCase().includes(search.toLowerCase()) ||
        (t.description ?? '').toLowerCase().includes(search.toLowerCase()) ||
        (t.location?.address ?? '').toLowerCase().includes(search.toLowerCase())
    );

    return (
        <View style={styles.screen}>
            <View style={styles.header}>
                <View>
                    <Text style={styles.headerTitle}>Tasks</Text>
                    <Text style={styles.headerSub}>Welcome, {user?.name ?? 'User'}</Text>
                </View>
                <View style={styles.headerRight}>
                    <View style={styles.countBadge}>
                        <Text style={styles.countText}>{tasks.length}</Text>
                    </View>
                </View>
            </View>

            <View style={styles.searchWrapper}>
                <Ionicons name="search-outline" size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                <TextInput
                    style={styles.searchInput}
                    placeholder="Search tasks, description, location..."
                    placeholderTextColor="#9CA3AF"
                    value={search}
                    onChangeText={setSearch}
                />
                {search ? (
                    <TouchableOpacity onPress={() => setSearch('')}>
                        <Ionicons name="close-circle" size={18} color="#9CA3AF" />
                    </TouchableOpacity>
                ) : null}
            </View>

            <View style={styles.tabRow}>
                {(['mine', 'unassigned'] as const).map((tab) => (
                    <TouchableOpacity
                        key={tab}
                        style={[styles.tab, activeTab === tab && styles.tabActive]}
                        onPress={() => setActiveTab(tab)}
                    >
                        <Ionicons
                            name={tab === 'mine' ? 'clipboard-outline' : 'lock-open-outline'}
                            size={14}
                            color={activeTab === tab ? '#111827' : '#6B7280'}
                            style={{ marginRight: 4 }}
                        />
                        <Text style={[styles.tabText, activeTab === tab && styles.tabTextActive]}>
                            {tab === 'mine' ? 'My Tasks' : 'Unassigned'}
                        </Text>
                    </TouchableOpacity>
                ))}
            </View>

            {loading ? (
                <View style={styles.centered}>
                    <ActivityIndicator size="large" color="#F97316" />
                </View>
            ) : (
                <FlatList
                    data={filteredTasks}
                    keyExtractor={(item) => item.id}
                    renderItem={({ item }) => (
                        <TaskCard
                            task={item}
                            onPress={() => navigation.navigate('TaskDetail', { task: item })}
                            onStatusChange={handleStatusChange}
                        />
                    )}
                    ListEmptyComponent={
                        <View style={styles.centered}>
                            <Ionicons name="clipboard-outline" size={48} color="#D1D5DB" />
                            <Text style={styles.emptyText}>
                                {activeTab === 'mine' ? 'No tasks assigned to you' : 'No unassigned tasks available'}
                            </Text>
                        </View>
                    }
                    refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} tintColor="#F97316" />}
                    contentContainerStyle={{ padding: 16, paddingBottom: 80 }}
                />
            )}
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 20, paddingTop: 56, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    headerTitle: { fontSize: 24, fontWeight: '800', color: '#111827' },
    headerSub: { fontSize: 13, color: '#6B7280', marginTop: 2 },
    headerRight: { flexDirection: 'row', gap: 8 },
    countBadge: { backgroundColor: '#F97316', borderRadius: 12, paddingHorizontal: 10, paddingVertical: 4 },
    countText: { fontSize: 13, fontWeight: '700', color: '#fff' },
    searchWrapper: { flexDirection: 'row', alignItems: 'center', backgroundColor: '#fff', margin: 16, marginBottom: 8, borderRadius: 12, paddingHorizontal: 14, height: 44, borderWidth: 1, borderColor: '#E5E7EB' },
    searchInput: { flex: 1, fontSize: 14, color: '#111827' },
    tabRow: { flexDirection: 'row', marginHorizontal: 16, marginBottom: 8, backgroundColor: '#F3F4F6', borderRadius: 10, padding: 3 },
    tab: { flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', paddingVertical: 8, borderRadius: 8 },
    tabActive: { backgroundColor: '#fff', shadowColor: '#000', shadowOpacity: 0.06, shadowRadius: 4, elevation: 2 },
    tabText: { fontSize: 13, color: '#6B7280', fontWeight: '500' },
    tabTextActive: { color: '#111827', fontWeight: '700' },
    card: { backgroundColor: '#fff', borderRadius: 14, padding: 14, marginBottom: 10, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    cardHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 },
    cardTitleRow: { flexDirection: 'row', alignItems: 'center', flex: 1 },
    priorityDot: { width: 8, height: 8, borderRadius: 4, marginRight: 8 },
    cardTitle: { fontSize: 15, fontWeight: '700', color: '#111827', flex: 1 },
    cardDesc: { fontSize: 13, color: '#6B7280', lineHeight: 18, marginBottom: 8 },
    skillsRow: { flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap', gap: 4, marginBottom: 8 },
    skillChip: { backgroundColor: '#FFF7ED', borderRadius: 6, paddingHorizontal: 7, paddingVertical: 2 },
    skillChipText: { fontSize: 10, fontWeight: '600', color: '#F97316' },
    skillMore: { fontSize: 10, fontWeight: '600', color: '#9CA3AF', marginLeft: 2 },
    cardFooter: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
    metaRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 10, flex: 1 },
    metaItem: { flexDirection: 'row', alignItems: 'center', gap: 4 },
    metaText: { fontSize: 11, color: '#9CA3AF' },
    actionBtn: { width: 32, height: 32, borderRadius: 16, backgroundColor: '#FFF7ED', alignItems: 'center', justifyContent: 'center' },
    badge: { borderRadius: 6, paddingHorizontal: 8, paddingVertical: 3 },
    badgeText: { fontSize: 11, fontWeight: '600', textTransform: 'capitalize' },
    overlay: { flex: 1, backgroundColor: 'rgba(0,0,0,0.5)', justifyContent: 'flex-end' },
    actionSheet: { backgroundColor: '#fff', borderTopLeftRadius: 20, borderTopRightRadius: 20, padding: 20 },
    actionSheetTitle: { fontSize: 15, fontWeight: '700', color: '#111827', marginBottom: 16 },
    actionSheetItem: { flexDirection: 'row', alignItems: 'center', paddingVertical: 14, borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    actionSheetItemDisabled: { opacity: 0.55 },
    actionSheetText: { fontSize: 15, color: '#374151' },
    actionSheetTextDisabled: { color: '#9CA3AF' },
    actionSheetCancel: { paddingVertical: 14, alignItems: 'center' },
    actionSheetCancelText: { fontSize: 15, color: '#EF4444', fontWeight: '600' },
    centered: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingTop: 60 },
    emptyText: { fontSize: 16, color: '#9CA3AF', marginTop: 12, textAlign: 'center' },
});
