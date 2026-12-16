import React, { useCallback, useEffect, useState } from 'react';
import {
    ActivityIndicator,
    FlatList,
    StyleSheet,
    Text,
    TextInput,
    TouchableOpacity,
    View,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
    AssetReservation,
    InventoryDevice,
    inventoryService,
} from '../../../data/api/inventoryService';

type Props = {
    taskId: string;
    /** Task title / BPMN user-task name — drives replacement-specific actions. */
    taskTitle?: string;
};

function isReplaceTask(title?: string): boolean {
    const t = (title ?? '').toLowerCase();
    return t.includes('replace equipment') || t.includes('replace_equipment');
}

function isReserveTask(title?: string): boolean {
    const t = (title ?? '').toLowerCase();
    return t.includes('reserve replacement') || t.includes('reserve_replacement');
}

export function AssetReservePanel({ taskId, taskTitle }: Props) {
    const [enabled, setEnabled] = useState(false);
    const [provider, setProvider] = useState('noop');
    const [query, setQuery] = useState('');
    const [results, setResults] = useState<InventoryDevice[]>([]);
    const [assets, setAssets] = useState<AssetReservation[]>([]);
    const [serialDrafts, setSerialDrafts] = useState<Record<string, string>>({});
    const [faultySerial, setFaultySerial] = useState('');
    const [oldSerial, setOldSerial] = useState('');
    const [newSerial, setNewSerial] = useState('');
    const [assignedReplacement, setAssignedReplacement] = useState<InventoryDevice | null>(null);
    const [loading, setLoading] = useState(false);
    const [message, setMessage] = useState<string | null>(null);

    const replacementMode = isReplaceTask(taskTitle);
    const showSearch = !replacementMode || isReserveTask(taskTitle) || !taskTitle;

    const refresh = useCallback(async () => {
        const info = await inventoryService.getProvider();
        setEnabled(info.enabled);
        setProvider(info.provider);
        if (isReplaceTask(taskTitle)) {
            try {
                const found = await inventoryService.faultReplacement(taskId);
                const assigned = found.assignedReplacement ?? found.faultyDevice;
                if (found.assignedReplacement) {
                    setAssignedReplacement(found.assignedReplacement);
                    setNewSerial(found.assignedReplacement.serialNumber ?? '');
                }
                if (found.faultyDevice?.serialNumber) {
                    setOldSerial((current) => current || found.faultyDevice?.serialNumber || '');
                }
                if (!assigned && found.message) {
                    setMessage(found.message);
                }
            } catch {
                setAssignedReplacement(null);
            }
        }
        if (!info.enabled) return;
        try {
            const list = await inventoryService.listAssets(taskId);
            setAssets(list);
            setSerialDrafts((prev) => {
                const next = { ...prev };
                for (const a of list) {
                    if (next[a.id] === undefined) {
                        next[a.id] = a.confirmed_serial_number || a.serial_number || '';
                    }
                }
                return next;
            });
        } catch {
            setAssets([]);
        }
    }, [taskId, taskTitle]);

    useEffect(() => {
        refresh();
    }, [refresh]);

    const onTechnicianConfirm = async () => {
        if (!oldSerial.trim() || !newSerial.trim()) {
            setMessage('Enter the old device serial and the replacement serial');
            return;
        }
        setLoading(true);
        setMessage(null);
        try {
            const result = await inventoryService.technicianConfirm(taskId, {
                oldSerialNumber: oldSerial.trim(),
                newSerialNumber: newSerial.trim(),
                replacementResourceId: assignedReplacement?.id,
                notes: 'Technician confirmed replacement on site',
            });
            setMessage(
                result.ok === false
                    ? String(result.message ?? 'Confirmation failed')
                    : 'Replacement confirmed and inventory updated',
            );
            if (enabled) await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Confirmation failed');
        } finally {
            setLoading(false);
        }
    };

    if (!enabled && !replacementMode) {
        return null;
    }

    const replacementSearch = isReserveTask(taskTitle) || replacementMode;

    const onSearch = async () => {
        setLoading(true);
        setMessage(null);
        try {
            if (replacementSearch) {
                const found = await inventoryService.faultReplacement(taskId);
                const devices = found.replacements ?? [];
                setResults(devices);
                if (found.status === 'insufficient_inventory' || !devices.length) {
                    setMessage(found.message ?? 'No replacement in warehouse, store, or van');
                } else if (!found.ok && found.message) {
                    setMessage(found.message);
                }
            } else {
                const devices = await inventoryService.searchDevices({
                    q: query.trim() || undefined,
                    partNumber: query.trim() || undefined,
                });
                setResults(devices);
                if (!devices.length) setMessage('No available devices found');
            }
        } catch (e: any) {
            setMessage(e?.message ?? 'Search failed');
        } finally {
            setLoading(false);
        }
    };

    const onReserve = async (device: InventoryDevice) => {
        setLoading(true);
        setMessage(null);
        try {
            if (replacementSearch) {
                const result = await inventoryService.reserveReplacement(taskId, device.id);
                if (result.ok === false) {
                    setMessage(String(result.message ?? 'Reserve failed'));
                } else {
                    setMessage(`Reserved ${device.partNumber || device.id}`);
                    setResults((prev) => prev.filter((d) => d.id !== device.id));
                }
            } else {
                await inventoryService.reserve(taskId, device);
                setMessage(`Reserved ${device.partNumber || device.id}`);
                setResults((prev) => prev.filter((d) => d.id !== device.id));
            }
            await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Reserve failed');
        } finally {
            setLoading(false);
        }
    };

    const onConfirmReplacement = async () => {
        setLoading(true);
        setMessage(null);
        try {
            const result = await inventoryService.confirmReplacement(taskId, {
                faultCode: 'ONT-HW-FAIL',
                reason: 'Equipment replacement',
            });
            setMessage(
                result.ok === false
                    ? String(result.message ?? 'Replacement failed')
                    : `Replacement ${String(result.status ?? 'confirmed')}`,
            );
            await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Replacement failed');
        } finally {
            setLoading(false);
        }
    };

    const onDisposition = async () => {
        setLoading(true);
        setMessage(null);
        try {
            const result = await inventoryService.recordDisposition(taskId, {
                action: 'RMA',
                notes: 'Recovered during equipment replacement',
            });
            setMessage(
                result.ok === false
                    ? String(result.message ?? 'Disposition failed')
                    : 'Disposition recorded',
            );
            await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Disposition failed');
        } finally {
            setLoading(false);
        }
    };

    const onCustody = async (
        asset: AssetReservation,
        eventType: 'collected' | 'unavailable' | 'returned' | 'installed',
    ) => {
        setLoading(true);
        setMessage(null);
        try {
            const serial = (serialDrafts[asset.id] || '').trim();
            const result = await inventoryService.recordCustody(taskId, asset.id, {
                event_type: eventType,
                serial_number: serial || undefined,
                location: asset.collection_location,
            });
            if (eventType === 'unavailable') {
                const alts = result.alternatives ?? [];
                if (alts.length) {
                    setMessage(
                        `Unavailable — try alternate: ${alts
                            .slice(0, 2)
                            .map((a: any) => a.partNumber || a.id)
                            .join(', ')}`,
                    );
                    setResults(
                        alts.map((a: any) => ({
                            id: a.id,
                            partNumber: a.partNumber,
                            serialNumber: a.serialNumber,
                            stockLocation: a.stockLocation,
                        })),
                    );
                } else if (result.reschedule_suggested) {
                    setMessage('Unavailable — reschedule suggested (no alternates)');
                } else {
                    setMessage('Marked unavailable');
                }
            } else {
                setMessage(
                    eventType === 'collected'
                        ? `Collected${serial ? ` · ${serial}` : ''}`
                        : eventType === 'installed'
                          ? `Installed${serial ? ` · ${serial}` : ''}`
                          : `Recorded ${eventType}`,
                );
            }
            await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Custody update failed');
        } finally {
            setLoading(false);
        }
    };

    const onFaultyReturn = async () => {
        const serial = faultySerial.trim();
        if (!serial) {
            setMessage('Enter the faulty equipment serial');
            return;
        }
        setLoading(true);
        setMessage(null);
        try {
            await inventoryService.recordFaultyReturn(taskId, {
                serial_number: serial,
                notes: 'Faulty equipment recovered during replacement',
            });
            setMessage(`Faulty returned · ${serial}`);
            setFaultySerial('');
            await refresh();
        } catch (e: any) {
            setMessage(e?.response?.data?.detail ?? e?.message ?? 'Faulty return failed');
        } finally {
            setLoading(false);
        }
    };

    const activeAssets = assets.filter(
        (a) =>
            a.status === 'reserved' ||
            a.status === 'in_custody' ||
            a.status === 'collected' ||
            a.status === 'installed' ||
            a.custody_status === 'collected' ||
            a.custody_status === 'installed',
    );
    const faultyAssets = assets.filter(
        (a) =>
            a.status === 'faulty_returned' ||
            a.status === 'faulty_returned_synced' ||
            a.custody_status === 'faulty_returned',
    );

    return (
        <View style={styles.card}>
            <Text style={styles.sectionTitle}>Assets ({provider})</Text>
            {activeAssets.length > 0 ? (
                <View style={styles.reservedBlock}>
                    {activeAssets.map((a) => (
                        <View key={a.id} style={styles.assetBlock}>
                            <Text style={styles.reservedLine}>
                                {a.part_number || a.external_resource_id}
                                {a.serial_number ? ` · reserved ${a.serial_number}` : ''}
                                {a.collection_location ? ` @ ${a.collection_location}` : ''}
                            </Text>
                            <Text style={styles.statusMeta}>
                                {a.status}
                                {a.custody_status ? ` · custody ${a.custody_status}` : ''}
                                {a.confirmed_serial_number
                                    ? ` · confirmed ${a.confirmed_serial_number}`
                                    : ''}
                            </Text>
                            {(a.status === 'reserved' || a.status === 'in_custody') &&
                                a.custody_status !== 'installed' && (
                                <>
                                    <TextInput
                                        style={styles.serialInput}
                                        placeholder="Confirm / scan serial"
                                        placeholderTextColor="#9CA3AF"
                                        value={serialDrafts[a.id] ?? ''}
                                        onChangeText={(t) =>
                                            setSerialDrafts((prev) => ({ ...prev, [a.id]: t }))
                                        }
                                        autoCapitalize="characters"
                                    />
                                    <View style={styles.actionRow}>
                                        {a.custody_status !== 'collected' ? (
                                            <>
                                                <TouchableOpacity
                                                    style={styles.collectBtn}
                                                    onPress={() => onCustody(a, 'collected')}
                                                    disabled={loading}
                                                >
                                                    <Text style={styles.actionBtnText}>Collect</Text>
                                                </TouchableOpacity>
                                                <TouchableOpacity
                                                    style={styles.unavailableBtn}
                                                    onPress={() => onCustody(a, 'unavailable')}
                                                    disabled={loading}
                                                >
                                                    <Text style={styles.actionBtnText}>Unavailable</Text>
                                                </TouchableOpacity>
                                            </>
                                        ) : (
                                            <>
                                                <TouchableOpacity
                                                    style={styles.installBtn}
                                                    onPress={() => onCustody(a, 'installed')}
                                                    disabled={loading}
                                                >
                                                    <Text style={styles.actionBtnText}>Install</Text>
                                                </TouchableOpacity>
                                                <TouchableOpacity
                                                    style={styles.unavailableBtn}
                                                    onPress={() => onCustody(a, 'returned')}
                                                    disabled={loading}
                                                >
                                                    <Text style={styles.actionBtnText}>Return unused</Text>
                                                </TouchableOpacity>
                                            </>
                                        )}
                                    </View>
                                </>
                            )}
                        </View>
                    ))}
                </View>
            ) : (
                <Text style={styles.hint}>No reserved assets yet</Text>
            )}

            {replacementMode ? (
                <View style={styles.faultyBlock}>
                    <Text style={styles.faultyTitle}>Confirm replacement</Text>
                    {assignedReplacement ? (
                        <Text style={styles.reservedLine}>
                            Assigned {assignedReplacement.partNumber || assignedReplacement.id}
                            {assignedReplacement.serialNumber
                                ? ` · ${assignedReplacement.serialNumber}`
                                : ''}
                            {assignedReplacement.stockLocation
                                ? ` @ ${assignedReplacement.stockLocation}`
                                : ''}
                        </Text>
                    ) : (
                        <Text style={styles.hint}>No replacement is assigned to this task yet</Text>
                    )}
                    <TextInput
                        style={styles.serialInput}
                        placeholder="Old faulty device serial"
                        placeholderTextColor="#9CA3AF"
                        value={oldSerial}
                        onChangeText={setOldSerial}
                        autoCapitalize="characters"
                    />
                    <TextInput
                        style={styles.serialInput}
                        placeholder="New device serial installed"
                        placeholderTextColor="#9CA3AF"
                        value={newSerial}
                        onChangeText={setNewSerial}
                        autoCapitalize="characters"
                    />
                    <TouchableOpacity
                        style={styles.installBtn}
                        onPress={onTechnicianConfirm}
                        disabled={loading}
                    >
                        <Text style={styles.actionBtnText}>Submit confirmation</Text>
                    </TouchableOpacity>
                    <Text style={styles.faultyTitle}>Return faulty equipment</Text>
                    {faultyAssets.length > 0 ? (
                        faultyAssets.map((a) => (
                            <Text key={a.id} style={styles.reservedLine}>
                                Faulty · {a.serial_number || a.confirmed_serial_number} ({a.status})
                            </Text>
                        ))
                    ) : (
                        <>
                            <TextInput
                                style={styles.serialInput}
                                placeholder="Faulty serial / asset ID"
                                placeholderTextColor="#9CA3AF"
                                value={faultySerial}
                                onChangeText={setFaultySerial}
                                autoCapitalize="characters"
                            />
                            <TouchableOpacity
                                style={styles.faultyBtn}
                                onPress={onFaultyReturn}
                                disabled={loading}
                            >
                                <Text style={styles.actionBtnText}>Return faulty</Text>
                            </TouchableOpacity>
                            <View style={styles.actionRow}>
                                <TouchableOpacity
                                    style={styles.installBtn}
                                    onPress={onConfirmReplacement}
                                    disabled={loading}
                                >
                                    <Text style={styles.actionBtnText}>Confirm replacement</Text>
                                </TouchableOpacity>
                                <TouchableOpacity
                                    style={styles.collectBtn}
                                    onPress={onDisposition}
                                    disabled={loading}
                                >
                                    <Text style={styles.actionBtnText}>Record disposition</Text>
                                </TouchableOpacity>
                            </View>
                        </>
                    )}
                </View>
            ) : null}

            {showSearch ? (
                <>
                    <View style={styles.searchRow}>
                        <TextInput
                            style={styles.input}
                            placeholder="Part # or serial"
                            placeholderTextColor="#9CA3AF"
                            value={query}
                            onChangeText={setQuery}
                            autoCapitalize="characters"
                        />
                        <TouchableOpacity style={styles.searchBtn} onPress={onSearch} disabled={loading}>
                            {loading ? (
                                <ActivityIndicator color="#fff" size="small" />
                            ) : (
                                <Ionicons name="search" size={18} color="#fff" />
                            )}
                        </TouchableOpacity>
                    </View>
                    {message ? <Text style={styles.message}>{message}</Text> : null}
                    <FlatList
                        data={results}
                        keyExtractor={(item) => item.id}
                        scrollEnabled={false}
                        renderItem={({ item }) => (
                            <View style={styles.resultRow}>
                                <View style={{ flex: 1 }}>
                                    <Text style={styles.resultTitle}>
                                        {item.partNumber || item.name || item.id}
                                    </Text>
                                    <Text style={styles.resultMeta}>
                                        {[item.serialNumber, item.stockLocation].filter(Boolean).join(' · ')}
                                    </Text>
                                </View>
                                <TouchableOpacity style={styles.reserveBtn} onPress={() => onReserve(item)}>
                                    <Text style={styles.reserveBtnText}>Reserve</Text>
                                </TouchableOpacity>
                            </View>
                        )}
                    />
                </>
            ) : (
                message ? <Text style={styles.message}>{message}</Text> : null
            )}
        </View>
    );
}

