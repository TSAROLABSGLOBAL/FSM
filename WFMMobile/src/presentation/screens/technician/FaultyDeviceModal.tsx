// Search installed assigned inventory, then record a fault reason.
import React, { useEffect, useState } from 'react';
import {
    View, Text, StyleSheet, Modal, ScrollView, TextInput, TouchableOpacity,
    ActivityIndicator, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
    taskService,
    InventoryDevice,
    FaultyDevice,
    FAULT_REASONS,
    deviceLabel,
} from '../../../data/api/taskService';
import { isMockMode } from '../../../data/api/apiClient';

type SearchFilters = {
    partNumber: string;
    serialNumber: string;
    macId: string;
    assetTag: string;
    modelNumber: string;
};

const EMPTY_FILTERS: SearchFilters = {
    partNumber: '',
    serialNumber: '',
    macId: '',
    assetTag: '',
    modelNumber: '',
};

type Props = {
    visible: boolean;
    taskId: string;
    currentDeviceIds: string[];
    onClose: () => void;
    onMarked: (device: FaultyDevice) => void;
};

export default function FaultyDeviceModal({
    visible,
    taskId,
    currentDeviceIds,
    onClose,
    onMarked,
}: Props) {
    const [step, setStep] = useState<'search' | 'reason'>('search');
    const [filters, setFilters] = useState<SearchFilters>(EMPTY_FILTERS);
    const [results, setResults] = useState<InventoryDevice[]>([]);
    const [total, setTotal] = useState(0);
    const [isSearching, setIsSearching] = useState(false);
    const [hasSearched, setHasSearched] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [selected, setSelected] = useState<InventoryDevice | null>(null);
    const [faultReason, setFaultReason] = useState<string>('');
    const [notes, setNotes] = useState('');
    const [isSaving, setIsSaving] = useState(false);

    useEffect(() => {
        if (!visible) return;
        setStep('search');
        setFilters(EMPTY_FILTERS);
        setResults([]);
        setTotal(0);
        setHasSearched(false);
        setError(null);
        setSelected(null);
        setFaultReason('');
        setNotes('');
        setIsSaving(false);
    }, [visible]);

    const marked = new Set(currentDeviceIds);
    const notesRequired = faultReason === 'Other';
    const canDone = !!selected && !!faultReason && (!notesRequired || notes.trim().length > 0) && !isSaving;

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
            const { items, total: count } = await taskService.searchInstalledDevices(filters);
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

    const handleDone = async () => {
        if (!selected || !faultReason) return;
        if (notesRequired && !notes.trim()) {
            setError('Notes are required when the fault reason is Other.');
            return;
        }
        setIsSaving(true);
        setError(null);
        try {
            const saved = isMockMode()
                ? {
                    id: selected.id,
                    name: deviceLabel(selected),
                    partNumber: selected.partNumber,
                    serialNumber: selected.serialNumber,
                    macId: selected.macId,
                    assetTag: selected.assetTag,
                    modelNumber: selected.modelNumber,
                    manufacturer: selected.manufacturer,
                    resourceStatus: selected.resourceStatus,
                    lifecycleSubState: selected.lifecycleSubState,
                    type: selected['@type'],
                    faultReason,
                    notes: notes.trim() || undefined,
                }
                : await taskService.markDeviceFaulty(taskId, selected, faultReason, notes);
            onMarked(saved);
            onClose();
        } catch (e: any) {
            const message = e?.response?.data?.detail || e?.message || 'Failed to mark the device as faulty.';
            setError(String(message));
            Alert.alert('Error', String(message));
        } finally {
            setIsSaving(false);
        }
    };

    return (
        <Modal visible={visible} animationType="slide" onRequestClose={() => !isSaving && onClose()}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity
                        onPress={() => {
                            if (step === 'reason') {
                                setError(null);
                                setStep('search');
                                return;
                            }
                            if (!isSaving) onClose();
                        }}
                        style={styles.closeBtn}
                        disabled={isSaving}
                    >
                        <Ionicons name={step === 'reason' ? 'arrow-back' : 'close'} size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>
                            {step === 'search' ? 'Mark Device(s) Faulty' : 'Fault Reason'}
                        </Text>
                        <Text style={styles.headerSub}>
                            {step === 'search'
                                ? 'Search installed assigned devices by part, serial, MAC, asset tag, or model.'
                                : `Why is ${selected ? deviceLabel(selected) : 'this device'} faulty?`}
                        </Text>
                    </View>
                </View>

                {step === 'search' ? (
                    <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
                        <View style={styles.searchCard}>
                            <FilterField label="Part Number" value={filters.partNumber} placeholder="e.g. ONT-3200"
                                onChangeText={(partNumber) => setFilters((f) => ({ ...f, partNumber }))} />
                            <FilterField label="Serial Number" value={filters.serialNumber} placeholder="e.g. SN123456"
                                onChangeText={(serialNumber) => setFilters((f) => ({ ...f, serialNumber }))} />
                            <FilterField label="MAC Id" value={filters.macId} placeholder="e.g. 00:11:22:33:44:55"
                                onChangeText={(macId) => setFilters((f) => ({ ...f, macId }))} />
                            <FilterField label="Asset Tag" value={filters.assetTag} placeholder="e.g. AST-10021"
                                onChangeText={(assetTag) => setFilters((f) => ({ ...f, assetTag }))} />
                            <FilterField label="Model Number" value={filters.modelNumber} placeholder="e.g. DJE-2425G"
                                onChangeText={(modelNumber) => setFilters((f) => ({ ...f, modelNumber }))} />
                            <View style={styles.searchActions}>
                                <TouchableOpacity style={styles.searchBtn} onPress={runSearch} disabled={isSearching}>
                                    {isSearching
                                        ? <ActivityIndicator size="small" color="#fff" />
                                        : <Text style={styles.searchBtnText}>Search</Text>}
                                </TouchableOpacity>
                                <TouchableOpacity
                                    style={styles.resetBtn}
                                    onPress={() => {
                                        setFilters(EMPTY_FILTERS);
                                        setResults([]);
                                        setTotal(0);
                                        setHasSearched(false);
                                        setSelected(null);
                                        setError(null);
                                    }}
                                >
                                    <Text style={styles.resetBtnText}>Reset</Text>
                                </TouchableOpacity>
                            </View>
                            <Text style={styles.hint}>Installed devices in ASSIGNED state. Leave filters blank to browse.</Text>
                        </View>

                        {error ? <Text style={styles.errorText}>{error}</Text> : null}
                        {!isSearching && !hasSearched ? (
                            <Text style={styles.emptyText}>Enter filters and press Search.</Text>
                        ) : null}
                        {hasSearched && !isSearching && results.length === 0 ? (
                            <Text style={styles.emptyText}>No installed assigned devices match your search.</Text>
                        ) : null}
                        {hasSearched && results.length > 0 ? (
                            <Text style={styles.resultCount}>
                                Showing {results.length}{total > results.length ? ` of ${total}` : ''} device{results.length === 1 ? '' : 's'}
                            </Text>
                        ) : null}
                        {results.map((device) => {
                            const already = marked.has(device.id);
                            const isSelected = selected?.id === device.id;
                            return (
                                <TouchableOpacity
                                    key={device.id}
                                    style={[styles.resultRow, isSelected && styles.resultRowSelected, already && styles.resultRowDisabled]}
                                    disabled={already}
                                    onPress={() => setSelected(device)}
                                >
                                    <Ionicons
                                        name={isSelected ? 'radio-button-on' : 'radio-button-off'}
                                        size={20}
                                        color={already ? '#D1D5DB' : '#DC2626'}
                                    />
                                    <View style={{ flex: 1 }}>
                                        <Text style={styles.deviceName}>{deviceLabel(device)}</Text>
                                        <Text style={styles.deviceMeta} numberOfLines={2}>
                                            {[
                                                device.partNumber && `Part ${device.partNumber}`,
                                                device.serialNumber && `SN ${device.serialNumber}`,
                                                device.macId && `MAC ${device.macId}`,
                                                device.assetTag && `Asset ${device.assetTag}`,
                                                device.modelNumber && `Model ${device.modelNumber}`,
                                            ].filter(Boolean).join(' · ') || device.id}
                                        </Text>
                                    </View>
                                    {already ? <Text style={styles.markedBadge}>Marked</Text> : null}
                                </TouchableOpacity>
                            );
                        })}
                    </ScrollView>
                ) : (
                    <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
                        {selected ? (
                            <View style={styles.selectedCard}>
                                <Text style={styles.deviceName}>{deviceLabel(selected)}</Text>
                                <Text style={styles.deviceMeta}>{selected.id}</Text>
                            </View>
                        ) : null}
                        <Text style={styles.filterLabel}>Fault Reason<Text style={styles.required}>*</Text></Text>
                        {FAULT_REASONS.map((reason) => {
                            const selectedReason = faultReason === reason;
                            return (
                                <TouchableOpacity
                                    key={reason}
                                    style={[styles.reasonRow, selectedReason && styles.reasonRowSelected]}
                                    onPress={() => setFaultReason(reason)}
                                >
                                    <Ionicons
                                        name={selectedReason ? 'radio-button-on' : 'radio-button-off'}
                                        size={20}
                                        color="#DC2626"
                                    />
                                    <Text style={styles.reasonText}>
                                        {reason === 'Other' ? 'Other (specify in notes)' : reason}
                                    </Text>
                                </TouchableOpacity>
                            );
                        })}
                        <Text style={styles.filterLabel}>
                            Notes{notesRequired ? <Text style={styles.required}>*</Text> : ' (optional)'}
                        </Text>
                        <TextInput
                            style={styles.notes}
                            multiline
                            placeholder={notesRequired ? 'Describe the fault…' : 'Additional notes…'}
                            placeholderTextColor="#9CA3AF"
                            value={notes}
                            onChangeText={setNotes}
                            maxLength={1024}
                        />
                        {error ? <Text style={styles.errorText}>{error}</Text> : null}
                    </ScrollView>
                )}

                <View style={styles.footer}>
                    {step === 'search' ? (
                        <TouchableOpacity
                            style={[styles.primaryBtn, !selected && styles.primaryBtnDisabled]}
                            disabled={!selected}
                            onPress={() => {
                                setError(null);
                                setFaultReason('');
                                setNotes('');
                                setStep('reason');
                            }}
                        >
                            <Text style={styles.primaryBtnText}>Mark as Faulty</Text>
                        </TouchableOpacity>
                    ) : (
                        <View style={styles.footerRow}>
                            <TouchableOpacity
                                style={styles.backBtn}
                                disabled={isSaving}
                                onPress={() => {
                                    setError(null);
                                    setStep('search');
                                }}
                            >
                                <Ionicons name="arrow-back" size={16} color="#374151" />
                                <Text style={styles.backBtnText}>Back</Text>
                            </TouchableOpacity>
                            <TouchableOpacity
                                style={[styles.primaryBtn, styles.primaryBtnFlex, !canDone && styles.primaryBtnDisabled]}
                                disabled={!canDone}
                                onPress={handleDone}
                            >
                                {isSaving
                                    ? <ActivityIndicator size="small" color="#fff" />
                                    : <Text style={styles.primaryBtnText}>Done</Text>}
                            </TouchableOpacity>
                        </View>
                    )}
                </View>
            </View>
        </Modal>
    );
}

