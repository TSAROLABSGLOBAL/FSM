// Admin — Full User & Vendor Management Screen
// Tasks modal, Edit modal (name/email/phone/address/skills/schedule/maxTasks),
// Call via tel:, Soft-delete (disable user).

import React, { useCallback, useEffect, useState } from 'react';
import {
    View, Text, StyleSheet, FlatList, TouchableOpacity,
    RefreshControl, Alert, ActivityIndicator, TextInput, Modal, ScrollView, Linking, Switch,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { User, UserRole, ScheduleSlot } from '../../../domain/entities/User';
import { Task, TaskStatus } from '../../../domain/entities/Task';
import { vendorService, Vendor } from '../../../data/api/vendorService';
import { taskService } from '../../../data/api/taskService';
import { mockUserService } from '../../../data/mock/MockUserService';
import { mockTaskService } from '../../../data/mock/MockTaskService';
import { isMockMode } from '../../../data/api/apiClient';

type ActiveView = 'users' | 'vendors';

const ROLE_COLORS: Record<string, { bg: string; text: string }> = {
    admin: { bg: '#FEF2F2', text: '#EF4444' },
    manager: { bg: '#EEF2FF', text: '#6366F1' },
    technician: { bg: '#ECFDF5', text: '#10B981' },
};

const STATUS_COLORS: Record<string, { bg: string; text: string }> = {
    unassigned: { bg: '#F3F4F6', text: '#6B7280' },
    assigned: { bg: '#EEF2FF', text: '#6366F1' },
    accepted: { bg: '#ECFDF5', text: '#10B981' },
    in_progress: { bg: '#FFF7ED', text: '#F97316' },
    on_hold: { bg: '#FFFBEB', text: '#F59E0B' },
    completed: { bg: '#ECFDF5', text: '#10B981' },
    rejected: { bg: '#FEF2F2', text: '#EF4444' },
};

const DAY_NAMES = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const DEFAULT_SCHEDULE: ScheduleSlot[] = [
    { dayOfWeek: 1, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 2, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 3, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 4, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 5, startTime: '08:00', endTime: '17:00' },
];

// ─── User Card ──────────────────────────────────────────────────────────────
function UserCard({ user, onEdit, onDelete, onCall, onViewTasks }: {
    user: User; onEdit: (u: User) => void; onDelete: (u: User) => void;
    onCall: (u: User) => void; onViewTasks: (u: User) => void;
}) {
    const rc = ROLE_COLORS[user.role] ?? ROLE_COLORS.technician;
    const isDisabled = user.status === 'inactive';
    return (
        <View style={[styles.card, isDisabled && styles.cardDisabled]}>
            <View style={styles.cardHeader}>
                <View style={[styles.avatarSmall, isDisabled && { backgroundColor: '#9CA3AF' }]}>
                    <Text style={styles.avatarSmallText}>{user.name.charAt(0).toUpperCase()}</Text>
                </View>
                <View style={styles.cardInfo}>
                    <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                        <Text style={[styles.cardName, isDisabled && { color: '#9CA3AF' }]} numberOfLines={1}>{user.name}</Text>
                        {isDisabled ? (
                            <View style={styles.disabledBadge}><Text style={styles.disabledBadgeText}>Disabled</Text></View>
                        ) : null}
                    </View>
                    <Text style={styles.cardEmail} numberOfLines={1}>{user.email}</Text>
                </View>
                <View style={[styles.badge, { backgroundColor: rc.bg }]}>
                    <Text style={[styles.badgeText, { color: rc.text }]}>{user.role}</Text>
                </View>
            </View>
            <View style={styles.cardMeta}>
                {user.phone ? <View style={styles.metaItem}><Ionicons name="call-outline" size={12} color="#9CA3AF" /><Text style={styles.metaText}>{user.phone}</Text></View> : null}
                {user.vendorName ? <View style={styles.metaItem}><Ionicons name="business-outline" size={12} color="#9CA3AF" /><Text style={styles.metaText}>{user.vendorName}</Text></View> : null}
                {(user.skills ?? []).length > 0 ? <View style={styles.metaItem}><Ionicons name="build-outline" size={12} color="#9CA3AF" /><Text style={styles.metaText} numberOfLines={1}>{user.skills!.join(', ')}</Text></View> : null}
            </View>
            <View style={styles.cardActions}>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onViewTasks(user)}>
                    <Ionicons name="clipboard-outline" size={14} color="#F97316" /><Text style={[styles.actionBtnSmallText, { color: '#F97316' }]}>Tasks</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onEdit(user)}>
                    <Ionicons name="create-outline" size={14} color="#6366F1" /><Text style={[styles.actionBtnSmallText, { color: '#6366F1' }]}>Edit</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onCall(user)}>
                    <Ionicons name="call-outline" size={14} color="#10B981" /><Text style={[styles.actionBtnSmallText, { color: '#10B981' }]}>Call</Text>
                </TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onDelete(user)}>
                    <Ionicons name="trash-outline" size={14} color="#EF4444" />
                </TouchableOpacity>
            </View>
        </View>
    );
}

