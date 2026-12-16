// Search inventory materials and reserve quantities against a task (reservation number = task id).
// Also hosts the partial-unreserve and material-details modals used by the Reserve Materials pane.
import React, { useEffect, useMemo, useState } from 'react';
import {
    View, Text, StyleSheet, Modal, ScrollView, TextInput, TouchableOpacity,
    ActivityIndicator, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
    taskService,
    InventoryMaterial,
    TaskMaterial,
    materialStatusLabel,
} from '../../../data/api/taskService';
import { isMockMode } from '../../../data/api/apiClient';

export function materialErrorMessage(e: any, fallback: string): string {
    const data = e?.response?.data;
    return data?.detail || data?.message || fallback;
}

function parseQuantity(value: string | undefined): number {
    const n = Number((value ?? '').trim());
    return Number.isInteger(n) ? n : NaN;
}

// ─── Reserve ─────────────────────────────────────────────────────────────

type ReserveProps = {
    visible: boolean;
    taskId: string;
    currentMaterials: TaskMaterial[];
    onClose: () => void;
    onReserved: (materials: TaskMaterial[]) => void;
    /** Pre-populates the City filter with the task's location city. */
    defaultCity?: string;
};

type Selection = { material: InventoryMaterial; quantity: string };

export default function MaterialReserveModal({
    visible,
    taskId,
    currentMaterials,
    onClose,
    onReserved,
    defaultCity,
}: ReserveProps) {
    const initialCity = defaultCity?.trim() ?? '';
    const [city, setCity] = useState(initialCity);
    const [materialId, setMaterialId] = useState('');
    const [materialName, setMaterialName] = useState('');
    const [results, setResults] = useState<InventoryMaterial[]>([]);
    const [isSearching, setIsSearching] = useState(false);
    const [hasSearched, setHasSearched] = useState(false);
    const [isReserving, setIsReserving] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [selected, setSelected] = useState<Record<string, Selection>>({});

    useEffect(() => {
        if (!visible) return;
        setCity(initialCity);
        setMaterialId('');
        setMaterialName('');
        setResults([]);
        setHasSearched(false);
        setError(null);
        setIsReserving(false);
        setSelected({});
    }, [visible, initialCity]);

    const reservedById = useMemo(() => {
        const map = new Map<string, number>();
        currentMaterials.forEach((m) => map.set(m.materialId, m.reservedQuantity + m.confirmedQuantity));
        return map;
    }, [currentMaterials]);

    const selectedList = useMemo(() => Object.values(selected), [selected]);

    const invalidSelection = selectedList.find((s) => {
        const qty = parseQuantity(s.quantity);
        return !(qty >= 1 && qty <= s.material.quantity);
    });

    const runSearch = async () => {
        setIsSearching(true);
        setError(null);
        try {
            if (isMockMode()) {
                setResults([]);
                setHasSearched(true);
                return;
            }
            const items = await taskService.searchMaterials({ materialId, materialName, city });
            setResults(items);
            setHasSearched(true);
        } catch (e) {
            setError(materialErrorMessage(e, 'Unable to reach the inventory service. Please try again.'));
            setResults([]);
            setHasSearched(true);
        } finally {
            setIsSearching(false);
        }
    };

    const handleReset = () => {
        setCity(initialCity);
        setMaterialId('');
        setMaterialName('');
        setResults([]);
        setHasSearched(false);
        setError(null);
    };

    const toggleSelect = (material: InventoryMaterial) => {
        if (material.quantity <= 0) return;
        setSelected((prev) => {
            const next = { ...prev };
            if (next[material.materialId]) delete next[material.materialId];
            else next[material.materialId] = { material, quantity: '1' };
            return next;
        });
    };

    const setQuantity = (id: string, quantity: string) => {
        setSelected((prev) => (prev[id] ? { ...prev, [id]: { ...prev[id], quantity } } : prev));
    };

    const handleReserve = async () => {
        if (selectedList.length === 0 || invalidSelection) return;
        setIsReserving(true);
        try {
            const updated = await taskService.reserveTaskMaterials(
                taskId,
                selectedList.map((s) => ({ materialId: s.material.materialId, quantity: parseQuantity(s.quantity) })),
            );
            onReserved(updated);
            onClose();
        } catch (e) {
            Alert.alert('Error', materialErrorMessage(e, 'Failed to reserve materials for task.'));
        } finally {
            setIsReserving(false);
        }
    };

    return (
        <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity onPress={onClose} style={styles.closeBtn} disabled={isReserving}>
                        <Ionicons name="close" size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>Reserve Materials</Text>
                        <Text style={styles.headerSub}>
                            Search by city, material ID or name, select materials and enter the quantity required.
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
                            value={city}
                            onChangeText={setCity}
                            autoCapitalize="words"
                            autoCorrect={false}
                        />
                        <Text style={styles.filterLabel}>Material ID</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. RM-001"
                            placeholderTextColor="#9CA3AF"
                            value={materialId}
                            onChangeText={setMaterialId}
                            autoCapitalize="characters"
                            autoCorrect={false}
                        />
                        <Text style={styles.filterLabel}>Material Name</Text>
                        <TextInput
                            style={styles.input}
                            placeholder="e.g. Shingle"
                            placeholderTextColor="#9CA3AF"
                            value={materialName}
                            onChangeText={setMaterialName}
                            autoCorrect={false}
                        />
                        <View style={styles.searchActions}>
                            <TouchableOpacity
                                style={[styles.primaryBtnSmall, isSearching && { opacity: 0.7 }]}
                                onPress={runSearch}
                                disabled={isSearching}
                            >
                                {isSearching ? (
                                    <ActivityIndicator size="small" color="#fff" />
                                ) : (
                                    <Ionicons name="search" size={16} color="#fff" />
                                )}
                                <Text style={styles.primaryBtnText}>Search</Text>
                            </TouchableOpacity>
                            <TouchableOpacity style={styles.resetBtn} onPress={handleReset} disabled={isSearching}>
                                <Ionicons name="refresh" size={16} color="#374151" />
                                <Text style={styles.resetBtnText}>Reset</Text>
                            </TouchableOpacity>
                        </View>
                    </View>

                    {isSearching ? (
                        <View style={styles.centered}>
                            <ActivityIndicator size="large" color="#F97316" />
                            <Text style={styles.emptyText}>Searching materials…</Text>
                        </View>
                    ) : null}

                    {!isSearching && error ? <Text style={styles.errorText}>{error}</Text> : null}

                    {!isSearching && !error && !hasSearched ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>Enter a material ID or name and press Search.</Text>
                            <Text style={styles.emptySub}>Leave fields blank to browse all materials.</Text>
                        </View>
                    ) : null}

                    {!isSearching && !error && hasSearched && results.length === 0 ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>No materials match your search.</Text>
                        </View>
                    ) : null}

                    {!isSearching && !error && results.length > 0 ? (
                        <View>
                            <Text style={styles.resultCount}>
                                Showing {results.length} material{results.length === 1 ? '' : 's'}
                            </Text>
                            {results.map((material) => {
                                const sel = selected[material.materialId];
                                const outOfStock = material.quantity <= 0;
                                const alreadyReserved = reservedById.get(material.materialId);
                                const qty = sel ? parseQuantity(sel.quantity) : NaN;
                                const qtyInvalid = !!sel && !(qty >= 1 && qty <= material.quantity);
                                return (
                                    <View
                                        key={material.materialId}
                                        style={[styles.resultRow, sel && styles.resultRowActive, outOfStock && { opacity: 0.55 }]}
                                    >
                                        <TouchableOpacity
                                            style={styles.resultMain}
                                            onPress={() => toggleSelect(material)}
                                            disabled={outOfStock || isReserving}
                                            activeOpacity={0.7}
                                        >
                                            <View style={[styles.checkbox, sel && styles.checkboxOn]}>
                                                {sel ? <Ionicons name="checkmark" size={14} color="#fff" /> : null}
                                            </View>
                                            <View style={{ flex: 1 }}>
                                                <Text style={styles.itemName} numberOfLines={1}>{material.materialName}</Text>
                                                <Text style={styles.itemMeta} numberOfLines={3}>
                                                    {[
                                                        `ID: ${material.materialId}`,
                                                        material.packSize && `Pack: ${material.packSize}`,
                                                        material.manufacturer,
                                                        material.specifications,
                                                        material.stockLocation && `Stock Location: ${material.stockLocation}`,
                                                    ].filter(Boolean).join(' · ')}
                                                </Text>
                                                <View style={styles.badgeRow}>
                                                    <View style={[styles.qtyBadge, outOfStock && styles.qtyBadgeEmpty]}>
                                                        <Text style={[styles.qtyBadgeText, outOfStock && styles.qtyBadgeEmptyText]}>
                                                            Available: {material.quantity}
                                                        </Text>
                                                    </View>
                                                    {alreadyReserved ? (
                                                        <View style={styles.reservedBadge}>
                                                            <Text style={styles.reservedBadgeText}>Task has {alreadyReserved}</Text>
                                                        </View>
                                                    ) : null}
                                                </View>
                                            </View>
                                        </TouchableOpacity>
                                        {sel ? (
                                            <View style={styles.qtyRow}>
                                                <Text style={styles.qtyLabel}>Quantity required</Text>
                                                <TextInput
                                                    style={[styles.qtyInput, qtyInvalid && styles.qtyInputInvalid]}
                                                    value={sel.quantity}
                                                    onChangeText={(v) => setQuantity(material.materialId, v.replace(/[^0-9]/g, ''))}
                                                    keyboardType="number-pad"
                                                    editable={!isReserving}
                                                />
                                                {qtyInvalid ? (
                                                    <Text style={styles.qtyError}>1 – {material.quantity}</Text>
                                                ) : null}
                                            </View>
                                        ) : null}
                                    </View>
                                );
                            })}
                        </View>
                    ) : null}
                </ScrollView>

                <View style={styles.footer}>
                    <Text style={styles.footerHint}>
                        {selectedList.length > 0
                            ? `${selectedList.length} material${selectedList.length === 1 ? '' : 's'} selected · reservation ${taskId}`
                            : 'Select one or more materials to reserve.'}
                    </Text>
                    <View style={styles.footerActions}>
                        <TouchableOpacity style={styles.cancelBtn} onPress={onClose} disabled={isReserving}>
                            <Text style={styles.cancelBtnText}>Cancel</Text>
                        </TouchableOpacity>
                        <TouchableOpacity
                            style={[
                                styles.primaryBtn,
                                (selectedList.length === 0 || !!invalidSelection || isReserving) && { opacity: 0.45 },
                            ]}
                            onPress={handleReserve}
                            disabled={selectedList.length === 0 || !!invalidSelection || isReserving}
                        >
                            {isReserving ? (
                                <ActivityIndicator size="small" color="#fff" />
                            ) : (
                                <Ionicons name="checkmark-circle" size={16} color="#fff" />
                            )}
                            <Text style={styles.primaryBtnText}>
                                Reserve{selectedList.length > 0 ? ` ${selectedList.length}` : ''}
                            </Text>
                        </TouchableOpacity>
                    </View>
                </View>
            </View>
        </Modal>
    );
}

