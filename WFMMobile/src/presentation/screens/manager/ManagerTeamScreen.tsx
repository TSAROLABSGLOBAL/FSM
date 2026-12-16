// Manager — Team Management Screen
// Real vendor_service API with mock fallback. Assign/reassign/reopen tasks, ratings, CRUD.

import React, { useCallback, useEffect, useState } from 'react';
import {
    View, Text, StyleSheet, FlatList, TouchableOpacity,
    RefreshControl, Alert, ActivityIndicator, TextInput, Modal, ScrollView, Linking, Switch,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { User, ScheduleSlot } from '../../../domain/entities/User';
import { Task, TaskStatus } from '../../../domain/entities/Task';
import { vendorService } from '../../../data/api/vendorService';
import { taskService } from '../../../data/api/taskService';
import { mockUserService } from '../../../data/mock/MockUserService';
import { mockTaskService } from '../../../data/mock/MockTaskService';
import { isMockMode } from '../../../data/api/apiClient';
import { useAuth } from '../../navigation/AuthContext';

const DAY_NAMES = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const DEFAULT_SCHEDULE: ScheduleSlot[] = [
    { dayOfWeek: 1, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 2, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 3, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 4, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 5, startTime: '08:00', endTime: '17:00' },
];

function TechnicianCard({ tech, onEdit, onDelete, onViewTasks, onCall, onRate }: {
    tech: User;
    onEdit: (u: User) => void;
    onDelete: (u: User) => void;
    onViewTasks: (u: User) => void;
    onCall: (u: User) => void;
    onRate: (u: User) => void;
}) {
    const statusColor = tech.status === 'active' ? '#10B981' : '#6B7280';
    const taskLoad = tech.currentTaskCount != null && tech.maxConcurrentTasks
        ? `${tech.currentTaskCount}/${tech.maxConcurrentTasks}`
        : '—';

    const isDisabled = tech.status === 'inactive';
    return (
        <View style={[styles.card, isDisabled && { opacity: 0.6, borderWidth: 1, borderColor: '#E5E7EB' }]}>
            <View style={styles.cardHeader}>
                <View style={[styles.avatarSmall, { backgroundColor: tech.status === 'active' ? '#F97316' : '#9CA3AF' }]}>
                    <Text style={styles.avatarSmallText}>{tech.name.charAt(0).toUpperCase()}</Text>
                </View>
                <View style={styles.cardInfo}>
                    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                        <Text style={[styles.cardName, isDisabled && { color: '#9CA3AF' }]} numberOfLines={1}>{tech.name}</Text>
                        {isDisabled ? (
                            <View style={{ backgroundColor: '#FEF2F2', borderRadius: 4, paddingHorizontal: 6, paddingVertical: 1 }}>
                                <Text style={{ fontSize: 9, fontWeight: '700', color: '#EF4444' }}>Disabled</Text>
                            </View>
                        ) : null}
                    </View>
                    <Text style={styles.cardEmail} numberOfLines={1}>{tech.email}</Text>
                </View>
                <View style={[styles.statusDot, { backgroundColor: statusColor }]} />
            </View>

            <View style={styles.statsRow}>
                <View style={styles.statBox}>
                    <Text style={styles.statValue}>{taskLoad}</Text>
                    <Text style={styles.statLabel}>Tasks</Text>
                </View>
                <View style={styles.statBox}>
                    <Text style={styles.statValue}>{tech.experienceYears ?? '—'}</Text>
                    <Text style={styles.statLabel}>Yrs Exp</Text>
                </View>
                <View style={styles.statBox}>
                    <Text style={styles.statValue}>{(tech.skills ?? []).length}</Text>
                    <Text style={styles.statLabel}>Skills</Text>
                </View>
            </View>

            {(tech.skills ?? []).length > 0 ? (
                <View style={styles.skillsRow}>
                    {tech.skills!.map((s) => (
                        <View key={s} style={styles.skillTag}>
                            <Text style={styles.skillTagText}>{s}</Text>
                        </View>
                    ))}
                </View>
            ) : null}

            <View style={styles.cardActions}>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onViewTasks(tech)}>
                    <Ionicons name="clipboard-outline" size={14} color="#F97316" />
                    <Text style={[styles.actionBtnSmallText, { color: '#F97316' }]}>Tasks</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onEdit(tech)}>
                    <Ionicons name="create-outline" size={14} color="#6366F1" />
                    <Text style={[styles.actionBtnSmallText, { color: '#6366F1' }]}>Edit</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onCall(tech)}>
                    <Ionicons name="call-outline" size={14} color="#10B981" />
                    <Text style={[styles.actionBtnSmallText, { color: '#10B981' }]}>Call</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onRate(tech)}>
                    <Ionicons name="star-outline" size={14} color="#F59E0B" />
                    <Text style={[styles.actionBtnSmallText, { color: '#F59E0B' }]}>Rate</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onDelete(tech)}>
                    <Ionicons name="trash-outline" size={14} color="#EF4444" />
                </TouchableOpacity>
            </View>
        </View>
    );
}