// ─── User Edit Modal ────────────────────────────────────────────────────────
function UserEditModal({ visible, user, onClose, onSave }: {
    visible: boolean; user: User | null; onClose: () => void;
    onSave: (userId: string, data: Partial<User>) => void;
}) {
    const [name, setName] = useState('');
    const [email, setEmail] = useState('');
    const [phone, setPhone] = useState('');
    const [address, setAddress] = useState('');
    const [skills, setSkills] = useState('');
    const [maxTasks, setMaxTasks] = useState('5');
    const [schedule, setSchedule] = useState<ScheduleSlot[]>(DEFAULT_SCHEDULE);

    useEffect(() => {
        if (visible && user) {
            setName(user.name); setEmail(user.email);
            setPhone(user.phone ?? ''); setAddress(user.address ?? '');
            setSkills((user.skills ?? []).join(', '));
            setMaxTasks(String(user.maxConcurrentTasks ?? 5));
            setSchedule(user.schedule ?? DEFAULT_SCHEDULE);
        }
    }, [visible, user]);

    const toggleDay = (day: number) => {
        const exists = schedule.find(s => s.dayOfWeek === day);
        if (exists) setSchedule(schedule.filter(s => s.dayOfWeek !== day));
        else setSchedule([...schedule, { dayOfWeek: day, startTime: '08:00', endTime: '17:00' }].sort((a, b) => a.dayOfWeek - b.dayOfWeek));
    };

    const updateTime = (day: number, field: 'startTime' | 'endTime', value: string) => {
        setSchedule(schedule.map(s => s.dayOfWeek === day ? { ...s, [field]: value } : s));
    };

    const handleSave = () => {
        if (!name.trim()) return Alert.alert('Required', 'Name is required.');
        onSave(user!.id, {
            name: name.trim(), email: email.trim(), phone: phone.trim() || undefined,
            address: address.trim() || undefined,
            skills: skills.split(',').map(s => s.trim()).filter(Boolean),
            maxConcurrentTasks: parseInt(maxTasks, 10) || 5,
            schedule,
        });
    };

    if (!user) return null;

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle}>Edit {user.name}</Text>
                    <TouchableOpacity onPress={handleSave}><Text style={styles.saveText}>Save</Text></TouchableOpacity>
                </View>
                <ScrollView contentContainerStyle={styles.modalBody} keyboardShouldPersistTaps="handled">
                    {/* Basic fields */}
                    {[
                        { label: 'Full Name', value: name, setter: setName, icon: 'person-outline' },
                        { label: 'Email', value: email, setter: setEmail, icon: 'mail-outline', keyboard: 'email-address' as const },
                        { label: 'Phone', value: phone, setter: setPhone, icon: 'call-outline', keyboard: 'phone-pad' as const },
                        { label: 'Address', value: address, setter: setAddress, icon: 'location-outline' },
                        { label: 'Skills (comma-separated)', value: skills, setter: setSkills, icon: 'build-outline' },
                        { label: 'Max Concurrent Tasks', value: maxTasks, setter: setMaxTasks, icon: 'layers-outline', keyboard: 'number-pad' as const },
                    ].map(({ label, value, setter, icon, keyboard }) => (
                        <View key={label} style={styles.formGroup}>
                            <Text style={styles.formLabel}>{label}</Text>
                            <View style={styles.formInputWrap}>
                                <Ionicons name={icon as any} size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                                <TextInput style={styles.formInput} value={value} onChangeText={setter}
                                    placeholder={label} placeholderTextColor="#9CA3AF"
                                    keyboardType={keyboard} autoCapitalize="none" />
                            </View>
                        </View>
                    ))}

                    {/* Work Schedule */}
                    <Text style={[styles.formLabel, { marginTop: 8, marginBottom: 12, fontSize: 14, fontWeight: '700' }]}>Work Schedule</Text>
                    {DAY_NAMES.map((dayName, idx) => {
                        const slot = schedule.find(s => s.dayOfWeek === idx);
                        const isActive = !!slot;
                        return (
                            <View key={idx} style={styles.scheduleDay}>
                                <View style={styles.scheduleDayHeader}>
                                    <Text style={[styles.dayName, isActive && styles.dayNameActive]}>{dayName}</Text>
                                    <Switch value={isActive} onValueChange={() => toggleDay(idx)}
                                        trackColor={{ false: '#E5E7EB', true: '#FDBA74' }} thumbColor={isActive ? '#F97316' : '#f4f3f4'} />
                                </View>
                                {isActive ? (
                                    <View style={styles.timeRow}>
                                        <View style={styles.timeInputWrap}>
                                            <Text style={styles.timeLabel}>Start</Text>
                                            <TextInput style={styles.timeInput} value={slot!.startTime}
                                                onChangeText={v => updateTime(idx, 'startTime', v)} placeholder="08:00" placeholderTextColor="#D1D5DB" />
                                        </View>
                                        <Ionicons name="arrow-forward" size={14} color="#9CA3AF" />
                                        <View style={styles.timeInputWrap}>
                                            <Text style={styles.timeLabel}>End</Text>
                                            <TextInput style={styles.timeInput} value={slot!.endTime}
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

// ─── User Tasks Modal ───────────────────────────────────────────────────────
function UserTasksModal({ visible, user, onClose }: {
    visible: boolean; user: User | null; onClose: () => void;
}) {
    const [tasks, setTasks] = useState<Task[]>([]);
    const [loading, setLoading] = useState(false);

    useEffect(() => {
        if (visible && user) {
            setLoading(true);
            const fetch = isMockMode()
                ? mockTaskService.getMyTasks(user.id)
                : taskService.getMyTasks(user.id).catch(() => mockTaskService.getMyTasks(user.id));
            fetch.then(setTasks).finally(() => setLoading(false));
        }
    }, [visible, user]);

    const handleStatusChange = async (taskId: string, status: TaskStatus) => {
        if (!isMockMode()) {
            try {
                if (status === 'completed') await taskService.completeTask(taskId);
                else if (status === 'in_progress') await taskService.reopenTask(taskId);
                else await taskService.updateTaskStatus(taskId, status);
            } catch { /* offline */ }
        }
        setTasks(prev => prev.map(t => t.id === taskId ? { ...t, status } : t));
    };

    if (!user) return null;

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle}>{user.name}'s Tasks</Text>
                    <View style={{ width: 24 }} />
                </View>
                {loading ? (
                    <View style={styles.centered}><ActivityIndicator size="large" color="#F97316" /></View>
                ) : (
                    <FlatList
                        data={tasks}
                        keyExtractor={item => item.id}
                        contentContainerStyle={{ padding: 16, paddingBottom: 40 }}
                        renderItem={({ item }) => {
                            const sc = STATUS_COLORS[item.status] ?? STATUS_COLORS.assigned;
                            return (
                                <View style={styles.taskCard}>
                                    <View style={styles.taskCardHeader}>
                                        <Text style={styles.taskCardTitle} numberOfLines={1}>{item.title}</Text>
                                        <View style={[styles.taskBadge, { backgroundColor: sc.bg }]}>
                                            <Text style={[styles.taskBadgeText, { color: sc.text }]}>{item.status.replace(/_/g, ' ')}</Text>
                                        </View>
                                    </View>
                                    {item.description ? <Text style={styles.taskDesc} numberOfLines={2}>{item.description}</Text> : null}
                                    <View style={styles.taskMeta}>
                                        {item.scheduledStart ? (
                                            <View style={styles.metaItem}>
                                                <Ionicons name="calendar-outline" size={12} color="#9CA3AF" />
                                                <Text style={styles.metaText}>{new Date(item.scheduledStart).toLocaleDateString()}</Text>
                                            </View>
                                        ) : null}
                                        {item.location?.address ? (
                                            <View style={styles.metaItem}>
                                                <Ionicons name="location-outline" size={12} color="#9CA3AF" />
                                                <Text style={styles.metaText} numberOfLines={1}>{item.location.address}</Text>
                                            </View>
                                        ) : null}
                                        <View style={styles.metaItem}>
                                            <Ionicons name="flash-outline" size={12} color="#9CA3AF" />
                                            <Text style={styles.metaText}>{item.priority}</Text>
                                        </View>
                                    </View>
                                    <View style={styles.overrideRow}>
                                        {['in_progress', 'on_hold', 'completed'].map(s => (
                                            <TouchableOpacity key={s} style={styles.overrideBtn}
                                                onPress={() => handleStatusChange(item.id, s as TaskStatus)}>
                                                <Text style={styles.overrideBtnText}>{s === 'in_progress' ? 'Reopen' : s.replace(/_/g, ' ')}</Text>
                                            </TouchableOpacity>
                                        ))}
                                    </View>
                                </View>
                            );
                        }}
                        ListEmptyComponent={
                            <View style={styles.centered}>
                                <Ionicons name="clipboard-outline" size={48} color="#D1D5DB" />
                                <Text style={styles.emptyText}>No tasks assigned to this user</Text>
                            </View>
                        }
                    />
                )}
            </View>
        </Modal>
    );
}

// ─── Vendor Card ────────────────────────────────────────────────────────────
function VendorCard({ vendor, onEdit, onDelete, onViewUsers, onCall }: {
    vendor: Vendor; onEdit: (v: Vendor) => void; onDelete: (v: Vendor) => void;
    onViewUsers: (v: Vendor) => void; onCall: (v: Vendor) => void;
}) {
    return (
        <View style={styles.card}>
            <View style={styles.cardHeader}>
                <View style={[styles.avatarSmall, { backgroundColor: '#6366F1' }]}><Ionicons name="business" size={20} color="#fff" /></View>
                <View style={styles.cardInfo}>
                    <Text style={styles.cardName} numberOfLines={1}>{vendor.name}</Text>
                    <Text style={styles.cardEmail} numberOfLines={1}>{vendor.contactEmail ?? '—'}</Text>
                </View>
                <View style={[styles.badge, { backgroundColor: vendor.status === 'active' ? '#ECFDF5' : '#F3F4F6' }]}>
                    <Text style={[styles.badgeText, { color: vendor.status === 'active' ? '#10B981' : '#6B7280' }]}>{vendor.status}</Text>
                </View>
            </View>
            <View style={styles.statsRow}>
                <View style={styles.statBox}><Text style={styles.statValue}>{vendor.technicianCount}</Text><Text style={styles.statLabel}>Techs</Text></View>
                <View style={styles.statBox}><Text style={styles.statValue}>{vendor.leadCount}</Text><Text style={styles.statLabel}>Leads</Text></View>
                <View style={styles.statBox}><Text style={styles.statValue}>{vendor.rating ?? '—'}</Text><Text style={styles.statLabel}>Rating</Text></View>
            </View>
            {vendor.capabilities.length > 0 ? (
                <View style={styles.skillsRow}>{vendor.capabilities.map(c => <View key={c} style={styles.skillTag}><Text style={styles.skillTagText}>{c}</Text></View>)}</View>
            ) : null}
            <View style={styles.cardActions}>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onViewUsers(vendor)}><Ionicons name="people-outline" size={14} color="#F97316" /><Text style={[styles.actionBtnSmallText, { color: '#F97316' }]}>Users</Text></TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onEdit(vendor)}><Ionicons name="create-outline" size={14} color="#6366F1" /><Text style={[styles.actionBtnSmallText, { color: '#6366F1' }]}>Edit</Text></TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onCall(vendor)}><Ionicons name="call-outline" size={14} color="#10B981" /><Text style={[styles.actionBtnSmallText, { color: '#10B981' }]}>Call</Text></TouchableOpacity>
                <TouchableOpacity style={styles.actionBtnSmall} onPress={() => onDelete(vendor)}><Ionicons name="trash-outline" size={14} color="#EF4444" /></TouchableOpacity>
            </View>
        </View>
    );
}

// ─── Vendor Form Modal ──────────────────────────────────────────────────────
function VendorFormModal({ visible, vendor, onClose, onSave }: {
    visible: boolean; vendor: Vendor | null; onClose: () => void;
    onSave: (d: Partial<Vendor>) => void;
}) {
    const [name, setName] = useState('');
    const [contactEmail, setContactEmail] = useState('');
    const [contactPhone, setContactPhone] = useState('');
    const [address, setAddress] = useState('');
    const [description, setDescription] = useState('');
    const [capabilities, setCapabilities] = useState('');

    useEffect(() => {
        if (visible) {
            setName(vendor?.name ?? ''); setContactEmail(vendor?.contactEmail ?? '');
            setContactPhone(vendor?.contactPhone ?? ''); setAddress(vendor?.address ?? '');
            setDescription(vendor?.description ?? ''); setCapabilities((vendor?.capabilities ?? []).join(', '));
        }
    }, [visible, vendor]);

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle}>{vendor ? 'Edit Vendor' : 'Add Vendor'}</Text>
                    <TouchableOpacity onPress={() => {
                        if (!name.trim()) return Alert.alert('Required', 'Vendor name is required.');
                        onSave({ name: name.trim(), contactEmail: contactEmail.trim(), contactPhone: contactPhone.trim(), address: address.trim(), description: description.trim(), capabilities: capabilities.split(',').map(s => s.trim()).filter(Boolean) });
                    }}><Text style={styles.saveText}>Save</Text></TouchableOpacity>
                </View>
                <ScrollView contentContainerStyle={styles.modalBody} keyboardShouldPersistTaps="handled">
                    {[
                        { label: 'Company Name', value: name, setter: setName, icon: 'business-outline' },
                        { label: 'Contact Email', value: contactEmail, setter: setContactEmail, icon: 'mail-outline' },
                        { label: 'Contact Phone', value: contactPhone, setter: setContactPhone, icon: 'call-outline' },
                        { label: 'Address', value: address, setter: setAddress, icon: 'location-outline' },
                        { label: 'Description', value: description, setter: setDescription, icon: 'document-text-outline' },
                        { label: 'Capabilities (comma-sep)', value: capabilities, setter: setCapabilities, icon: 'build-outline' },
                    ].map(({ label, value, setter, icon }) => (
                        <View key={label} style={styles.formGroup}>
                            <Text style={styles.formLabel}>{label}</Text>
                            <View style={styles.formInputWrap}>
                                <Ionicons name={icon as any} size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                                <TextInput style={styles.formInput} value={value} onChangeText={setter} placeholder={label} placeholderTextColor="#9CA3AF" autoCapitalize="none" />
                            </View>
                        </View>
                    ))}
                </ScrollView>
            </View>
        </Modal>
    );
}