// ─── Unreserve (partial) ─────────────────────────────────────────────────

type UnreserveProps = {
    visible: boolean;
    taskId: string;
    materials: TaskMaterial[];
    onClose: () => void;
    onUnreserved: (materials: TaskMaterial[]) => void;
};

export function MaterialUnreserveModal({ visible, taskId, materials, onClose, onUnreserved }: UnreserveProps) {
    const [quantities, setQuantities] = useState<Record<string, string>>({});
    const [isSaving, setIsSaving] = useState(false);

    const reservable = useMemo(() => materials.filter((m) => m.reservedQuantity > 0), [materials]);

    useEffect(() => {
        if (!visible) return;
        setQuantities({});
        setIsSaving(false);
    }, [visible]);

    const entries = reservable
        .map((m) => ({ material: m, raw: quantities[m.materialId] ?? '' }))
        .filter((e) => e.raw.trim() !== '');
    const invalid = entries.some((e) => {
        const qty = parseQuantity(e.raw);
        return !(qty >= 1 && qty <= e.material.reservedQuantity);
    });
    const canSubmit = entries.length > 0 && !invalid && !isSaving;

    const handleSubmit = async () => {
        if (!canSubmit) return;
        setIsSaving(true);
        try {
            const updated = await taskService.unreserveTaskMaterials(
                taskId,
                entries.map((e) => ({ materialId: e.material.materialId, quantity: parseQuantity(e.raw) })),
            );
            onUnreserved(updated);
            onClose();
        } catch (e) {
            Alert.alert('Error', materialErrorMessage(e, 'Failed to unreserve materials.'));
        } finally {
            setIsSaving(false);
        }
    };

    return (
        <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity onPress={onClose} style={styles.closeBtn} disabled={isSaving}>
                        <Ionicons name="close" size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>Unreserve Materials</Text>
                        <Text style={styles.headerSub}>
                            Enter the quantity to return to inventory. Confirmed quantities must be released first.
                        </Text>
                    </View>
                </View>

                <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
                    {reservable.length === 0 ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>No reserved quantities to unreserve.</Text>
                        </View>
                    ) : (
                        reservable.map((m) => {
                            const raw = quantities[m.materialId] ?? '';
                            const qty = parseQuantity(raw);
                            const qtyInvalid = raw.trim() !== '' && !(qty >= 1 && qty <= m.reservedQuantity);
                            return (
                                <View key={m.materialId} style={styles.resultRow}>
                                    <View>
                                        <Text style={styles.itemName} numberOfLines={1}>{m.materialName}</Text>
                                        <Text style={styles.itemMeta}>
                                            {[`ID: ${m.materialId}`, m.packSize, `Reserved: ${m.reservedQuantity}`]
                                                .filter(Boolean).join(' · ')}
                                        </Text>
                                    </View>
                                    <View style={styles.qtyRow}>
                                        <Text style={styles.qtyLabel}>Unreserve</Text>
                                        <TextInput
                                            style={[styles.qtyInput, qtyInvalid && styles.qtyInputInvalid]}
                                            value={raw}
                                            placeholder="0"
                                            placeholderTextColor="#9CA3AF"
                                            onChangeText={(v) =>
                                                setQuantities((q) => ({ ...q, [m.materialId]: v.replace(/[^0-9]/g, '') }))
                                            }
                                            keyboardType="number-pad"
                                            editable={!isSaving}
                                        />
                                        <TouchableOpacity
                                            style={styles.allBtn}
                                            onPress={() =>
                                                setQuantities((q) => ({ ...q, [m.materialId]: String(m.reservedQuantity) }))
                                            }
                                            disabled={isSaving}
                                        >
                                            <Text style={styles.allBtnText}>All</Text>
                                        </TouchableOpacity>
                                        {qtyInvalid ? <Text style={styles.qtyError}>1 – {m.reservedQuantity}</Text> : null}
                                    </View>
                                </View>
                            );
                        })
                    )}
                </ScrollView>

                <View style={styles.footer}>
                    <View style={styles.footerActions}>
                        <TouchableOpacity style={styles.cancelBtn} onPress={onClose} disabled={isSaving}>
                            <Text style={styles.cancelBtnText}>Cancel</Text>
                        </TouchableOpacity>
                        <TouchableOpacity
                            style={[styles.dangerBtn, !canSubmit && { opacity: 0.45 }]}
                            onPress={handleSubmit}
                            disabled={!canSubmit}
                        >
                            {isSaving ? (
                                <ActivityIndicator size="small" color="#fff" />
                            ) : (
                                <Ionicons name="arrow-undo" size={16} color="#fff" />
                            )}
                            <Text style={styles.primaryBtnText}>Unreserve</Text>
                        </TouchableOpacity>
                    </View>
                </View>
            </View>
        </Modal>
    );
}

