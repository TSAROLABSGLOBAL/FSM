// Search available inventory and assign one or more devices to a task.
import React, { useEffect, useMemo, useState } from 'react';
import {
    View, Text, StyleSheet, Modal, ScrollView, TextInput, TouchableOpacity,
    ActivityIndicator, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
    taskService,
    InventoryDevice,
    AssignedDevice,
    deviceLabel,
} from '../../../data/api/taskService';
import { isMockMode } from '../../../data/api/apiClient';

type SearchFilters = {
    city: string;
    partNumber: string;
    modelNumber: string;
    serialNumber: string;
};

const EMPTY_FILTERS: SearchFilters = { city: '', partNumber: '', modelNumber: '', serialNumber: '' };

type Props = {
    visible: boolean;
    taskId: string;
    currentDevices: AssignedDevice[];
    onClose: () => void;
    onAssigned: (devices: AssignedDevice[]) => void;
    /** Pre-populates the City filter with the task's location city. */
    defaultCity?: string;
};

export default function InventoryDeviceAssignModal({
    visible,
    taskId,
    currentDevices,
    onClose,
    onAssigned,
    defaultCity,
}: Props) {
    const initialFilters = useMemo<SearchFilters>(
        () => ({ ...EMPTY_FILTERS, city: defaultCity?.trim() ?? '' }),
        [defaultCity],
    );
    const [filters, setFilters] = useState<SearchFilters>(initialFilters);
    const [results, setResults] = useState<InventoryDevice[]>([]);
    const [total, setTotal] = useState(0);
    const [isSearching, setIsSearching] = useState(false);
    const [hasSearched, setHasSearched] = useState(false);
    const [isAssigning, setIsAssigning] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [selected, setSelected] = useState<Record<string, InventoryDevice>>({});

    useEffect(() => {
        if (!visible) return;
        setFilters(initialFilters);
        setResults([]);
        setTotal(0);
        setHasSearched(false);
        setError(null);
        setIsAssigning(false);
        setSelected({});
    }, [visible, initialFilters]);

    const currentIds = useMemo(
        () => new Set(currentDevices.map((d) => d.id)),
        [currentDevices],
    );
    const selectedList = useMemo(() => Object.values(selected), [selected]);

    const runSearch = async () => {
        setIsSearching(true);
        setError(null);
        try {
            if (isMockMode()) {
                setResults([]);
                setTotal(0);
                setHasSearched(true);
                return;
            }
            const { items, total: count } = await taskService.searchInventoryDevices(filters);
            setResults(items);
            setTotal(count);
            setHasSearched(true);
        } catch {
            setError('Unable to reach the inventory service. Please try again.');
            setResults([]);
            setTotal(0);
            setHasSearched(true);
        } finally {
            setIsSearching(false);
        }
    };

    const handleReset = () => {
        setFilters(initialFilters);
        setResults([]);
        setTotal(0);
        setHasSearched(false);
        setError(null);
    };

    const toggleSelect = (device: InventoryDevice) => {
        if (currentIds.has(device.id)) return;
        setSelected((prev) => {
            const next = { ...prev };
            if (next[device.id]) delete next[device.id];
            else next[device.id] = device;
            return next;
        });
    };

    const removeSelected = (id: string) => {
        setSelected((prev) => {
            const next = { ...prev };
            delete next[id];
            return next;
        });
    };

    const handleAssign = async () => {
        if (selectedList.length === 0) return;
        setIsAssigning(true);
        try {
            let newlyAssigned: AssignedDevice[];
            if (!isMockMode()) {
                newlyAssigned = await taskService.assignTaskDevices(taskId, selectedList);
            } else {
                newlyAssigned = selectedList.map((d) => ({
                    id: d.id,
                    name: deviceLabel(d),
                    partNumber: d.partNumber,
                    serialNumber: d.serialNumber,
                    manufacturer: d.manufacturer,
                    modelNumber: d.modelNumber,
                    category: d.category,
                    equipmentType: d.equipmentType,
                    resourceStatus: d.resourceStatus,
                    type: d['@type'],
                }));
            }
            onAssigned(newlyAssigned);
            onClose();
        } catch {
            Alert.alert('Error', 'Failed to assign devices to task.');
        } finally {
            setIsAssigning(false);
        }
    };

    return (
        <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity onPress={onClose} style={styles.closeBtn} disabled={isAssigning}>
                        <Ionicons name="close" size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>Assign Inventory Devices</Text>
                        <Text style={styles.headerSub}>
                            Search by city, part, model, or serial, then select one or more devices.
                        </Text>
                    </View>
                </View>

                <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
                    <View style={styles.searchCard}>
                        <Text style={styles.filterLabel}>City</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. Chicago"
                            placeholderTextColor="#9CA3AF"
                            value={filters.city}
                            onChangeText={(city) => setFilters((f) => ({ ...f, city }))}
                            autoCapitalize="words"
                            autoCorrect={false}
                        />
                        <Text style={styles.filterLabel}>Part Number</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. ONT-3200"
                            placeholderTextColor="#9CA3AF"
                            value={filters.partNumber}
                            onChangeText={(partNumber) => setFilters((f) => ({ ...f, partNumber }))}
                            autoCapitalize="none"
                            autoCorrect={false}
                        />
                        <Text style={styles.filterLabel}>Model Number</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. G-010G-A"
                            placeholderTextColor="#9CA3AF"
                            value={filters.modelNumber}
                            onChangeText={(modelNumber) => setFilters((f) => ({ ...f, modelNumber }))}
                            autoCapitalize="none"
                            autoCorrect={false}
                        />
                        <Text style={styles.filterLabel}>Serial Number</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. SN123456"
                            placeholderTextColor="#9CA3AF"
                            value={filters.serialNumber}
                            onChangeText={(serialNumber) => setFilters((f) => ({ ...f, serialNumber }))}
                            autoCapitalize="none"
                            autoCorrect={false}
                        />
                        <View style={styles.searchActions}>
                            <TouchableOpacity
                                style={[styles.searchBtn, isSearching && { opacity: 0.7 }]}
                                onPress={runSearch}
                                disabled={isSearching}
                            >
                                {isSearching ? (
                                    <ActivityIndicator size="small" color="#fff" />
                                ) : (
                                    <Ionicons name="search" size={16} color="#fff" />
                                )}
                                <Text style={styles.searchBtnText}>Search</Text>
                            </TouchableOpacity>
                            <TouchableOpacity style={styles.resetBtn} onPress={handleReset} disabled={isSearching}>
                                <Ionicons name="refresh" size={16} color="#374151" />
                                <Text style={styles.resetBtnText}>Reset</Text>
                            </TouchableOpacity>
                        </View>
                        <Text style={styles.hintText}>
                            Only devices with status <Text style={styles.hintAccent}>Available</Text> are shown.
                        </Text>
                    </View>

                    {selectedList.length > 0 ? (
                        <View style={styles.selectedCard}>
                            <Text style={styles.selectedTitle}>
                                Selected {selectedList.length} device{selectedList.length === 1 ? '' : 's'}
                            </Text>
                            <View style={styles.chipRow}>
                                {selectedList.map((device) => (
                                    <View key={device.id} style={styles.chip}>
                                        <Ionicons name="hardware-chip-outline" size={12} color="#F97316" />
                                        <Text style={styles.chipText} numberOfLines={1}>{deviceLabel(device)}</Text>
                                        <TouchableOpacity onPress={() => removeSelected(device.id)} hitSlop={8}>
                                            <Ionicons name="close-circle" size={16} color="#EA580C" />
                                        </TouchableOpacity>
                                    </View>
                                ))}
                            </View>
                        </View>
                    ) : null}

                    {isSearching ? (
                        <View style={styles.centered}>
                            <ActivityIndicator size="large" color="#F97316" />
                            <Text style={styles.emptyText}>Searching available inventory…</Text>
                        </View>
                    ) : null}

                    {!isSearching && error ? (
                        <Text style={styles.errorText}>{error}</Text>
                    ) : null}

                    {!isSearching && !error && !hasSearched ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>Enter filters above and press Search.</Text>
                            <Text style={styles.emptySub}>Leave fields blank to browse all available devices.</Text>
                        </View>
                    ) : null}

                    {!isSearching && !error && hasSearched && results.length === 0 ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>No available devices match your search.</Text>
                        </View>
                    ) : null}

                    {!isSearching && !error && results.length > 0 ? (
                        <View>
                            <Text style={styles.resultCount}>
                                Showing {results.length}{total > results.length ? ` of ${total}` : ''} available
                                device{results.length === 1 ? '' : 's'}
                            </Text>
                            {results.map((device) => {
                                const isCurrent = currentIds.has(device.id);
                                const isSelected = !!selected[device.id];
                                return (
                                    <TouchableOpacity
                                        key={device.id}
                                        style={[
                                            styles.resultRow,
                                            (isCurrent || isSelected) && styles.resultRowActive,
                                        ]}
                                        onPress={() => toggleSelect(device)}
                                        disabled={isCurrent || isAssigning}
                                        activeOpacity={0.7}
                                    >
                                        <View style={[styles.checkbox, (isCurrent || isSelected) && styles.checkboxOn]}>
                                            {(isCurrent || isSelected) ? (
                                                <Ionicons name="checkmark" size={14} color="#fff" />
                                            ) : null}
                                        </View>
                                        <View style={styles.deviceIcon}>
                                            <Ionicons name="hardware-chip-outline" size={18} color="#64748B" />
                                        </View>
                                        <View style={{ flex: 1 }}>
                                            <Text style={styles.deviceName} numberOfLines={1}>{deviceLabel(device)}</Text>
                                            <Text style={styles.deviceMeta} numberOfLines={2}>
                                                {[
                                                    device.partNumber && `Part: ${device.partNumber}`,
                                                    device.modelNumber && `Model: ${device.modelNumber}`,
                                                    device.serialNumber && `Serial: ${device.serialNumber}`,
                                                    device.stockLocation && `Stock Location: ${device.stockLocation}`,
                                                    device.manufacturer,
                                                ].filter(Boolean).join(' · ') || device.id}
                                            </Text>
                                            <View style={styles.badgeRow}>
                                                <View style={styles.statusBadge}>
                                                    <Text style={styles.statusBadgeText}>
                                                        {device.resourceStatus || 'Available'}
                                                    </Text>
                                                </View>
                                                {isCurrent ? (
                                                    <View style={styles.assignedBadge}>
                                                        <Text style={styles.assignedBadgeText}>Assigned</Text>
                                                    </View>
                                                ) : null}
                                            </View>
                                        </View>
                                    </TouchableOpacity>
                                );
                            })}
                        </View>
                    ) : null}
                </ScrollView>

                <View style={styles.footer}>
                    <Text style={styles.footerHint}>
                        {selectedList.length > 0
                            ? `${selectedList.length} device${selectedList.length === 1 ? '' : 's'} ready to assign`
                            : 'Select one or more devices to assign.'}
                    </Text>
                    <View style={styles.footerActions}>
                        <TouchableOpacity style={styles.cancelBtn} onPress={onClose} disabled={isAssigning}>
                            <Text style={styles.cancelBtnText}>Cancel</Text>
                        </TouchableOpacity>
                        <TouchableOpacity
                            style={[
                                styles.assignBtn,
                                (selectedList.length === 0 || isAssigning) && { opacity: 0.45 },
                            ]}
                            onPress={handleAssign}
                            disabled={selectedList.length === 0 || isAssigning}
                        >
                            {isAssigning ? (
                                <ActivityIndicator size="small" color="#fff" />
                            ) : (
                                <Ionicons name="checkmark-circle" size={16} color="#fff" />
                            )}
                            <Text style={styles.assignBtnText}>
                                Assign{selectedList.length > 0 ? ` ${selectedList.length}` : ''} Device
                                {selectedList.length === 1 ? '' : 's'}
                            </Text>
                        </TouchableOpacity>
                    </View>
                </View>
            </View>
        </Modal>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 12,
        padding: 16,
        paddingTop: 52,
        backgroundColor: '#fff',
        borderBottomWidth: 1,
        borderBottomColor: '#F3F4F6',
    },
    closeBtn: {
        width: 36,
        height: 36,
        borderRadius: 18,
        backgroundColor: '#F3F4F6',
        alignItems: 'center',
        justifyContent: 'center',
    },
    headerTitle: { fontSize: 18, fontWeight: '800', color: '#111827' },
    headerSub: { fontSize: 12, color: '#6B7280', marginTop: 4, lineHeight: 16 },
    content: { padding: 16, paddingBottom: 28 },
    searchCard: {
        backgroundColor: '#fff',
        borderRadius: 14,
        padding: 14,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        marginBottom: 12,
    },
    filterLabel: { fontSize: 11, fontWeight: '700', color: '#6B7280', marginBottom: 6, marginTop: 8 },
    input: {
        height: 42,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 10,
        paddingHorizontal: 12,
        fontSize: 14,
        color: '#111827',
        backgroundColor: '#F9FAFB',
    },
    searchActions: { flexDirection: 'row', gap: 8, marginTop: 14 },
    searchBtn: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#F97316',
        borderRadius: 10,
        paddingHorizontal: 14,
        height: 40,
    },
    searchBtnText: { fontSize: 13, fontWeight: '800', color: '#fff' },
    resetBtn: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        borderRadius: 10,
        paddingHorizontal: 12,
        height: 40,
        backgroundColor: '#F3F4F6',
    },
    resetBtnText: { fontSize: 13, fontWeight: '700', color: '#374151' },
    hintText: { marginTop: 10, fontSize: 11, color: '#9CA3AF' },
    hintAccent: { color: '#059669', fontWeight: '700' },
    selectedCard: {
        backgroundColor: '#FFF7ED',
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#FED7AA',
        padding: 12,
        marginBottom: 12,
    },
    selectedTitle: { fontSize: 12, fontWeight: '700', color: '#C2410C', marginBottom: 8 },
    chipRow: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
    chip: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 4,
        backgroundColor: '#fff',
        borderWidth: 1,
        borderColor: '#FED7AA',
        borderRadius: 16,
        paddingVertical: 4,
        paddingLeft: 8,
        paddingRight: 6,
        maxWidth: '100%',
    },
    chipText: { fontSize: 12, fontWeight: '600', color: '#9A3412', maxWidth: 140 },
    centered: { alignItems: 'center', paddingVertical: 36, gap: 8 },
    emptyText: { fontSize: 13, color: '#9CA3AF', textAlign: 'center' },
    emptySub: { fontSize: 11, color: '#D1D5DB', textAlign: 'center' },
    errorText: { fontSize: 13, color: '#DC2626', textAlign: 'center', paddingVertical: 24 },
    resultCount: { fontSize: 11, color: '#9CA3AF', marginBottom: 8 },
    resultRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 10,
        backgroundColor: '#fff',
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        padding: 12,
        marginBottom: 8,
    },
    resultRowActive: { borderColor: '#FDBA74', backgroundColor: '#FFF7ED' },
    checkbox: {
        width: 22,
        height: 22,
        borderRadius: 6,
        borderWidth: 1.5,
        borderColor: '#D1D5DB',
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: '#fff',
    },
    checkboxOn: { backgroundColor: '#F97316', borderColor: '#F97316' },
    deviceIcon: {
        width: 36,
        height: 36,
        borderRadius: 8,
        backgroundColor: '#F1F5F9',
        alignItems: 'center',
        justifyContent: 'center',
    },
    deviceName: { fontSize: 14, fontWeight: '700', color: '#111827' },
    deviceMeta: { fontSize: 11, color: '#6B7280', marginTop: 2, lineHeight: 15 },
    badgeRow: { flexDirection: 'row', gap: 6, marginTop: 6 },
    statusBadge: {
        backgroundColor: '#ECFDF5',
        borderRadius: 6,
        paddingHorizontal: 6,
        paddingVertical: 2,
        borderWidth: 1,
        borderColor: '#A7F3D0',
    },
    statusBadgeText: { fontSize: 10, fontWeight: '700', color: '#047857' },
    assignedBadge: {
        backgroundColor: '#F97316',
        borderRadius: 6,
        paddingHorizontal: 6,
        paddingVertical: 2,
    },
    assignedBadgeText: { fontSize: 10, fontWeight: '700', color: '#fff' },
    footer: {
        borderTopWidth: 1,
        borderTopColor: '#F3F4F6',
        backgroundColor: '#fff',
        padding: 16,
        paddingBottom: 28,
        gap: 10,
    },
    footerHint: { fontSize: 12, color: '#6B7280' },
    footerActions: { flexDirection: 'row', justifyContent: 'flex-end', gap: 8 },
    cancelBtn: {
        height: 42,
        borderRadius: 10,
        paddingHorizontal: 14,
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: '#F3F4F6',
    },
    cancelBtnText: { fontSize: 13, fontWeight: '800', color: '#374151' },
    assignBtn: {
        height: 42,
        borderRadius: 10,
        paddingHorizontal: 14,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#F97316',
    },
    assignBtnText: { fontSize: 13, fontWeight: '800', color: '#fff' },
});