// ─── Vendor Users Modal (list + add + edit) ─────────────────────────────────
function VendorUsersModal({ visible, vendor, onClose, onSaved, onEditUser }: {
    visible: boolean; vendor: Vendor | null; onClose: () => void;
    onSaved: () => void; onEditUser: (u: User) => void;
}) {
    const [users, setUsers] = useState<User[]>([]);
    const [leads, setLeads] = useState<any[]>([]);
    const [loading, setLoading] = useState(false);
    const [showAddForm, setShowAddForm] = useState(false);
    const [addName, setAddName] = useState('');
    const [addEmail, setAddEmail] = useState('');
    const [addPhone, setAddPhone] = useState('');
    const [addRole, setAddRole] = useState<'technician' | 'manager'>('technician');
    const [addSkills, setAddSkills] = useState('');

    useEffect(() => {
        if (visible && vendor) {
            setLoading(true);
            setShowAddForm(false);
            const loadData = async () => {
                try {
                    const [techs, lds] = await Promise.all([
                        isMockMode() ? Promise.resolve([]) : vendorService.getTechniciansByVendor(vendor.id).catch(() => []),
                        isMockMode() ? Promise.resolve([]) : vendorService.getLeadsByVendor(vendor.id).catch(() => []),
                    ]);
                    setUsers(techs);
                    setLeads(lds);
                } catch { setUsers([]); setLeads([]); }
                finally { setLoading(false); }
            };
            loadData();
        }
    }, [visible, vendor]);

    const handleAdd = async () => {
        if (!addName.trim() || !addEmail.trim() || !vendor) return Alert.alert('Required', 'Name and email are required.');
        try {
            if (addRole === 'technician') {
                const created = await vendorService.createTechnician({ name: addName.trim(), email: addEmail.trim(), phone: addPhone.trim(), vendorId: vendor.id, skills: addSkills.split(',').map(s => s.trim()).filter(Boolean) });
                setUsers(prev => [...prev, created]);
            } else {
                await vendorService.createLead({ name: addName.trim(), email: addEmail.trim(), phone: addPhone.trim(), vendorId: vendor.id });
                const lds = await vendorService.getLeadsByVendor(vendor.id).catch(() => []);
                setLeads(lds);
            }
            setShowAddForm(false); setAddName(''); setAddEmail(''); setAddPhone(''); setAddSkills('');
            onSaved();
            Alert.alert('Added', `${addRole} added to vendor.`);
        } catch (e: any) {
            Alert.alert('Error', e?.message ?? 'Failed to add user');
        }
    };

    const handleCall = (phone?: string) => {
        if (phone) Linking.openURL(`tel:${phone}`);
        else Alert.alert('No Phone', 'No phone number on file.');
    };

    if (!vendor) return null;

    return (
        <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
            <View style={styles.modalContainer}>
                <View style={styles.modalHeader}>
                    <TouchableOpacity onPress={onClose}><Ionicons name="close" size={24} color="#374151" /></TouchableOpacity>
                    <Text style={styles.modalTitle} numberOfLines={1}>{vendor.name}</Text>
                    <TouchableOpacity onPress={() => setShowAddForm(!showAddForm)}>
                        <Ionicons name={showAddForm ? 'close-circle-outline' : 'person-add-outline'} size={22} color="#F97316" />
                    </TouchableOpacity>
                </View>

                {showAddForm ? (
                    <ScrollView contentContainerStyle={styles.modalBody} keyboardShouldPersistTaps="handled">
                        <Text style={[styles.formLabel, { fontSize: 15, fontWeight: '700', marginBottom: 16 }]}>Add New User</Text>
                        {[
                            { label: 'Full Name', value: addName, setter: setAddName },
                            { label: 'Email', value: addEmail, setter: setAddEmail },
                            { label: 'Phone', value: addPhone, setter: setAddPhone },
                            { label: 'Skills (technician only)', value: addSkills, setter: setAddSkills },
                        ].map(({ label, value, setter }) => (
                            <View key={label} style={styles.formGroup}>
                                <Text style={styles.formLabel}>{label}</Text>
                                <View style={styles.formInputWrap}>
                                    <TextInput style={styles.formInput} value={value} onChangeText={setter} placeholder={label} placeholderTextColor="#9CA3AF" autoCapitalize="none" />
                                </View>
                            </View>
                        ))}
                        <View style={styles.formGroup}>
                            <Text style={styles.formLabel}>Role</Text>
                            <View style={styles.chipRow}>
                                {(['technician', 'manager'] as const).map(r => (
                                    <TouchableOpacity key={r} style={[styles.chip, addRole === r && styles.chipActive]} onPress={() => setAddRole(r)}>
                                        <Text style={[styles.chipText, addRole === r && styles.chipTextActive]}>{r}</Text>
                                    </TouchableOpacity>
                                ))}
                            </View>
                        </View>
                        <TouchableOpacity style={[styles.addBtn, { alignSelf: 'stretch', borderRadius: 12, height: 48, flexDirection: 'row', gap: 8, justifyContent: 'center' }]} onPress={handleAdd}>
                            <Ionicons name="add" size={20} color="#fff" /><Text style={{ color: '#fff', fontSize: 15, fontWeight: '700' }}>Add {addRole}</Text>
                        </TouchableOpacity>
                    </ScrollView>
                ) : loading ? (
                    <View style={styles.centered}><ActivityIndicator size="large" color="#F97316" /></View>
                ) : (
                    <FlatList
                        data={[
                            ...users.map(u => ({ ...u, _type: 'tech' as const })),
                            ...leads.map((l: any) => ({ id: l.id ?? l._id, name: l.name, email: l.email, phone: l.phone, role: 'manager' as const, skills: [], status: l.status ?? 'active', _type: 'lead' as const } as User & { _type: 'lead' })),
                        ]}
                        keyExtractor={item => item.id}
                        contentContainerStyle={{ padding: 16, paddingBottom: 40 }}
                        renderItem={({ item }) => {
                            const rc = ROLE_COLORS[(item as any).role ?? 'technician'] ?? ROLE_COLORS.technician;
                            const isDisabled = item.status === 'inactive';
                            return (
                                <View style={[styles.card, isDisabled && styles.cardDisabled]}>
                                    <View style={styles.cardHeader}>
                                        <View style={[styles.avatarSmall, isDisabled && { backgroundColor: '#9CA3AF' }]}>
                                            <Text style={styles.avatarSmallText}>{(item.name ?? '?').charAt(0).toUpperCase()}</Text>
                                        </View>
                                        <View style={styles.cardInfo}>
                                            <View style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
                                                <Text style={[styles.cardName, isDisabled && { color: '#9CA3AF' }]} numberOfLines={1}>{item.name}</Text>
                                                {isDisabled ? <View style={styles.disabledBadge}><Text style={styles.disabledBadgeText}>Disabled</Text></View> : null}
                                            </View>
                                            <Text style={styles.cardEmail} numberOfLines={1}>{item.email}</Text>
                                        </View>
                                        <View style={[styles.badge, { backgroundColor: rc.bg }]}>
                                            <Text style={[styles.badgeText, { color: rc.text }]}>{(item as any).role ?? 'technician'}</Text>
                                        </View>
                                    </View>
                                    <View style={styles.cardMeta}>
                                        {item.phone ? <View style={styles.metaItem}><Ionicons name="call-outline" size={12} color="#9CA3AF" /><Text style={styles.metaText}>{item.phone}</Text></View> : null}
                                        {(item.skills ?? []).length > 0 ? <View style={styles.metaItem}><Ionicons name="build-outline" size={12} color="#9CA3AF" /><Text style={styles.metaText} numberOfLines={1}>{item.skills!.join(', ')}</Text></View> : null}
                                    </View>
                                    <View style={styles.cardActions}>
                                        <TouchableOpacity style={styles.actionBtnSmall} onPress={() => { onEditUser(item); onClose(); }}>
                                            <Ionicons name="create-outline" size={14} color="#6366F1" /><Text style={[styles.actionBtnSmallText, { color: '#6366F1' }]}>Edit</Text>
                                        </TouchableOpacity>
                                        <TouchableOpacity style={styles.actionBtnSmall} onPress={() => handleCall(item.phone)}>
                                            <Ionicons name="call-outline" size={14} color="#10B981" /><Text style={[styles.actionBtnSmallText, { color: '#10B981' }]}>Call</Text>
                                        </TouchableOpacity>
                                    </View>
                                </View>
                            );
                        }}
                        ListEmptyComponent={
                            <View style={styles.centered}>
                                <Ionicons name="people-outline" size={48} color="#D1D5DB" />
                                <Text style={styles.emptyText}>No users in this vendor</Text>
                                <TouchableOpacity style={[styles.addBtn, { marginTop: 16, flexDirection: 'row', gap: 6, paddingHorizontal: 20, height: 44, borderRadius: 22 }]} onPress={() => setShowAddForm(true)}>
                                    <Ionicons name="add" size={18} color="#fff" /><Text style={{ color: '#fff', fontWeight: '700', fontSize: 14 }}>Add First User</Text>
                                </TouchableOpacity>
                            </View>
                        }
                    />
                )}
            </View>
        </Modal>
    );
}