const styles = StyleSheet.create({
    card: {
        backgroundColor: '#fff',
        borderRadius: 12,
        padding: 16,
        marginBottom: 12,
        borderWidth: 1,
        borderColor: '#E5E7EB',
    },
    sectionTitle: { fontSize: 16, fontWeight: '600', color: '#111827', marginBottom: 10 },
    hint: { color: '#6B7280', fontSize: 13, marginBottom: 8 },
    reservedBlock: { marginBottom: 10, gap: 8 },
    assetBlock: {
        paddingBottom: 8,
        borderBottomWidth: StyleSheet.hairlineWidth,
        borderBottomColor: '#E5E7EB',
        gap: 6,
    },
    reservedLine: { color: '#065F46', fontSize: 13 },
    statusMeta: { color: '#6B7280', fontSize: 12 },
    serialInput: {
        borderWidth: 1,
        borderColor: '#D1D5DB',
        borderRadius: 8,
        paddingHorizontal: 12,
        paddingVertical: 8,
        color: '#111827',
    },
    actionRow: { flexDirection: 'row', gap: 8, flexWrap: 'wrap' },
    collectBtn: {
        backgroundColor: '#2563EB',
        paddingHorizontal: 12,
        paddingVertical: 8,
        borderRadius: 8,
    },
    installBtn: {
        backgroundColor: '#059669',
        paddingHorizontal: 12,
        paddingVertical: 8,
        borderRadius: 8,
    },
    unavailableBtn: {
        backgroundColor: '#B45309',
        paddingHorizontal: 12,
        paddingVertical: 8,
        borderRadius: 8,
    },
    faultyBlock: {
        marginTop: 8,
        marginBottom: 10,
        gap: 8,
        paddingTop: 8,
        borderTopWidth: StyleSheet.hairlineWidth,
        borderTopColor: '#E5E7EB',
    },
    faultyTitle: { fontSize: 14, fontWeight: '600', color: '#991B1B' },
    faultyBtn: {
        backgroundColor: '#991B1B',
        paddingHorizontal: 12,
        paddingVertical: 10,
        borderRadius: 8,
        alignItems: 'center',
    },
    actionBtnText: { color: '#fff', fontWeight: '600', fontSize: 13 },
    searchRow: { flexDirection: 'row', gap: 8, marginBottom: 8, marginTop: 4 },
    input: {
        flex: 1,
        borderWidth: 1,
        borderColor: '#D1D5DB',
        borderRadius: 8,
        paddingHorizontal: 12,
        paddingVertical: 8,
        color: '#111827',
    },
    searchBtn: {
        backgroundColor: '#2563EB',
        borderRadius: 8,
        paddingHorizontal: 14,
        justifyContent: 'center',
    },
    message: { color: '#B45309', fontSize: 12, marginBottom: 6 },
    resultRow: {
        flexDirection: 'row',
        alignItems: 'center',
        paddingVertical: 10,
        borderTopWidth: StyleSheet.hairlineWidth,
        borderTopColor: '#E5E7EB',
        gap: 8,
    },
    resultTitle: { fontSize: 14, fontWeight: '500', color: '#111827' },
    resultMeta: { fontSize: 12, color: '#6B7280', marginTop: 2 },
    reserveBtn: {
        backgroundColor: '#059669',
        paddingHorizontal: 12,
        paddingVertical: 8,
        borderRadius: 8,
    },
    reserveBtnText: { color: '#fff', fontWeight: '600', fontSize: 13 },
});