// ─── Add/Edit Technician Modal ─────────────────────────────────────────────
function TechFormModal({ visible, tech, vendorId, onClose, onSave }: {
    visible: boolean; tech: User | null; vendorId: string;
    onClose: () => void; onSave: (data: Partial<User>) => void;
}) {
    const [name, setName] = useState('');
    const [email, setEmail] = useState('');
    const [phone, setPhone] = useState('');
    const [skills, setSkills] = useState('');
    const [address, setAddress] = useState('');
    const [maxTasks, setMaxTasks] = useState('5');
    const [expYears, setExpYears] = useState('0');
    const [status, setStatus] = useState<'active' | 'inactive'>('active');
    const [schedule, setSchedule] = useState<ScheduleSlot[]>(DEFAULT_SCHEDULE);

    useEffect(() => {
        if (visible) {
            setName(tech?.name ?? ''); setEmail(tech?.email ?? '');
            setPhone(tech?.phone ?? ''); setSkills((tech?.skills ?? []).join(', '));
            setAddress(tech?.address ?? ''); setMaxTasks(String(tech?.maxConcurrentTasks ?? 5));
            setExpYears(String(tech?.experienceYears ?? 0)); setStatus(tech?.status ?? 'active');
            setSchedule(tech?.schedule ?? DEFAULT_SCHEDULE);
        }
    }, [visible, tech]);

    const toggleDay = (day: number) => {
        const exists = schedule.find(s => s.dayOfWeek === day);
        if (exists) setSchedule(schedule.filter(s => s.dayOfWeek !== day));
        else setSchedule([...schedule, { dayOfWeek: day, startTime: '08:00', endTime: '17:00' }].sort((a, b) => a.dayOfWeek - b.dayOfWeek));
    };

    const updateTime = (day: number, field: 'startTime' | 'endTime', value: string) => {
        setSchedule(schedule.map(s => s.dayOfWeek === day ? { ...s, [field]: value } : s));
    };

    const handleSave = () => {
        if (!name.trim() || !email.trim()) return Alert.alert('Required', 'Name and email are required.');
        onSave({
            name: name.trim(), email: email.trim(), phone: phone.trim() || undefined,
            role: 'technician', vendorId,
            skills: skills.split(',').map((s) => s.trim()).filter(Boolean),
            address: address.trim() || undefined,
            maxConcurrentTasks: parseInt(maxTasks, 10) || 5,
            experienceYears: parseInt(expYears, 10) || 0,
            status, schedule,
        });
    };

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle}>{tech ? 'Edit Technician' : 'Add Technician'}</Text>
                    <TouchableOpacity onPress={handleSave}><Text style={styles.saveText}>Save</Text></TouchableOpacity>
                </View>
                <ScrollView contentContainerStyle={styles.modalBody} keyboardShouldPersistTaps="handled">
                    {[
                        { label: 'Full Name', value: name, setter: setName, icon: 'person-outline' },
                        { label: 'Email', value: email, setter: setEmail, icon: 'mail-outline', keyboard: 'email-address' as const },
                        { label: 'Phone', value: phone, setter: setPhone, icon: 'call-outline', keyboard: 'phone-pad' as const },
                        { label: 'Address', value: address, setter: setAddress, icon: 'location-outline' },
                        { label: 'Skills (comma-separated)', value: skills, setter: setSkills, icon: 'build-outline' },
                        { label: 'Max Concurrent Tasks', value: maxTasks, setter: setMaxTasks, icon: 'layers-outline', keyboard: 'number-pad' as const },
                        { label: 'Experience (years)', value: expYears, setter: setExpYears, icon: 'ribbon-outline', keyboard: 'number-pad' as const },
                    ].map(({ label, value, setter, icon, keyboard }) => (
                        <View key={label} style={styles.formGroup}>
                            <Text style={styles.formLabel}>{label}</Text>
                            <View style={styles.formInputWrap}>
                                <Ionicons name={icon as any} size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                                <TextInput style={styles.formInput} value={value} onChangeText={setter} placeholder={label} placeholderTextColor="#9CA3AF" keyboardType={keyboard} autoCapitalize="none" />
                            </View>
                        </View>
                    ))}
                    <View style={styles.formGroup}>
                        <Text style={styles.formLabel}>Status</Text>
                        <View style={styles.chipRow}>
                            {(['active', 'inactive'] as const).map((s) => (
                                <TouchableOpacity key={s} style={[styles.chip, status === s && styles.chipActive]} onPress={() => setStatus(s)}>
                                    <Text style={[styles.chipText, status === s && styles.chipTextActive]}>{s}</Text>
                                </TouchableOpacity>
                            ))}
                        </View>
                    </View>

                    {/* Work Schedule */}
                    <Text style={[styles.formLabel, { marginTop: 8, marginBottom: 12, fontSize: 14, fontWeight: '700' }]}>Work Schedule</Text>
                    {DAY_NAMES.map((dayName, idx) => {
                        const slot = schedule.find(s => s.dayOfWeek === idx);
                        const isActive = !!slot;
                        return (
                            <View key={idx} style={styles.scheduleDay}>
                                <View style={styles.scheduleDayHeader}>
                                    <Text style={[styles.scheduleDayName, isActive && styles.scheduleDayNameActive]}>{dayName}</Text>
                                    <Switch value={isActive} onValueChange={() => toggleDay(idx)}
                                        trackColor={{ false: '#E5E7EB', true: '#FDBA74' }} thumbColor={isActive ? '#F97316' : '#f4f3f4'} />
                                </View>
                                {isActive ? (
                                    <View style={styles.scheduleTimeRow}>
                                        <View style={{ flex: 1 }}>
                                            <Text style={styles.scheduleTimeLabel}>Start</Text>
                                            <TextInput style={styles.scheduleTimeInput} value={slot!.startTime}
                                                onChangeText={v => updateTime(idx, 'startTime', v)} placeholder="08:00" placeholderTextColor="#D1D5DB" />
                                        </View>
                                        <Ionicons name="arrow-forward" size={14} color="#9CA3AF" />
                                        <View style={{ flex: 1 }}>
                                            <Text style={styles.scheduleTimeLabel}>End</Text>
                                            <TextInput style={styles.scheduleTimeInput} value={slot!.endTime}
                                                onChangeText={v => updateTime(idx, 'endTime', v)} placeholder="17:00" placeholderTextColor="#D1D5DB" />
                                        </View>
                                    </View>
                                ) : null}
                            </View>
                        );
                    })}
                </ScrollView>
            </View>
        </Modal>
    );
}

