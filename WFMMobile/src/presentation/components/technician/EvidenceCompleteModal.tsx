// Modal form for structured completion evidence (serials, materials, tests, customer ack)
import React, { useState } from 'react';
import {
    View, Text, StyleSheet, Modal, TextInput, TouchableOpacity, ScrollView, Switch, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';

export interface EvidenceFormValue {
    installedSerials: string[];
    materialsUsed: { partNumber: string; quantity: number; unit: string }[];
    testResults: { name: string; value: string; passed: boolean }[];
    customerAcknowledgement: { name: string; signedAt: string };
    /** Present only for fiber equipment-replacement work orders. */
    faultyDeviceReturnedToWarehouse?: boolean;
}

interface Props {
    visible: boolean;
    onCancel: () => void;
    onSubmit: (evidence: EvidenceFormValue) => void;
    submitting?: boolean;
    /** Show the warehouse-return question. Default answer is No. */
    showFaultyDeviceWarehouseReturn?: boolean;
}

export function EvidenceCompleteModal({
    visible, onCancel, onSubmit, submitting, showFaultyDeviceWarehouseReturn,
}: Props) {
    const [serialsText, setSerialsText] = useState('');
    const [partNumber, setPartNumber] = useState('');
    const [partQty, setPartQty] = useState('1');
    const [materials, setMaterials] = useState<{ partNumber: string; quantity: number; unit: string }[]>([]);
    const [testName, setTestName] = useState('');
    const [testValue, setTestValue] = useState('');
    const [testPassed, setTestPassed] = useState(true);
    const [tests, setTests] = useState<{ name: string; value: string; passed: boolean }[]>([]);
    const [customerName, setCustomerName] = useState('');
    const [acked, setAcked] = useState(false);
    const [faultyReturned, setFaultyReturned] = useState<'yes' | 'no'>('no');

    const reset = () => {
        setSerialsText('');
        setPartNumber('');
        setPartQty('1');
        setMaterials([]);
        setTestName('');
        setTestValue('');
        setTestPassed(true);
        setTests([]);
        setCustomerName('');
        setAcked(false);
        setFaultyReturned('no');
    };

    const addMaterial = () => {
        const pn = partNumber.trim();
        const qty = Number(partQty);
        if (!pn || !Number.isFinite(qty) || qty <= 0) {
            Alert.alert('Material', 'Enter a part number and positive quantity.');
            return;
        }
        setMaterials((prev) => [...prev, { partNumber: pn, quantity: qty, unit: 'ea' }]);
        setPartNumber('');
        setPartQty('1');
    };

    const addTest = () => {
        const name = testName.trim();
        if (!name) {
            Alert.alert('Test result', 'Enter a test name.');
            return;
        }
        setTests((prev) => [...prev, { name, value: testValue.trim(), passed: testPassed }]);
        setTestName('');
        setTestValue('');
        setTestPassed(true);
    };

    const handleSubmit = () => {
        const serials = serialsText
            .split(/[\n,]+/)
            .map((s) => s.trim())
            .filter(Boolean);
        if (serials.length === 0) {
            Alert.alert(
                'Installed serials required',
                'Type real serial numbers in the first box (placeholder text does not count). Example: ONT-1001, DROP-2002',
            );
            return;
        }
        if (!acked || !customerName.trim()) {
            Alert.alert(
                'Customer acknowledgement',
                'Scroll down, enter the customer name, and turn on “Customer confirmed completion”.',
            );
            return;
        }
        onSubmit({
            installedSerials: serials,
            materialsUsed: materials,
            testResults: tests,
            customerAcknowledgement: {
                name: customerName.trim(),
                signedAt: new Date().toISOString(),
            },
            ...(showFaultyDeviceWarehouseReturn
                ? { faultyDeviceReturnedToWarehouse: faultyReturned === 'yes' }
                : {}),
        });
    };

    const handleCancel = () => {
        reset();
        onCancel();
    };

    return (
        <Modal visible={visible} animationType="slide" transparent onRequestClose={handleCancel}>
            <View style={styles.backdrop}>
                <View style={styles.sheet}>
                    <View style={styles.header}>
                        <Text style={styles.title}>Completion evidence</Text>
                        <TouchableOpacity onPress={handleCancel} hitSlop={8}>
                            <Ionicons name="close" size={22} color="#6B7280" />
                        </TouchableOpacity>
                    </View>
                    <ScrollView style={styles.body} keyboardShouldPersistTaps="handled">
                        <Text style={styles.label}>Installed serials (required — type them, don’t rely on placeholder)</Text>
                        <TextInput
                            style={[styles.input, styles.multiline]}
                            value={serialsText}
                            onChangeText={setSerialsText}
                            placeholder="e.g. ONT-1001, DROP-2002"
                            placeholderTextColor="#9CA3AF"
                            multiline
                        />

                        <Text style={styles.label}>Materials used</Text>
                        <View style={styles.row}>
                            <TextInput
                                style={[styles.input, { flex: 1 }]}
                                value={partNumber}
                                onChangeText={setPartNumber}
                                placeholder="Part number"
                            />
                            <TextInput
                                style={[styles.input, styles.qty]}
                                value={partQty}
                                onChangeText={setPartQty}
                                keyboardType="numeric"
                                placeholder="Qty"
                            />
                            <TouchableOpacity style={styles.addBtn} onPress={addMaterial}>
                                <Ionicons name="add" size={18} color="#fff" />
                            </TouchableOpacity>
                        </View>
                        {materials.map((m, idx) => (
                            <Text key={`${m.partNumber}-${idx}`} style={styles.chip}>
                                {m.partNumber} × {m.quantity}
                            </Text>
                        ))}

                        <Text style={styles.label}>Test results</Text>
                        <View style={styles.row}>
                            <TextInput
                                style={[styles.input, { flex: 1 }]}
                                value={testName}
                                onChangeText={setTestName}
                                placeholder="Test name"
                            />
                            <TextInput
                                style={[styles.input, { flex: 1 }]}
                                value={testValue}
                                onChangeText={setTestValue}
                                placeholder="Value"
                            />
                        </View>
                        <View style={styles.switchRow}>
                            <Text style={styles.switchLabel}>Passed</Text>
                            <Switch value={testPassed} onValueChange={setTestPassed} />
                            <TouchableOpacity style={styles.addBtn} onPress={addTest}>
                                <Ionicons name="add" size={18} color="#fff" />
                            </TouchableOpacity>
                        </View>
                        {tests.map((t, idx) => (
                            <Text key={`${t.name}-${idx}`} style={styles.chip}>
                                {t.name}: {t.value || '—'} ({t.passed ? 'pass' : 'fail'})
                            </Text>
                        ))}

                        <Text style={styles.label}>Customer acknowledgement</Text>
                        <TextInput
                            style={styles.input}
                            value={customerName}
                            onChangeText={setCustomerName}
                            placeholder="Customer name"
                        />
                        <View style={styles.switchRow}>
                            <Text style={styles.switchLabel}>Customer confirmed completion</Text>
                            <Switch value={acked} onValueChange={setAcked} />
                        </View>

                        {showFaultyDeviceWarehouseReturn ? (
                            <View>
                                <Text style={styles.label}>Is Faulty Device returned to Warehouse?</Text>
                                <View style={styles.radioRow}>
                                    {(['yes', 'no'] as const).map((option) => {
                                        const selected = faultyReturned === option;
                                        return (
                                            <TouchableOpacity
                                                key={option}
                                                style={styles.radioOption}
                                                onPress={() => setFaultyReturned(option)}
                                                accessibilityRole="radio"
                                                accessibilityState={{ selected }}
                                            >
                                                <Ionicons
                                                    name={selected ? 'radio-button-on' : 'radio-button-off'}
                                                    size={20}
                                                    color={selected ? '#6366F1' : '#6B7280'}
                                                />
                                                <Text style={styles.radioLabel}>
                                                    {option === 'yes' ? 'Yes' : 'No'}
                                                </Text>
                                            </TouchableOpacity>
                                        );
                                    })}
                                </View>
                            </View>
                        ) : null}
                    </ScrollView>

                    <View style={styles.footer}>
                        <TouchableOpacity style={styles.cancelBtn} onPress={handleCancel} disabled={!!submitting}>
                            <Text style={styles.cancelText}>Cancel</Text>
                        </TouchableOpacity>
                        <TouchableOpacity
                            style={[styles.submitBtn, submitting && { opacity: 0.6 }]}
                            onPress={handleSubmit}
                            disabled={!!submitting}
                        >
                            <Text style={styles.submitText}>{submitting ? 'Saving…' : 'Complete task'}</Text>
                        </TouchableOpacity>
                    </View>
                </View>
            </View>
        </Modal>
    );
}

const styles = StyleSheet.create({
    backdrop: { flex: 1, backgroundColor: 'rgba(0,0,0,0.4)', justifyContent: 'flex-end' },
    sheet: { backgroundColor: '#fff', borderTopLeftRadius: 16, borderTopRightRadius: 16, maxHeight: '90%' },
    header: {
        flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center',
        paddingHorizontal: 16, paddingVertical: 14, borderBottomWidth: 1, borderBottomColor: '#E5E7EB',
    },
    title: { fontSize: 17, fontWeight: '700', color: '#111827' },
    body: { paddingHorizontal: 16, paddingTop: 12, paddingBottom: 8 },
    label: { fontSize: 13, fontWeight: '600', color: '#374151', marginBottom: 6, marginTop: 10 },
    input: {
        borderWidth: 1, borderColor: '#D1D5DB', borderRadius: 8, paddingHorizontal: 10, paddingVertical: 8,
        fontSize: 14, color: '#111827', backgroundColor: '#F9FAFB',
    },
    multiline: { minHeight: 64, textAlignVertical: 'top' },
    row: { flexDirection: 'row', alignItems: 'center', gap: 8 },
    qty: { width: 64 },
    addBtn: {
        backgroundColor: '#6366F1', width: 36, height: 36, borderRadius: 8,
        alignItems: 'center', justifyContent: 'center',
    },
    chip: { fontSize: 12, color: '#4B5563', marginTop: 4 },
    switchRow: { flexDirection: 'row', alignItems: 'center', gap: 10, marginTop: 8 },
    switchLabel: { fontSize: 13, color: '#374151', flex: 1 },
    radioRow: { flexDirection: 'row', gap: 18, marginTop: 4, marginBottom: 8 },
    radioOption: { flexDirection: 'row', alignItems: 'center', gap: 6 },
    radioLabel: { fontSize: 14, color: '#111827' },
    footer: {
        flexDirection: 'row', gap: 10, padding: 16, borderTopWidth: 1, borderTopColor: '#E5E7EB',
    },
    cancelBtn: {
        flex: 1, borderWidth: 1, borderColor: '#D1D5DB', borderRadius: 10, paddingVertical: 12, alignItems: 'center',
    },
    cancelText: { color: '#4B5563', fontWeight: '600' },
    submitBtn: {
        flex: 1.4, backgroundColor: '#6366F1', borderRadius: 10, paddingVertical: 12, alignItems: 'center',
    },
    submitText: { color: '#fff', fontWeight: '700' },
});
