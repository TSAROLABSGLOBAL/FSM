"use client";

import React, { useEffect, useMemo, useState } from 'react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';
import { FlaskConical, ExternalLink } from 'lucide-react';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';

interface TestMeasurement {
  name?: string;
  value?: unknown;
  unit?: string | null;
  lowerLimit?: number | string | null;
  upperLimit?: number | string | null;
  status?: string | null;
}

interface TestDevice {
  model?: string | null;
  manufacturer?: string | null;
  serialNumber?: string | null;
  firmwareVersion?: string | null;
  calibrationDate?: string | null;
}

interface TestDocument {
  fileName?: string | null;
  contentType?: string | null;
  url?: string | null;
  sizeBytes?: number | null;
}

interface ExternalTestResult {
  resultId?: string;
  externalResultId?: string;
  sourceSystem?: string;
  workOrderId?: string;
  externalOrderId?: string | null;
  taskId?: string;
  testType?: string;
  taskDefinitionId?: string | null;
  evidenceSlot?: string | null;
  status?: string;
  linkStatus?: string;
  measuredAt?: string;
  receivedAt?: string;
  idempotencyKey?: string | null;
  correlationId?: string | null;
  results?: TestMeasurement[] | null;
  device?: TestDevice | null;
  document?: TestDocument | null;
  attributes?: Record<string, unknown> | null;
  evidenceStatus?: string | null;
  documentStatus?: string | null;
  documentId?: string | null;
}

interface TaskExternalTestResultsPanelProps {
  taskId?: string;
  isOpen: boolean;
}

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

function statusClass(status?: string | null): string {
  const normalized = (status || '').toLowerCase();
  if (normalized === 'passed' || normalized === 'linked' || normalized === 'attached') {
    return 'bg-emerald-50 text-emerald-800 border-emerald-200';
  }
  if (normalized === 'failed' || normalized === 'error' || normalized === 'rejected') {
    return 'bg-red-50 text-red-800 border-red-200';
  }
  if (normalized === 'late' || normalized === 'pending' || normalized === 'pending_task') {
    return 'bg-amber-50 text-amber-800 border-amber-200';
  }
  return 'bg-slate-50 text-slate-700 border-slate-200';
}