// ─── Technician Tasks Modal (Override + Assign/Reassign/Reopen) ─────────────
function TechTasksModal({ visible, tech, allTechnicians, onClose }: {
    visible: boolean; tech: User | null; allTechnicians: User[]; onClose: () => void;
}) {
    const [tasks, setTasks] = useState<Task[]>([]);
    const [loading, setLoading] = useState(false);
    const [reassignTarget, setReassignTarget] = useState<{ taskId: string; visible: boolean }>({ taskId: '', visible: false });

    useEffect(() => {
        if (visible && tech) {
            setLoading(true);
            const fetchTasks = isMockMode()
                ? mockTaskService.getMyTasks(tech.id)
                : taskService.getMyTasks(tech.id).catch(() => mockTaskService.getMyTasks(tech.id));
            fetchTasks.then(setTasks).finally(() => setLoading(false));
        }
    }, [visible, tech]);

    const handleStatusOverride = async (taskId: string, status: TaskStatus) => {
        if (!isMockMode()) {
            try {
                if (status === 'in_progress') {
                    await taskService.reopenTask(taskId);
                } else if (status === 'completed') {
                    await taskService.completeTask(taskId);
                } else {
                    await taskService.updateTaskStatus(taskId, status);
                }
            } catch {
                Alert.alert('Offline', 'Change saved locally.');
            }
        }
        setTasks((prev) => prev.map((t) => t.id === taskId ? { ...t, status } : t));
        Alert.alert('Updated', `Task status changed to ${status.replace(/_/g, ' ')}`);
    };

    const handleUnassign = (taskId: string) => {
        Alert.alert(
            'Unassign task',
            'Return this task to the unassigned pool? Vendor capacity will be updated.',
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: 'Unassign',
                    style: 'destructive',
                    onPress: async () => {
                        try {
                            if (isMockMode()) {
                                await mockTaskService.unassignTask(taskId);
                            } else if (tech) {
                                await taskService.unassignTask(taskId, tech.id);
                            }
                            setTasks((prev) => prev.filter((t) => t.id !== taskId));
                            Alert.alert('Unassigned', 'Task returned to the unassigned list.');
                        } catch {
                            Alert.alert('Error', 'Failed to unassign task.');
                        }
                    },
                },
            ],
        );
    };

    const handleReassign = async (taskId: string, newTechId: string) => {
        try {
            if (!isMockMode()) {
                if (tech) {
                    try { await taskService.unassignTask(taskId, tech.id); } catch { /* might not be assigned in vendor svc */ }
                }
                const reassignedTask = tasks.find((t) => t.id === taskId);
                const newTech = allTechnicians.find((t) => t.id === newTechId);
                await taskService.assignTask(taskId, newTechId, {
                    taskTitle: reassignedTask?.title,
                    message: `Task reassigned to ${newTech?.name ?? 'you'}`,
                });
            }
            setTasks((prev) => prev.filter((t) => t.id !== taskId));
            setReassignTarget({ taskId: '', visible: false });
            Alert.alert('Reassigned', 'Task has been reassigned.');
        } catch {
            Alert.alert('Error', 'Failed to reassign task.');
        }
    };

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle}>{tech?.name}'s Tasks</Text>
                    <View style={{ width: 24 }} />
                </View>
                {loading ? (
                    <View style={styles.centered}><ActivityIndicator size="large" color="#F97316" /></View>
                ) : (
                    <FlatList
                        data={tasks}
                        keyExtractor={(item) => item.id}
                        contentContainerStyle={{ padding: 16, paddingBottom: 40 }}
                        renderItem={({ item }) => (
                            <View style={styles.taskCard}>
                                <View style={styles.taskCardHeader}>
                                    <Text style={styles.taskCardTitle} numberOfLines={1}>{item.title}</Text>
                                    <View style={[styles.taskBadge, { backgroundColor: item.status === 'completed' ? '#ECFDF5' : '#FFF7ED' }]}>
                                        <Text style={[styles.taskBadgeText, { color: item.status === 'completed' ? '#10B981' : '#F97316' }]}>
                                            {item.status.replace(/_/g, ' ')}
                                        </Text>
                                    </View>
                                </View>
                                {item.description ? <Text style={styles.taskDesc} numberOfLines={2}>{item.description}</Text> : null}
                                <View style={styles.overrideRow}>
                                    {['in_progress', 'on_hold', 'completed'].map((s) => (
                                        <TouchableOpacity key={s} style={styles.overrideBtn} onPress={() => handleStatusOverride(item.id, s as TaskStatus)}>
                                            <Text style={styles.overrideBtnText}>{s === 'in_progress' ? 'Reopen' : s.replace(/_/g, ' ')}</Text>
                                        </TouchableOpacity>
                                    ))}
                                    <TouchableOpacity style={[styles.overrideBtn, { backgroundColor: '#EEF2FF' }]} onPress={() => setReassignTarget({ taskId: item.id, visible: true })}>
                                        <Text style={[styles.overrideBtnText, { color: '#6366F1' }]}>Reassign</Text>
                                    </TouchableOpacity>
                                    <TouchableOpacity style={[styles.overrideBtn, { backgroundColor: '#FEF2F2' }]} onPress={() => handleUnassign(item.id)}>
                                        <Text style={[styles.overrideBtnText, { color: '#EF4444' }]}>Unassign</Text>
                                    </TouchableOpacity>
                                </View>
                            </View>
                        )}
                        ListEmptyComponent={
                            <View style={styles.centered}>
                                <Ionicons name="clipboard-outline" size={48} color="#D1D5DB" />
                                <Text style={styles.emptyText}>No tasks assigned</Text>
                            </View>
                        }
                    />
                )}

                {/* Reassign picker */}
                <Modal visible={reassignTarget.visible} transparent animationType="slide" onRequestClose={() => setReassignTarget({ taskId: '', visible: false })}>
                    <TouchableOpacity style={styles.overlay} onPress={() => setReassignTarget({ taskId: '', visible: false })}>
                        <View style={styles.reassignSheet}>
                            <Text style={styles.reassignTitle}>Reassign to:</Text>
                            <ScrollView style={{ maxHeight: 300 }}>
                                {allTechnicians.filter((t) => t.id !== tech?.id && t.status === 'active').map((t) => (
                                    <TouchableOpacity key={t.id} style={styles.reassignRow} onPress={() => handleReassign(reassignTarget.taskId, t.id)}>
                                        <View style={styles.reassignAvatar}>
                                            <Text style={styles.reassignAvatarText}>{t.name.charAt(0)}</Text>
                                        </View>
                                        <View>
                                            <Text style={styles.reassignName}>{t.name}</Text>
                                            <Text style={styles.reassignMeta}>{(t.skills ?? []).join(', ')}</Text>
                                        </View>
                                    </TouchableOpacity>
                                ))}
                            </ScrollView>
                        </View>
                    </TouchableOpacity>
                </Modal>
            </View>
        </Modal>
    );
}