function FilterField({
    label, value, placeholder, onChangeText,
}: {
    label: string;
    value: string;
    placeholder: string;
    onChangeText: (value: string) => void;
}) {
    return (
        <>
            <Text style={styles.filterLabel}>{label}</Text>
            <TextInput
                style={styles.input}
                placeholder={placeholder}
                placeholderTextColor="#9CA3AF"
                value={value}
                onChangeText={onChangeText}
                autoCapitalize="none"
                autoCorrect={false}
            />
        </>
    );
}

export function FaultyDeviceDetailsModal({
    device,
    onClose,
}: {
    device: FaultyDevice | null;
    onClose: () => void;
}) {
    const rows: { label: string; value?: string }[] = device
        ? [
            { label: 'Name', value: device.name },
            { label: 'Device ID', value: device.id },
            { label: 'Part Number', value: device.partNumber },
            { label: 'Serial Number', value: device.serialNumber },
            { label: 'MAC Id', value: device.macId },
            { label: 'Asset Tag', value: device.assetTag },
            { label: 'Model Number', value: device.modelNumber },
            { label: 'Manufacturer', value: device.manufacturer },
            { label: 'Category', value: device.category },
            { label: 'Equipment Type', value: device.equipmentType },
            { label: 'Resource Status', value: 'Faulty' },
            { label: 'Lifecycle Sub State', value: device.lifecycleSubState },
            { label: 'Fault Reason', value: device.faultReason },
            { label: 'Notes', value: device.notes },
            { label: 'Type', value: device.type },
        ]
        : [];

    return (
        <Modal visible={!!device} animationType="slide" onRequestClose={onClose}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity onPress={onClose} style={styles.closeBtn}>
                        <Ionicons name="arrow-back" size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>Device Details</Text>
                        <Text style={styles.headerSub}>{device?.id}</Text>
                    </View>
                </View>
                <ScrollView contentContainerStyle={styles.content}>
                    {rows.filter((row) => row.value).map((row) => (
                        <View key={row.label} style={styles.detailRow}>
                            <Text style={styles.detailLabel}>{row.label}</Text>
                            <Text style={styles.detailValue}>{row.value}</Text>
                        </View>
                    ))}
                </ScrollView>
            </View>
        </Modal>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        paddingTop: 52,
        paddingHorizontal: 16,
        paddingBottom: 12,
        backgroundColor: '#fff',
        borderBottomWidth: 1,
        borderBottomColor: '#E5E7EB',
    },
    closeBtn: { width: 36, height: 36, alignItems: 'center', justifyContent: 'center' },
    headerTitle: { fontSize: 18, fontWeight: '800', color: '#111827' },
    headerSub: { fontSize: 12, color: '#6B7280', marginTop: 2 },
    content: { padding: 16, paddingBottom: 32 },
    searchCard: {
        backgroundColor: '#fff',
        borderRadius: 12,
        padding: 14,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        marginBottom: 12,
    },
    filterLabel: { fontSize: 12, fontWeight: '700', color: '#374151', marginBottom: 4, marginTop: 8 },
    required: { color: '#DC2626' },
    input: {
        height: 42,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 8,
        paddingHorizontal: 12,
        backgroundColor: '#fff',
        color: '#111827',
    },
    searchActions: { flexDirection: 'row', gap: 8, marginTop: 12 },
    searchBtn: {
        flex: 1,
        height: 42,
        borderRadius: 8,
        backgroundColor: '#F97316',
        alignItems: 'center',
        justifyContent: 'center',
    },
    searchBtnText: { color: '#fff', fontWeight: '800' },
    resetBtn: {
        height: 42,
        paddingHorizontal: 16,
        borderRadius: 8,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: '#fff',
    },
    resetBtnText: { color: '#374151', fontWeight: '700' },
    hint: { fontSize: 11, color: '#6B7280', marginTop: 8 },
    errorText: { color: '#DC2626', fontSize: 13, marginBottom: 8 },
    emptyText: { color: '#6B7280', fontSize: 13, textAlign: 'center', marginTop: 24 },
    resultCount: { fontSize: 12, color: '#6B7280', marginBottom: 8 },
    resultRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 10,
        backgroundColor: '#fff',
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 10,
        padding: 12,
        marginBottom: 8,
    },
    resultRowSelected: { borderColor: '#FECACA', backgroundColor: '#FEF2F2' },
    resultRowDisabled: { opacity: 0.7 },
    deviceName: { fontSize: 14, fontWeight: '700', color: '#111827' },
    deviceMeta: { fontSize: 11, color: '#6B7280', marginTop: 2 },
    markedBadge: { fontSize: 11, fontWeight: '800', color: '#DC2626' },
    selectedCard: {
        backgroundColor: '#FEF2F2',
        borderWidth: 1,
        borderColor: '#FECACA',
        borderRadius: 10,
        padding: 12,
        marginBottom: 8,
    },
    reasonRow: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 10,
        backgroundColor: '#fff',
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 10,
        padding: 12,
        marginBottom: 8,
    },
    reasonRowSelected: { borderColor: '#FECACA', backgroundColor: '#FEF2F2' },
    reasonText: { fontSize: 14, color: '#111827' },
    notes: {
        minHeight: 96,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 8,
        padding: 12,
        backgroundColor: '#fff',
        color: '#111827',
        textAlignVertical: 'top',
    },
    footer: {
        padding: 16,
        paddingBottom: 28,
        backgroundColor: '#fff',
        borderTopWidth: 1,
        borderTopColor: '#E5E7EB',
    },
    footerRow: { flexDirection: 'row', gap: 8, alignItems: 'center' },
    primaryBtn: {
        height: 46,
        borderRadius: 10,
        backgroundColor: '#DC2626',
        alignItems: 'center',
        justifyContent: 'center',
    },
    primaryBtnFlex: { flex: 1 },
    primaryBtnDisabled: { opacity: 0.45 },
    primaryBtnText: { color: '#fff', fontWeight: '800', fontSize: 15 },
    backBtn: {
        height: 46,
        paddingHorizontal: 14,
        borderRadius: 10,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        flexDirection: 'row',
        alignItems: 'center',
        gap: 4,
        backgroundColor: '#fff',
    },
    backBtnText: { color: '#374151', fontWeight: '700' },
    detailRow: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        gap: 12,
        paddingVertical: 10,
        borderBottomWidth: 1,
        borderBottomColor: '#E5E7EB',
    },
    detailLabel: { fontSize: 13, color: '#6B7280', flexShrink: 0 },
    detailValue: { fontSize: 13, color: '#111827', fontWeight: '600', flex: 1, textAlign: 'right' },
});