// ─── Details ─────────────────────────────────────────────────────────────

type DetailsProps = {
    visible: boolean;
    taskId: string;
    materials: TaskMaterial[];
    /** When set, only this material is shown. */
    focusMaterialId?: string | null;
    onClose: () => void;
};

export function MaterialDetailsModal({ visible, taskId, materials, focusMaterialId, onClose }: DetailsProps) {
    const [items, setItems] = useState<TaskMaterial[]>(materials);
    const [isLoading, setIsLoading] = useState(false);

    useEffect(() => {
        setItems(materials);
    }, [materials]);

    useEffect(() => {
        if (!visible || isMockMode()) return;
        let cancelled = false;
        setIsLoading(true);
        taskService
            .getTaskMaterials(taskId)
            .then((fresh) => {
                if (!cancelled) setItems(fresh);
            })
            .catch(() => {})
            .finally(() => {
                if (!cancelled) setIsLoading(false);
            });
        return () => {
            cancelled = true;
        };
    }, [visible, taskId]);

    const shown = focusMaterialId ? items.filter((m) => m.materialId === focusMaterialId) : items;

    return (
        <Modal visible={visible} animationType="slide" onRequestClose={onClose}>
            <View style={styles.screen}>
                <View style={styles.header}>
                    <TouchableOpacity onPress={onClose} style={styles.closeBtn}>
                        <Ionicons name="close" size={22} color="#111827" />
                    </TouchableOpacity>
                    <View style={{ flex: 1 }}>
                        <Text style={styles.headerTitle}>
                            {focusMaterialId ? 'Material Details' : 'Material(s) Details'}
                        </Text>
                        <Text style={styles.headerSub}>Reservation {taskId}</Text>
                    </View>
                    {isLoading ? <ActivityIndicator size="small" color="#F97316" /> : null}
                </View>

                <ScrollView contentContainerStyle={styles.content}>
                    {shown.length === 0 ? (
                        <View style={styles.centered}>
                            <Ionicons name="cube-outline" size={40} color="#D1D5DB" />
                            <Text style={styles.emptyText}>
                                {focusMaterialId ? 'This material is no longer reserved.' : 'No materials reserved.'}
                            </Text>
                        </View>
                    ) : (
                        shown.map((m) => (
                            <View key={m.materialId} style={styles.detailCard}>
                                <View style={styles.detailHeader}>
                                    <Text style={[styles.itemName, { flex: 1 }]}>{m.materialName}</Text>
                                    <View style={[styles.statusBadge, m.status !== 'RESERVED' && styles.statusBadgeConfirmed]}>
                                        <Text style={[styles.statusBadgeText, m.status !== 'RESERVED' && styles.statusBadgeConfirmedText]}>
                                            {materialStatusLabel(m.status)}
                                        </Text>
                                    </View>
                                </View>
                                <DetailRow label="Material ID" value={m.materialId} />
                                <DetailRow label="Pack Size" value={m.packSize} />
                                <DetailRow label="Manufacturer" value={m.manufacturer} />
                                <DetailRow label="Specifications" value={m.specifications} />
                                <DetailRow label="Reserved Qty" value={String(m.reservedQuantity)} />
                                <DetailRow label="Confirmed Qty" value={String(m.confirmedQuantity)} />
                                {m.availableQuantity != null ? (
                                    <DetailRow label="Available in Stock" value={String(m.availableQuantity)} />
                                ) : null}
                            </View>
                        ))
                    )}
                </ScrollView>
            </View>
        </Modal>
    );
}