function StatusBadge({ status }: { status?: string | null }) {
  if (!hasText(status)) return null;
  return (
    <Badge variant="outline" className={`capitalize ${statusClass(status)}`}>
      {String(status).replace(/_/g, ' ')}
    </Badge>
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
    <div className="rounded-md border bg-muted/20 px-3 py-2.5 min-w-0">
      <div className="text-[11px] font-semibold uppercase tracking-wide text-muted-foreground mb-2">
        {title}
      </div>
      <dl className="space-y-1.5">
        {visible.map((row) => (
          <div key={row.label} className="grid grid-cols-[7.5rem_minmax(0,1fr)] gap-2 text-xs">
            <dt className="text-muted-foreground truncate">{row.label}</dt>
            <dd className="font-medium break-all">{row.value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

function MeasurementsTable({ results }: { results: TestMeasurement[] }) {
  if (results.length === 0) {
    return <div className="text-xs text-muted-foreground">No measurements submitted.</div>;
  }
  const showUnit = results.some((row) => hasText(row.unit));
  const showLower = results.some((row) => row.lowerLimit != null && row.lowerLimit !== '');
  const showUpper = results.some((row) => row.upperLimit != null && row.upperLimit !== '');
  const showStatus = results.some((row) => hasText(row.status));

  return (
    <div className="rounded-md border overflow-hidden">
      <Table>
        <TableHeader>
          <TableRow className="bg-muted/40 hover:bg-muted/40">
            <TableHead className="h-8 text-xs">Measurement</TableHead>
            <TableHead className="h-8 text-xs">Value</TableHead>
            {showUnit ? <TableHead className="h-8 text-xs">Unit</TableHead> : null}
            {showLower ? <TableHead className="h-8 text-xs">Lower</TableHead> : null}
            {showUpper ? <TableHead className="h-8 text-xs">Upper</TableHead> : null}
            {showStatus ? <TableHead className="h-8 text-xs">Status</TableHead> : null}
          </TableRow>
        </TableHeader>
        <TableBody>
          {results.map((row, index) => (
            <TableRow key={`${row.name || 'measurement'}-${index}`}>
              <TableCell className="py-1.5 text-xs font-medium">{row.name || '—'}</TableCell>
              <TableCell className="py-1.5 text-xs tabular-nums">{formatValue(row.value)}</TableCell>
              {showUnit ? <TableCell className="py-1.5 text-xs">{row.unit || '—'}</TableCell> : null}
              {showLower ? (
                <TableCell className="py-1.5 text-xs tabular-nums">{formatValue(row.lowerLimit)}</TableCell>
              ) : null}
              {showUpper ? (
                <TableCell className="py-1.5 text-xs tabular-nums">{formatValue(row.upperLimit)}</TableCell>
              ) : null}
              {showStatus ? (
                <TableCell className="py-1.5 text-xs">
                  {hasText(row.status) ? <StatusBadge status={row.status} /> : '—'}
                </TableCell>
              ) : null}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </div>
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

  return (
    <div className="space-y-3">
      <div className="grid grid-cols-1 md:grid-cols-2 gap-2">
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
            { label: 'Link status', value: result.linkStatus ? <StatusBadge status={result.linkStatus} /> : null },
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
                <a
                  href={document.url}
                  target="_blank"
                  rel="noreferrer"
                  className="inline-flex items-center gap-1 text-orange-600 hover:underline"
                >
                  Open
                  <ExternalLink className="h-3 w-3" />
                </a>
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
      </div>
      <div>
        <div className="text-[11px] font-semibold uppercase tracking-wide text-muted-foreground mb-1.5">
          Results
        </div>
        <MeasurementsTable results={measurements} />
      </div>
    </div>
  );
}

function resultKey(result: ExternalTestResult, index: number): string {
  return result.resultId || result.externalResultId || `result-${index}`;
}

export function TaskExternalTestResultsPanel({ taskId, isOpen }: TaskExternalTestResultsPanelProps) {
  const [results, setResults] = useState<ExternalTestResult[]>([]);
  const [loadedFor, setLoadedFor] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen || !taskId) {
      setResults([]);
      setLoadedFor(null);
      return;
    }
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(
          `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(taskId)}/test-results`,
          { headers: authService.getAuthHeaders() },
        );
        if (!res.ok || cancelled) {
          if (!cancelled) {
            setResults([]);
            setLoadedFor(taskId);
          }
          return;
        }
        const data = await res.json();
        if (!cancelled) {
          setResults(Array.isArray(data) ? data : []);
          setLoadedFor(taskId);
        }
      } catch (error) {
        console.error('Failed to load external test results', error);
        if (!cancelled) {
          setResults([]);
          setLoadedFor(taskId);
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, taskId]);

  const defaultOpen = useMemo(() => (results[0] ? [resultKey(results[0], 0)] : []), [results]);

  if (!isOpen || !taskId || loadedFor !== taskId || results.length === 0) {
    return null;
  }

  return (
    <Card>
      <CardHeader className="pb-3">
        <CardTitle className="text-xl flex items-center justify-between gap-3">
          <span className="flex items-center gap-2">
            <FlaskConical className="h-5 w-5 text-orange-500" />
            External Test Results
          </span>
          <Badge variant="outline" className="font-normal">
            {results.length} {results.length === 1 ? 'result' : 'results'}
          </Badge>
        </CardTitle>
      </CardHeader>
      <CardContent className="pt-0">
        {results.length === 1 ? (
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <span className="font-semibold">{results[0].testType || 'Test'}</span>
              <StatusBadge status={results[0].status} />
              {results[0].measuredAt ? (
                <span className="text-xs text-muted-foreground">{formatDateTime(results[0].measuredAt)}</span>
              ) : null}
            </div>
            <ResultBody result={results[0]} />
          </div>
        ) : (
          <Accordion type="multiple" defaultValue={defaultOpen} className="w-full">
            {results.map((result, index) => {
              const key = resultKey(result, index);
              return (
                <AccordionItem key={key} value={key} className="border rounded-md px-3 mb-2 last:mb-0">
                  <AccordionTrigger className="py-3 hover:no-underline">
                    <div className="flex flex-wrap items-center gap-2 text-left">
                      <span className="font-semibold">{result.testType || 'Test'}</span>
                      <StatusBadge status={result.status} />
                      {result.sourceSystem ? (
                        <span className="text-xs text-muted-foreground">{result.sourceSystem}</span>
                      ) : null}
                      {result.measuredAt ? (
                        <span className="text-xs text-muted-foreground">{formatDateTime(result.measuredAt)}</span>
                      ) : null}
                    </div>
                  </AccordionTrigger>
                  <AccordionContent className="pb-3">
                    <ResultBody result={result} />
                  </AccordionContent>
                </AccordionItem>
              );
            })}
          </Accordion>
        )}
      </CardContent>
    </Card>
  );
}
