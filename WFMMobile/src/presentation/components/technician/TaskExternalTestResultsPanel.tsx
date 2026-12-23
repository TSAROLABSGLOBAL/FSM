import React, { useEffect, useState } from 'react';
import {
    Alert,
    Linking,
    StyleSheet,
    Text,
    TouchableOpacity,
    View,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { isMockMode } from '../../../data/api/apiClient';
import {
    ExternalTestResult,
    TestMeasurement,
    taskService,
} from '../../../data/api/taskService';

type Props = {
    taskId: string;
    refreshNonce?: number;
};

function hasText(value: unknown): boolean {
    return value != null && String(value).trim() !== '';
}

function formatDateTime(value?: string | null): string {
    if (!value) return '';
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
}

function formatBytes(size?: number | null): string {
    if (size == null || !Number.isFinite(size)) return '';
    if (size < 1024) return `${size} B`;
    if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
    return `${(size / (1024 * 1024)).toFixed(1)} MB`;
}

function formatValue(value: unknown): string {
    if (value == null || value === '') return '—';
    if (typeof value === 'object') {
        try {
            return JSON.stringify(value);
        } catch {
            return String(value);
        }
    }
    return String(value);
}

function statusTone(status?: string | null): { bg: string; fg: string; border: string } {
    const normalized = (status || '').toLowerCase();
    if (normalized === 'passed' || normalized === 'linked' || normalized === 'attached') {
        return { bg: '#ECFDF5', fg: '#065F46', border: '#A7F3D0' };
    }
    if (normalized === 'failed' || normalized === 'error' || normalized === 'rejected') {
        return { bg: '#FEF2F2', fg: '#991B1B', border: '#FECACA' };
    }
    if (normalized === 'late' || normalized === 'pending' || normalized === 'pending_task') {
        return { bg: '#FFFBEB', fg: '#92400E', border: '#FDE68A' };
    }
    return { bg: '#F8FAFC', fg: '#334155', border: '#E2E8F0' };
}

function StatusBadge({ status }: { status?: string | null }) {
    if (!hasText(status)) return null;
    const tone = statusTone(status);
    return (
        <View style={[styles.badge, { backgroundColor: tone.bg, borderColor: tone.border }]}>
            <Text style={[styles.badgeText, { color: tone.fg }]}>
                {String(status).replace(/_/g, ' ')}
            </Text>
        </View>
    );
}

function DetailBox({
    title,
    rows,
}: {
    title: string;
    rows: Array<{ label: string; value?: React.ReactNode }>;
}) {
    const visible = rows.filter((row) => row.value != null && row.value !== '' && row.value !== '—');
    if (visible.length === 0) return null;
    return (
        <View style={styles.detailBox}>
            <Text style={styles.detailTitle}>{title}</Text>
            {visible.map((row) => (
                <View key={row.label} style={styles.detailRow}>
                    <Text style={styles.detailLabel}>{row.label}</Text>
                    {typeof row.value === 'string' || typeof row.value === 'number' ? (
                        <Text style={styles.detailValue}>{String(row.value)}</Text>
                    ) : (
                        <View style={styles.detailValueNode}>{row.value}</View>
                    )}
                </View>
            ))}
        </View>
    );
}

function MeasurementsList({ results }: { results: TestMeasurement[] }) {
    if (results.length === 0) {
        return <Text style={styles.emptyText}>No measurements submitted.</Text>;
    }
    const showUnit = results.some((row) => hasText(row.unit));
    const showLower = results.some((row) => row.lowerLimit != null && row.lowerLimit !== '');
    const showUpper = results.some((row) => row.upperLimit != null && row.upperLimit !== '');
    const showStatus = results.some((row) => hasText(row.status));

    return (
        <View style={styles.measureWrap}>
            {results.map((row, index) => (
                <View
                    key={`${row.name || 'measurement'}-${index}`}
                    style={[styles.measureRow, index === results.length - 1 && styles.measureRowLast]}
                >
                    <View style={styles.measureHeader}>
                        <Text style={styles.measureName}>{row.name || '—'}</Text>
                        {showStatus && hasText(row.status) ? <StatusBadge status={row.status} /> : null}
                    </View>
                    <Text style={styles.measureValue}>
                        {formatValue(row.value)}
                        {showUnit && hasText(row.unit) ? ` ${row.unit}` : ''}
                    </Text>
                    {showLower || showUpper ? (
                        <Text style={styles.measureLimits}>
                            {[
                                showLower ? `Lower ${formatValue(row.lowerLimit)}` : null,
                                showUpper ? `Upper ${formatValue(row.upperLimit)}` : null,
                            ]
                                .filter(Boolean)
                                .join('  ·  ')}
                        </Text>
                    ) : null}
                </View>
            ))}
        </View>
    );
}

function ResultBody({ result }: { result: ExternalTestResult }) {
    const measurements = Array.isArray(result.results) ? result.results : [];
    const attributes = result.attributes && typeof result.attributes === 'object' ? result.attributes : {};
    const attributeRows = Object.entries(attributes).map(([label, value]) => ({
        label,
        value: formatValue(value),
    }));
    const document = result.document;
    const device = result.device;

    const openDocument = () => {
        if (!document?.url) return;
        Linking.openURL(document.url).catch(() => Alert.alert('Error', 'Cannot open document URL.'));
    };

    return (
        <View style={styles.body}>
            <DetailBox
                title="Result"
                rows={[
                    { label: 'External ID', value: result.externalResultId },
                    { label: 'Result ID', value: result.resultId },
                    { label: 'Source', value: result.sourceSystem },
                    { label: 'Work order', value: result.workOrderId },
                    { label: 'External order', value: result.externalOrderId },
                    { label: 'Task definition', value: result.taskDefinitionId },
                    { label: 'Evidence slot', value: result.evidenceSlot },
                    {
                        label: 'Link status',
                        value: result.linkStatus ? <StatusBadge status={result.linkStatus} /> : null,
                    },
                    { label: 'Measured', value: formatDateTime(result.measuredAt) },
                    { label: 'Received', value: formatDateTime(result.receivedAt) },
                ]}
            />
            <DetailBox
                title="Device"
                rows={[
                    { label: 'Model', value: device?.model },
                    { label: 'Manufacturer', value: device?.manufacturer },
                    { label: 'Serial', value: device?.serialNumber },
                    { label: 'Firmware', value: device?.firmwareVersion },
                    { label: 'Calibrated', value: device?.calibrationDate },
                ]}
            />
            <DetailBox
                title="Document"
                rows={[
                    { label: 'File', value: document?.fileName },
                    { label: 'Type', value: document?.contentType },
                    { label: 'Size', value: formatBytes(document?.sizeBytes) },
                    {
                        label: 'URL',
                        value: document?.url ? (
                            <TouchableOpacity onPress={openDocument} accessibilityRole="link">
                                <Text style={styles.linkText}>Open</Text>
                            </TouchableOpacity>
                        ) : null,
                    },
                    { label: 'Doc status', value: result.documentStatus },
                    { label: 'Document ID', value: result.documentId },
                ]}
            />
            <DetailBox
                title="Processing"
                rows={[
                    { label: 'Evidence', value: result.evidenceStatus },
                    { label: 'Correlation', value: result.correlationId },
                    { label: 'Idempotency', value: result.idempotencyKey },
                ]}
            />
            {attributeRows.length > 0 ? <DetailBox title="Attributes" rows={attributeRows} /> : null}
            <View>
                <Text style={styles.detailTitle}>Results</Text>
                <MeasurementsList results={measurements} />
            </View>
        </View>
    );
}

export function TaskExternalTestResultsPanel({ taskId, refreshNonce = 0 }: Props) {
    const [result, setResult] = useState<ExternalTestResult | null>(null);
    const [loadedFor, setLoadedFor] = useState<string | null>(null);

    useEffect(() => {
        if (!taskId || isMockMode()) {
            setResult(null);
            setLoadedFor(null);
            return;
        }
        let cancelled = false;
        (async () => {
            try {
                const data = await taskService.getLatestExternalTestResult(taskId);
                if (!cancelled) {
                    setResult(data);
                    setLoadedFor(taskId);
                }
            } catch (error) {
                console.error('Failed to load latest external test result', error);
                if (!cancelled) {
                    setResult(null);
                    setLoadedFor(taskId);
                }
            }
        })();
        return () => {
            cancelled = true;
        };
    }, [taskId, refreshNonce]);

    if (!taskId || isMockMode() || loadedFor !== taskId || !result) return null;

    return (
        <View style={styles.card}>
            <View style={styles.headerRow}>
                <View style={styles.headerTitleBlock}>
                    <Ionicons name="flask-outline" size={18} color="#F97316" />
                    <Text style={styles.sectionTitle}>Latest External Test Result</Text>
                </View>
                {result.linkStatus ? <StatusBadge status={result.linkStatus} /> : null}
            </View>
            <View style={styles.summaryRow}>
                <Text style={styles.testType}>{result.testType || 'Test'}</Text>
                <StatusBadge status={result.status} />
                {result.measuredAt ? (
                    <Text style={styles.measuredAt}>{formatDateTime(result.measuredAt)}</Text>
                ) : null}
            </View>
            <ResultBody result={result} />
        </View>
    );
}

const styles = StyleSheet.create({
    card: {
        backgroundColor: '#fff',
        borderRadius: 14,
        padding: 16,
        marginBottom: 12,
        shadowColor: '#000',
        shadowOpacity: 0.04,
        shadowRadius: 8,
        elevation: 2,
    },
    headerRow: {
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 8,
        marginBottom: 12,
    },
    headerTitleBlock: {
        flexDirection: 'row',
        alignItems: 'center',
        gap: 8,
        flex: 1,
        minWidth: 0,
    },
    sectionTitle: {
        fontSize: 13,
        fontWeight: '700',
        color: '#374151',
        textTransform: 'uppercase',
        letterSpacing: 0.5,
        flexShrink: 1,
    },
    summaryRow: {
        flexDirection: 'row',
        flexWrap: 'wrap',
        alignItems: 'center',
        gap: 8,
        marginBottom: 12,
    },
    testType: {
        fontSize: 15,
        fontWeight: '700',
        color: '#111827',
    },
    measuredAt: {
        fontSize: 12,
        color: '#6B7280',
    },
    badge: {
        borderWidth: 1,
        borderRadius: 999,
        paddingHorizontal: 8,
        paddingVertical: 2,
    },
    badgeText: {
        fontSize: 11,
        fontWeight: '700',
        textTransform: 'capitalize',
    },
    body: {
        gap: 10,
    },
    detailBox: {
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 10,
        backgroundColor: '#F9FAFB',
        paddingHorizontal: 12,
        paddingVertical: 10,
    },
    detailTitle: {
        fontSize: 11,
        fontWeight: '700',
        color: '#6B7280',
        textTransform: 'uppercase',
        letterSpacing: 0.4,
        marginBottom: 8,
    },
    detailRow: {
        flexDirection: 'row',
        alignItems: 'flex-start',
        gap: 8,
        marginBottom: 6,
    },
    detailLabel: {
        width: 108,
        fontSize: 12,
        color: '#9CA3AF',
        fontWeight: '500',
    },
    detailValue: {
        flex: 1,
        fontSize: 12,
        color: '#111827',
        fontWeight: '600',
    },
    detailValueNode: {
        flex: 1,
    },
    linkText: {
        fontSize: 12,
        fontWeight: '700',
        color: '#F97316',
    },
    measureWrap: {
        borderWidth: 1,
        borderColor: '#E5E7EB',
        borderRadius: 10,
        overflow: 'hidden',
        backgroundColor: '#fff',
    },
    measureRow: {
        paddingHorizontal: 12,
        paddingVertical: 10,
        borderBottomWidth: 1,
        borderBottomColor: '#F3F4F6',
    },
    measureRowLast: {
        borderBottomWidth: 0,
    },
    measureHeader: {
        flexDirection: 'row',
        alignItems: 'center',
        justifyContent: 'space-between',
        gap: 8,
    },
    measureName: {
        flex: 1,
        fontSize: 13,
        fontWeight: '700',
        color: '#111827',
    },
    measureValue: {
        marginTop: 4,
        fontSize: 13,
        color: '#374151',
        fontVariant: ['tabular-nums'],
    },
    measureLimits: {
        marginTop: 2,
        fontSize: 11,
        color: '#9CA3AF',
    },
    emptyText: {
        fontSize: 13,
        color: '#9CA3AF',
        paddingVertical: 8,
    },
});