function DetailRow({ label, value }: { label: string; value?: string }) {
    if (!value) return null;
    return (
        <View style={styles.detailRow}>
            <Text style={styles.detailLabel}>{label}</Text>
            <Text style={styles.detailValue}>{value}</Text>
        </View>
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
    primaryBtnSmall: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#F97316',
        borderRadius: 10,
        paddingHorizontal: 14,
        height: 40,
    },
    primaryBtnText: { fontSize: 13, fontWeight: '800', color: '#fff' },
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
    centered: { alignItems: 'center', paddingVertical: 36, gap: 8 },
    emptyText: { fontSize: 13, color: '#9CA3AF', textAlign: 'center' },
    emptySub: { fontSize: 11, color: '#D1D5DB', textAlign: 'center' },
    errorText: { fontSize: 13, color: '#DC2626', textAlign: 'center', paddingVertical: 24 },
    resultCount: { fontSize: 11, color: '#9CA3AF', marginBottom: 8 },
    resultRow: {
        backgroundColor: '#fff',
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        padding: 12,
        marginBottom: 8,
        gap: 10,
    },
    resultRowActive: { borderColor: '#FDBA74', backgroundColor: '#FFF7ED' },
    resultMain: { flexDirection: 'row', alignItems: 'center', gap: 10 },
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
    itemName: { fontSize: 14, fontWeight: '700', color: '#111827' },
    itemMeta: { fontSize: 11, color: '#6B7280', marginTop: 2, lineHeight: 15 },
    badgeRow: { flexDirection: 'row', gap: 6, marginTop: 6 },
    qtyBadge: {
        backgroundColor: '#ECFDF5',
        borderRadius: 6,
        paddingHorizontal: 6,
        paddingVertical: 2,
        borderWidth: 1,
        borderColor: '#A7F3D0',
    },
    qtyBadgeText: { fontSize: 10, fontWeight: '700', color: '#047857' },
    qtyBadgeEmpty: { backgroundColor: '#FEF2F2', borderColor: '#FECACA' },
    qtyBadgeEmptyText: { color: '#B91C1C' },
    reservedBadge: { backgroundColor: '#F97316', borderRadius: 6, paddingHorizontal: 6, paddingVertical: 2 },
    reservedBadgeText: { fontSize: 10, fontWeight: '700', color: '#fff' },
    qtyRow: { flexDirection: 'row', alignItems: 'center', gap: 8, flexWrap: 'wrap' },
    qtyLabel: { fontSize: 12, fontWeight: '600', color: '#374151' },
    qtyInput: {
        width: 72,
        height: 36,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 8,
        paddingHorizontal: 10,
        fontSize: 14,
        color: '#111827',
        backgroundColor: '#fff',
        textAlign: 'center',
    },
    qtyInputInvalid: { borderColor: '#F87171' },
    qtyError: { fontSize: 11, color: '#DC2626' },
    allBtn: { borderRadius: 8, paddingHorizontal: 10, height: 36, justifyContent: 'center', backgroundColor: '#F3F4F6' },
    allBtnText: { fontSize: 12, fontWeight: '700', color: '#374151' },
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
    primaryBtn: {
        height: 42,
        borderRadius: 10,
        paddingHorizontal: 14,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#F97316',
    },
    dangerBtn: {
        height: 42,
        borderRadius: 10,
        paddingHorizontal: 14,
        flexDirection: 'row',
        alignItems: 'center',
        gap: 6,
        backgroundColor: '#DC2626',
    },
    detailCard: {
        backgroundColor: '#fff',
        borderRadius: 12,
        borderWidth: 1,
        borderColor: '#E5E7EB',
        padding: 14,
        marginBottom: 10,
        gap: 6,
    },
    detailHeader: { flexDirection: 'row', alignItems: 'center', gap: 8, marginBottom: 4 },
    detailRow: { flexDirection: 'row', gap: 8 },
    detailLabel: { width: 120, fontSize: 12, color: '#6B7280' },
    detailValue: { flex: 1, fontSize: 12, fontWeight: '600', color: '#111827' },
    statusBadge: {
        backgroundColor: '#FFF7ED',
        borderRadius: 6,
        paddingHorizontal: 6,
        paddingVertical: 2,
        borderWidth: 1,
        borderColor: '#FED7AA',
    },
    statusBadgeText: { fontSize: 10, fontWeight: '700', color: '#C2410C' },
    statusBadgeConfirmed: { backgroundColor: '#ECFDF5', borderColor: '#A7F3D0' },
    statusBadgeConfirmedText: { color: '#047857' },
});