// ─── Main Screen ────────────────────────────────────────────────────────────
export default function AdminUsersScreen() {
    const [activeView, setActiveView] = useState<ActiveView>('users');
    const [users, setUsers] = useState<User[]>([]);
    const [vendors, setVendors] = useState<Vendor[]>([]);
    const [loading, setLoading] = useState(true);
    const [refreshing, setRefreshing] = useState(false);
    const [search, setSearch] = useState('');
    const [roleFilter, setRoleFilter] = useState('all');

    // Modals
    const [vendorFormVisible, setVendorFormVisible] = useState(false);
    const [editingVendor, setEditingVendor] = useState<Vendor | null>(null);
    const [vendorUsersVendor, setVendorUsersVendor] = useState<Vendor | null>(null);
    const [editingUser, setEditingUser] = useState<User | null>(null);
    const [tasksUser, setTasksUser] = useState<User | null>(null);

    const loadUsers = useCallback(async () => {
        if (isMockMode()) {
            const data = await mockUserService.getAllUsers();
            setUsers(data);
            return;
        }
        try {
            const data = await vendorService.getAllTechnicians();
            setUsers(data);
        } catch {
            const data = await mockUserService.getAllUsers();
            setUsers(data);
        }
    }, []);

    const loadVendors = useCallback(async () => {
        if (isMockMode()) { setVendors([]); return; }
        try {
            const data = await vendorService.getVendors();
            setVendors(data);
        } catch { setVendors([]); }
    }, []);

    const loadData = useCallback(async () => {
        setLoading(true);
        await Promise.all([loadUsers(), loadVendors()]);
        setLoading(false);
        setRefreshing(false);
    }, [loadUsers, loadVendors]);

    useEffect(() => { loadData(); }, [loadData]);
    const handleRefresh = () => { setRefreshing(true); loadData(); };

    // Soft delete: disable user instead of removing
    const handleDeleteUser = (u: User) => {
        const isAlreadyDisabled = u.status === 'inactive';
        Alert.alert(
            isAlreadyDisabled ? 'Re-enable User' : 'Disable User',
            isAlreadyDisabled
                ? `Re-enable ${u.name}? They will be able to take tasks again.`
                : `Disable ${u.name}? They will no longer be able to take new tasks.`,
            [
                { text: 'Cancel', style: 'cancel' },
                {
                    text: isAlreadyDisabled ? 'Enable' : 'Disable',
                    style: isAlreadyDisabled ? 'default' : 'destructive',
                    onPress: async () => {
                        const newStatus = isAlreadyDisabled ? 'active' : 'inactive';
                        if (isMockMode()) {
                            await mockUserService.updateUser(u.id, { status: newStatus });
                        } else {
                            try { await vendorService.updateTechnician(u.id, { status: newStatus }); }
                            catch { await mockUserService.updateUser(u.id, { status: newStatus }); }
                        }
                        setUsers(prev => prev.map(x => x.id === u.id ? { ...x, status: newStatus } : x));
                    },
                },
            ]
        );
    };

    const handleDeleteVendor = (v: Vendor) => {
        Alert.alert('Delete Vendor', `Delete ${v.name} and all its users?`, [
            { text: 'Cancel', style: 'cancel' },
            { text: 'Delete', style: 'destructive', onPress: async () => {
                if (!isMockMode()) { try { await vendorService.deleteVendor(v.id); } catch { /* fallback */ } }
                setVendors(prev => prev.filter(x => x.id !== v.id));
            }},
        ]);
    };

    const handleCall = (target: { phone?: string; contactPhone?: string; name?: string }) => {
        const phone = (target as any).phone ?? (target as any).contactPhone;
        if (phone) Linking.openURL(`tel:${phone}`);
        else Alert.alert('No Phone', 'No phone number on file.');
    };

    const handleSaveUser = async (userId: string, data: Partial<User>) => {
        try {
            if (isMockMode()) {
                const updated = await mockUserService.updateUser(userId, data);
                setUsers(prev => prev.map(u => u.id === userId ? updated : u));
            } else {
                try {
                    const updated = await vendorService.updateTechnician(userId, data);
                    setUsers(prev => prev.map(u => u.id === userId ? updated : u));
                } catch {
                    const updated = await mockUserService.updateUser(userId, data);
                    setUsers(prev => prev.map(u => u.id === userId ? updated : u));
                }
            }
            setEditingUser(null);
            Alert.alert('Saved', 'User updated successfully.');
        } catch (e: any) {
            Alert.alert('Error', e?.message ?? 'Failed to save');
        }
    };

    const handleSaveVendor = async (data: Partial<Vendor>) => {
        if (isMockMode()) {
            Alert.alert('Mock Mode', 'Vendor CRUD requires real API. Switch EXPO_PUBLIC_USE_MOCK to false.');
            return;
        }
        try {
            if (editingVendor) {
                const updated = await vendorService.updateVendor(editingVendor.id, data);
                setVendors(prev => prev.map(v => v.id === editingVendor.id ? updated : v));
            } else {
                const created = await vendorService.createVendor(data);
                setVendors(prev => [...prev, created]);
            }
            setVendorFormVisible(false);
        } catch (e: any) {
            Alert.alert('Error', e?.message ?? 'Failed to save vendor');
        }
    };

    const filteredUsers = users.filter(u =>
        (roleFilter === 'all' || u.role === roleFilter) &&
        (u.name.toLowerCase().includes(search.toLowerCase()) || u.email.toLowerCase().includes(search.toLowerCase()))
    );

    const filteredVendors = vendors.filter(v =>
        v.name.toLowerCase().includes(search.toLowerCase()) || (v.contactEmail ?? '').toLowerCase().includes(search.toLowerCase())
    );

    return (
        <View style={styles.screen}>
            <View style={styles.header}>
                <View>
                    <Text style={styles.headerTitle}>Administration</Text>
                    <Text style={styles.headerSub}>{users.length} users  •  {vendors.length} vendors</Text>
                </View>
                <TouchableOpacity style={styles.addBtn} onPress={() => {
                    if (activeView === 'vendors') { setEditingVendor(null); setVendorFormVisible(true); }
                    else Alert.alert('Add User', 'To add a user, go to Vendors view, select a vendor, and add users there.');
                }}>
                    <Ionicons name="add" size={22} color="#fff" />
                </TouchableOpacity>
            </View>

            <View style={styles.tabRow}>
                {(['users', 'vendors'] as ActiveView[]).map(v => (
                    <TouchableOpacity key={v} style={[styles.tab, activeView === v && styles.tabActive]} onPress={() => setActiveView(v)}>
                        <Ionicons name={v === 'users' ? 'people-outline' : 'business-outline'} size={14} color={activeView === v ? '#111827' : '#6B7280'} style={{ marginRight: 4 }} />
                        <Text style={[styles.tabText, activeView === v && styles.tabTextActive]}>{v === 'users' ? 'All Users' : 'Vendors'}</Text>
                    </TouchableOpacity>
                ))}
            </View>

            <View style={styles.searchWrapper}>
                <Ionicons name="search-outline" size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                <TextInput style={styles.searchInput} placeholder={`Search ${activeView}...`} placeholderTextColor="#9CA3AF" value={search} onChangeText={setSearch} />
                {search ? <TouchableOpacity onPress={() => setSearch('')}><Ionicons name="close-circle" size={18} color="#9CA3AF" /></TouchableOpacity> : null}
            </View>

            {activeView === 'users' ? (
                <View style={styles.filterRow}>
                    {[{ label: 'All', value: 'all' }, { label: 'Admin', value: 'admin' }, { label: 'Manager', value: 'manager' }, { label: 'Technician', value: 'technician' }].map(f => (
                        <TouchableOpacity key={f.value} style={[styles.filterChip, roleFilter === f.value && styles.filterChipActive]} onPress={() => setRoleFilter(f.value)}>
                            <Text style={[styles.filterChipText, roleFilter === f.value && styles.filterChipTextActive]}>{f.label}</Text>
                        </TouchableOpacity>
                    ))}
                </View>
            ) : null}

            {loading ? (
                <View style={styles.centered}><ActivityIndicator size="large" color="#F97316" /></View>
            ) : activeView === 'users' ? (
                <FlatList
                    data={filteredUsers}
                    keyExtractor={item => item.id}
                    renderItem={({ item }) => (
                        <UserCard user={item}
                            onEdit={u => setEditingUser(u)}
                            onDelete={handleDeleteUser}
                            onCall={handleCall}
                            onViewTasks={u => setTasksUser(u)}
                        />
                    )}
                    ListEmptyComponent={<View style={styles.centered}><Ionicons name="people-outline" size={48} color="#D1D5DB" /><Text style={styles.emptyText}>No users found</Text></View>}
                    refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} tintColor="#F97316" />}
                    contentContainerStyle={{ padding: 16, paddingBottom: 80 }}
                />
            ) : (
                <FlatList
                    data={filteredVendors}
                    keyExtractor={item => item.id}
                    renderItem={({ item }) => (
                        <VendorCard vendor={item}
                            onEdit={v => { setEditingVendor(v); setVendorFormVisible(true); }}
                            onDelete={handleDeleteVendor}
                            onViewUsers={v => setVendorUsersVendor(v)}
                            onCall={handleCall}
                        />
                    )}
                    ListEmptyComponent={<View style={styles.centered}><Ionicons name="business-outline" size={48} color="#D1D5DB" /><Text style={styles.emptyText}>No vendors found</Text></View>}
                    refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} tintColor="#F97316" />}
                    contentContainerStyle={{ padding: 16, paddingBottom: 80 }}
                />
            )}

            <UserEditModal visible={!!editingUser} user={editingUser} onClose={() => setEditingUser(null)} onSave={handleSaveUser} />
            <UserTasksModal visible={!!tasksUser} user={tasksUser} onClose={() => setTasksUser(null)} />
            <VendorFormModal visible={vendorFormVisible} vendor={editingVendor} onClose={() => setVendorFormVisible(false)} onSave={handleSaveVendor} />
            <VendorUsersModal visible={!!vendorUsersVendor} vendor={vendorUsersVendor} onClose={() => setVendorUsersVendor(null)} onSaved={loadUsers} onEditUser={u => setEditingUser(u)} />
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: 20, paddingTop: 56, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    headerTitle: { fontSize: 24, fontWeight: '800', color: '#111827' },
    headerSub: { fontSize: 13, color: '#6B7280', marginTop: 2 },
    addBtn: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center' },
    tabRow: { flexDirection: 'row', marginHorizontal: 16, marginTop: 12, marginBottom: 8, backgroundColor: '#F3F4F6', borderRadius: 10, padding: 3 },
    tab: { flex: 1, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', paddingVertical: 8, borderRadius: 8 },
    tabActive: { backgroundColor: '#fff', shadowColor: '#000', shadowOpacity: 0.06, shadowRadius: 4, elevation: 2 },
    tabText: { fontSize: 13, color: '#6B7280', fontWeight: '500' },
    tabTextActive: { color: '#111827', fontWeight: '700' },
    searchWrapper: { flexDirection: 'row', alignItems: 'center', backgroundColor: '#fff', marginHorizontal: 16, marginBottom: 8, borderRadius: 12, paddingHorizontal: 14, height: 44, borderWidth: 1, borderColor: '#E5E7EB' },
    searchInput: { flex: 1, fontSize: 14, color: '#111827' },
    filterRow: { flexDirection: 'row', marginHorizontal: 16, marginBottom: 8, gap: 8 },
    filterChip: { paddingHorizontal: 14, paddingVertical: 6, borderRadius: 20, backgroundColor: '#F3F4F6' },
    filterChipActive: { backgroundColor: '#F97316' },
    filterChipText: { fontSize: 13, fontWeight: '500', color: '#6B7280' },
    filterChipTextActive: { color: '#fff', fontWeight: '700' },
    card: { backgroundColor: '#fff', borderRadius: 14, padding: 14, marginBottom: 10, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    cardDisabled: { opacity: 0.6, borderWidth: 1, borderColor: '#E5E7EB' },
    cardHeader: { flexDirection: 'row', alignItems: 'center', marginBottom: 8 },
    avatarSmall: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#F97316', alignItems: 'center', justifyContent: 'center', marginRight: 12 },
    avatarSmallText: { fontSize: 18, fontWeight: '800', color: '#fff' },
    cardInfo: { flex: 1 },
    cardName: { fontSize: 15, fontWeight: '700', color: '#111827' },
    cardEmail: { fontSize: 12, color: '#6B7280', marginTop: 1 },
    badge: { borderRadius: 6, paddingHorizontal: 8, paddingVertical: 2 },
    badgeText: { fontSize: 10, fontWeight: '700', textTransform: 'uppercase' },
    disabledBadge: { backgroundColor: '#FEF2F2', borderRadius: 4, paddingHorizontal: 6, paddingVertical: 1 },
    disabledBadgeText: { fontSize: 9, fontWeight: '700', color: '#EF4444' },
    cardMeta: { flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginBottom: 8, paddingLeft: 56 },
    metaItem: { flexDirection: 'row', alignItems: 'center', gap: 4 },
    metaText: { fontSize: 11, color: '#9CA3AF' },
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
    taskDesc: { fontSize: 12, color: '#6B7280', lineHeight: 16, marginBottom: 6 },
    taskMeta: { flexDirection: 'row', flexWrap: 'wrap', gap: 10, marginBottom: 8 },
    overrideRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
    overrideBtn: { paddingHorizontal: 10, paddingVertical: 5, borderRadius: 6, backgroundColor: '#F3F4F6' },
    overrideBtnText: { fontSize: 11, fontWeight: '600', color: '#374151', textTransform: 'capitalize' },
    scheduleDay: { marginBottom: 12, borderBottomWidth: 1, borderBottomColor: '#F3F4F6', paddingBottom: 12 },
    scheduleDayHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
    dayName: { fontSize: 15, fontWeight: '500', color: '#9CA3AF' },
    dayNameActive: { color: '#111827', fontWeight: '700' },
    timeRow: { flexDirection: 'row', alignItems: 'center', gap: 10, marginTop: 8 },
    timeInputWrap: { flex: 1 },
    timeLabel: { fontSize: 11, color: '#9CA3AF', marginBottom: 4 },
    timeInput: { borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 8, paddingHorizontal: 10, height: 36, fontSize: 14, color: '#111827', backgroundColor: '#F9FAFB', textAlign: 'center' },
});