// ─── Main Screen ────────────────────────────────────────────────────────────
export default function ManagerTeamScreen() {
    const { user } = useAuth();
    const vendorId = user?.vendorId ?? '';
    const [technicians, setTechnicians] = useState<User[]>([]);
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [search, setSearch] = useState('');
    const [formVisible, setFormVisible] = useState(false);
    const [editingTech, setEditingTech] = useState<User | null>(null);
    const [tasksModalVisible, setTasksModalVisible] = useState(false);
    const [selectedTech, setSelectedTech] = useState<User | null>(null);

    const loadTeam = useCallback(async () => {
        try {
            if (isMockMode()) {
                const data = await mockUserService.getTechniciansByVendor(vendorId);
                setTechnicians(data);
            } else {
                try {
                    const data = await vendorService.getTechniciansByVendor(vendorId);
                    setTechnicians(data);
                } catch {
                    const data = await mockUserService.getTechniciansByVendor(vendorId);
                    setTechnicians(data);
                }
            }
        } catch { /* empty */ }
        finally { setLoading(false); setRefreshing(false); }
    }, [vendorId]);

    useEffect(() => { setLoading(true); loadTeam(); }, [loadTeam]);
    const handleRefresh = () => { setRefreshing(true); loadTeam(); };

    const handleDelete = (tech: User) => {
        const isAlreadyDisabled = tech.status === 'inactive';
        Alert.alert(
            isAlreadyDisabled ? 'Re-enable Technician' : 'Disable Technician',
            isAlreadyDisabled
                ? `Re-enable ${tech.name}? They will be able to take tasks again.`
                : `Disable ${tech.name}? They will no longer be able to take new tasks.`,
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: isAlreadyDisabled ? 'Enable' : 'Disable',
                    style: isAlreadyDisabled ? 'default' : 'destructive',
                    onPress: async () => {
                        const newStatus = isAlreadyDisabled ? 'active' : 'inactive';
                        if (isMockMode()) {
                            await mockUserService.updateUser(tech.id, { status: newStatus });
                        } else {
                            try { await vendorService.updateTechnician(tech.id, { status: newStatus }); }
                            catch { await mockUserService.updateUser(tech.id, { status: newStatus }); }
                        }
                        setTechnicians(prev => prev.map(t => t.id === tech.id ? { ...t, status: newStatus } : t));
                    },
                },
            ]
        );
    };

    const handleCall = (tech: User) => {
        if (tech.phone) {
            Linking.openURL(`tel:${tech.phone}`);
        } else {
            Alert.alert('No Phone', 'This technician has no phone number on file.');
        }
    };

    const handleRate = (tech: User) => {
        Alert.alert('Rate Technician', `Rate ${tech.name}'s work`, [
            ...([1, 2, 3, 4, 5] as const).map((r) => ({
                text: `${'★'.repeat(r)}${'☆'.repeat(5 - r)} (${r})`,
                onPress: () => Alert.alert('Rated', `${tech.name} rated ${r}/5 stars.`),
            })),
            { text: 'Cancel', style: 'cancel' as const },
        ]);
    };

    const handleSave = async (data: Partial<User>) => {
        const mock = isMockMode();
        try {
            if (editingTech) {
                if (mock) {
                    const updated = await mockUserService.updateUser(editingTech.id, data);
                    setTechnicians((prev) => prev.map((t) => t.id === editingTech.id ? updated : t));
                } else {
                    try {
                        const updated = await vendorService.updateTechnician(editingTech.id, data);
                        setTechnicians((prev) => prev.map((t) => t.id === editingTech.id ? updated : t));
                    } catch {
                        const updated = await mockUserService.updateUser(editingTech.id, data);
                        setTechnicians((prev) => prev.map((t) => t.id === editingTech.id ? updated : t));
                    }
                }
            } else {
                if (mock) {
                    const created = await mockUserService.createUser({ ...data, role: 'technician', vendorId, status: data.status ?? 'active' } as any);
                    setTechnicians((prev) => [...prev, created]);
                } else {
                    try {
                        const created = await vendorService.createTechnician({
                            name: data.name!, email: data.email!, phone: data.phone,
                            vendorId, skills: data.skills, experienceYears: data.experienceYears,
                            maxConcurrentTasks: data.maxConcurrentTasks, status: data.status,
                        });
                        setTechnicians((prev) => [...prev, created]);
                    } catch {
                        const created = await mockUserService.createUser({ ...data, role: 'technician', vendorId, status: data.status ?? 'active' } as any);
                        setTechnicians((prev) => [...prev, created]);
                    }
                }
            }
            setFormVisible(false);
        } catch (e: any) {
            Alert.alert('Error', e?.message ?? 'Failed to save');
        }
    };

    const filtered = technicians.filter((t) =>
        t.name.toLowerCase().includes(search.toLowerCase()) ||
        t.email.toLowerCase().includes(search.toLowerCase()) ||
        (t.skills ?? []).some((s) => s.toLowerCase().includes(search.toLowerCase()))
    );
    const activeCount = technicians.filter((t) => t.status === 'active').length;

    return (
        <View style={styles.screen}>
            <View style={styles.header}>
                <View>
                    <Text style={styles.headerTitle}>My Team</Text>
                    <Text style={styles.headerSub}>{activeCount} active  •  {technicians.length} total</Text>
                </View>
                <TouchableOpacity style={styles.addBtn} onPress={() => { setEditingTech(null); setFormVisible(true); }}>
                    <Ionicons name="person-add" size={20} color="#fff" />
                </TouchableOpacity>
            </View>

            <View style={styles.searchWrapper}>
                <Ionicons name="search-outline" size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                <TextInput style={styles.searchInput} placeholder="Search technicians..." placeholderTextColor="#9CA3AF" value={search} onChangeText={setSearch} />
                {search ? <TouchableOpacity onPress={() => setSearch('')}><Ionicons name="close-circle" size={18} color="#9CA3AF" /></TouchableOpacity> : null}
            </View>

            {loading ? (
                <View style={styles.centered}><ActivityIndicator size="large" color="#F97316" /></View>
            ) : (
                <FlatList
                    data={filtered}
                    keyExtractor={(item) => item.id}
                    renderItem={({ item }) => (
                        <TechnicianCard tech={item}
                            onEdit={(t) => { setEditingTech(t); setFormVisible(true); }}
                            onDelete={handleDelete}
                            onViewTasks={(t) => { setSelectedTech(t); setTasksModalVisible(true); }}
                            onCall={handleCall}
                            onRate={handleRate}
                        />
                    )}
                    ListEmptyComponent={<View style={styles.centered}><Ionicons name="people-outline" size={48} color="#D1D5DB" /><Text style={styles.emptyText}>No technicians found</Text></View>}
                    refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} tintColor="#F97316" />}
                    contentContainerStyle={{ padding: 16, paddingBottom: 80 }}
                />
            )}

            <TechFormModal visible={formVisible} tech={editingTech} vendorId={vendorId} onClose={() => setFormVisible(false)} onSave={handleSave} />
            <TechTasksModal visible={tasksModalVisible} tech={selectedTech} allTechnicians={technicians} onClose={() => setTasksModalVisible(false)} />
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 20, paddingTop: 56, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    headerTitle: { fontSize: 24, fontWeight: '800', color: '#111827' },
    headerSub: { fontSize: 13, color: '#6B7280', marginTop: 2 },
    addBtn: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center', shadowColor: '#F97316', shadowOpacity: 0.4, shadowRadius: 8, elevation: 4 },
    searchWrapper: { flexDirection: 'row', alignItems: 'center', backgroundColor: '#fff', margin: 16, marginBottom: 12, borderRadius: 12, paddingHorizontal: 14, height: 44, borderWidth: 1, borderColor: '#E5E7EB' },
    searchInput: { flex: 1, fontSize: 14, color: '#111827' },
    card: { backgroundColor: '#fff', borderRadius: 14, padding: 14, marginBottom: 10, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    cardHeader: { flexDirection: 'row', alignItems: 'center', marginBottom: 10 },
    avatarSmall: { width: 44, height: 44, borderRadius: 22, alignItems: 'center', justifyContent: 'center', marginRight: 12 },
    avatarSmallText: { fontSize: 18, fontWeight: '800', color: '#fff' },
    cardInfo: { flex: 1 },
    cardName: { fontSize: 15, fontWeight: '700', color: '#111827' },
    cardEmail: { fontSize: 12, color: '#6B7280', marginTop: 1 },
    statusDot: { width: 10, height: 10, borderRadius: 5 },
    statsRow: { flexDirection: 'row', gap: 8, marginBottom: 10, paddingLeft: 56 },
    statBox: { flex: 1, alignItems: 'center', backgroundColor: '#F9FAFB', borderRadius: 8, padding: 8 },
    statValue: { fontSize: 16, fontWeight: '800', color: '#111827' },
    statLabel: { fontSize: 10, color: '#9CA3AF', marginTop: 2, textTransform: 'uppercase' },
    skillsRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginBottom: 10, paddingLeft: 56 },
    skillTag: { backgroundColor: '#FFF7ED', borderRadius: 6, paddingHorizontal: 8, paddingVertical: 3 },
    skillTagText: { fontSize: 11, fontWeight: '600', color: '#F97316' },
    cardActions: { flexDirection: 'row', gap: 6, paddingLeft: 56, flexWrap: 'wrap' },
    actionBtnSmall: { flexDirection: 'row', alignItems: 'center', gap: 3, paddingHorizontal: 10, paddingVertical: 5, borderRadius: 8, backgroundColor: '#F9FAFB', borderWidth: 1, borderColor: '#E5E7EB' },
    actionBtnSmallText: { fontSize: 11, fontWeight: '600' },
    centered: { flex: 1, alignItems: 'center', justifyContent: 'center', paddingTop: 60 },
    emptyText: { fontSize: 16, color: '#9CA3AF', marginTop: 12 },
    modalContainer: { flex: 1, backgroundColor: '#F9FAFB' },
    modalHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 16, paddingTop: 56, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    modalTitle: { fontSize: 18, fontWeight: '700', color: '#111827' },
    saveText: { fontSize: 16, fontWeight: '700', color: '#F97316' },
    modalBody: { padding: 20, paddingBottom: 40 },
    formGroup: { marginBottom: 16 },
    formLabel: { fontSize: 13, fontWeight: '600', color: '#374151', marginBottom: 6 },
    formInputWrap: { flexDirection: 'row', alignItems: 'center', borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 12, paddingHorizontal: 12, height: 48, backgroundColor: '#fff' },
    formInput: { flex: 1, fontSize: 15, color: '#111827' },
    chipRow: { flexDirection: 'row', gap: 8 },
    chip: { paddingHorizontal: 16, paddingVertical: 8, borderRadius: 20, backgroundColor: '#F3F4F6', borderWidth: 1.5, borderColor: '#E5E7EB' },
    chipActive: { backgroundColor: '#FFF7ED', borderColor: '#F97316' },
    chipText: { fontSize: 14, fontWeight: '500', color: '#6B7280', textTransform: 'capitalize' },
    chipTextActive: { color: '#F97316', fontWeight: '700' },
    taskCard: { backgroundColor: '#fff', borderRadius: 12, padding: 14, marginBottom: 10, borderWidth: 1, borderColor: '#F3F4F6' },
    taskCardHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: 6 },
    taskCardTitle: { fontSize: 14, fontWeight: '700', color: '#111827', flex: 1 },
    taskBadge: { borderRadius: 6, paddingHorizontal: 8, paddingVertical: 2, marginLeft: 8 },
    taskBadgeText: { fontSize: 10, fontWeight: '700', textTransform: 'uppercase' },
    taskDesc: { fontSize: 12, color: '#6B7280', lineHeight: 16, marginBottom: 8 },
    overrideRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
    overrideBtn: { paddingHorizontal: 10, paddingVertical: 5, borderRadius: 6, backgroundColor: '#F3F4F6' },
    overrideBtnText: { fontSize: 11, fontWeight: '600', color: '#374151', textTransform: 'capitalize' },
    overlay: { flex: 1, backgroundColor: 'rgba(0,0,0,0.5)', justifyContent: 'flex-end' },
    reassignSheet: { backgroundColor: '#fff', borderTopLeftRadius: 20, borderTopRightRadius: 20, padding: 20 },
    reassignTitle: { fontSize: 16, fontWeight: '700', color: '#111827', marginBottom: 12 },
    reassignRow: { flexDirection: 'row', alignItems: 'center', paddingVertical: 12, borderBottomWidth: 1, borderBottomColor: '#F3F4F6', gap: 12 },
    reassignAvatar: { width: 36, height: 36, borderRadius: 18, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center' },
    reassignAvatarText: { fontSize: 14, fontWeight: '700', color: '#fff' },
    reassignName: { fontSize: 14, fontWeight: '600', color: '#111827' },
    reassignMeta: { fontSize: 12, color: '#9CA3AF' },
    scheduleDay: { marginBottom: 12, borderBottomWidth: 1, borderBottomColor: '#F3F4F6', paddingBottom: 12 },
    scheduleDayHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
    scheduleDayName: { fontSize: 15, fontWeight: '500', color: '#9CA3AF' },
    scheduleDayNameActive: { color: '#111827', fontWeight: '700' },
    scheduleTimeRow: { flexDirection: 'row', alignItems: 'center', gap: 10, marginTop: 8 },
    scheduleTimeLabel: { fontSize: 11, color: '#9CA3AF', marginBottom: 4 },
    scheduleTimeInput: { borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 8, paddingHorizontal: 10, height: 36, fontSize: 14, color: '#111827', backgroundColor: '#F9FAFB', textAlign: 'center' },
});
