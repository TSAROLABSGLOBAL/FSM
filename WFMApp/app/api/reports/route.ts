/**
 * Aggregates orders, task instances, and technicians for Reports & Analytics.
 * Runs on the Next.js server so it uses the same URL resolution as /api/dashboard
 * (ORDER_/PROCESS_/VENDOR_ INTERNAL_URL or NEXT_PUBLIC_* or localhost defaults).
 */
import { NextRequest, NextResponse } from 'next/server';
import type { TechnicianWorkloadRow } from '@/lib/reports-workload';
import {
  buildTechnicianWorkload,
  taskAssigneeKey,
  vendorTechnicianId,
} from '@/lib/reports-workload';
import {
  formatBackendFetchError,
  resolveBackendBaseUrl,
} from '@/lib/server-backend-fetch';

const baseOrder = resolveBackendBaseUrl(
  process.env.ORDER_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_ORDER_SERVICE_URL,
  'http://localhost:8008'
);
const baseProcess = resolveBackendBaseUrl(
  process.env.PROCESS_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_PROCESS_SERVICE_URL,
  'http://localhost:8010'
);
const baseVendor = resolveBackendBaseUrl(
  process.env.VENDOR_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_VENDOR_SERVICE_URL,
  'http://localhost:8009'
);

async function fetchJson<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    ...init,
    next: { revalidate: 0 },
  });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(`${url} → ${res.status}: ${text.slice(0, 200)}`);
  }
  return res.json();
}

/**
 * Leaderboard counts from GET /technicians/:id/task-instances (per-technician assignee query, not the
 * paginated global list which can omit or differ after validation).
 */
async function fetchTechnicianWorkloadFromProcessService(
  technicians: unknown[],
  baseProcess: string,
  headers: Record<string, string>,
  workloadErrors: string[]
): Promise<TechnicianWorkloadRow[]> {
  const techList = Array.isArray(technicians) ? technicians : [];
  const normStatus = (s: unknown) => String(s ?? '').toLowerCase();
  const rows: TechnicianWorkloadRow[] = [];
  const chunkSize = 10;
  for (let i = 0; i < techList.length; i += chunkSize) {
    const chunk = techList.slice(i, i + chunkSize);
    const part = await Promise.all(
      chunk.map(async (raw) => {
        const tr = raw as Record<string, unknown>;
        const id = vendorTechnicianId(tr);
        const stableId = id || tr._id || tr.id;
        const baseRow = {
          ...tr,
          id: stableId,
          totalAssigned: 0,
          completedTasks: 0,
          pendingTasks: 0,
        } as TechnicianWorkloadRow;
        if (!id) {
          workloadErrors.push(`workload: skipped technician with no _id/id (name=${String(tr.name ?? '')})`);
          return baseRow;
        }
        try {
          const list = await fetchJson<unknown[]>(
            `${baseProcess}/technicians/${encodeURIComponent(id)}/task-instances`,
            { headers }
          );
          const arr = Array.isArray(list) ? list : [];
          let completed = 0;
          for (const t of arr) {
            if (t && typeof t === 'object' && normStatus((t as Record<string, unknown>).status) === 'completed') {
              completed++;
            }
          }
          const total = arr.length;
          return {
            ...tr,
            id: stableId,
            totalAssigned: total,
            completedTasks: completed,
            pendingTasks: total - completed,
          } as TechnicianWorkloadRow;
        } catch (e) {
          const msg = e instanceof Error ? e.message : String(e);
          workloadErrors.push(`workload tech ${id}: ${msg.slice(0, 200)}`);
          return baseRow;
        }
      })
    );
    rows.push(...part);
  }
  return rows.sort((a, b) => b.totalAssigned - a.totalAssigned);
}

/** Same idea as order_service._is_real_name — avoid treating 24-char hex IDs as display names. */
function isRealDisplayName(value: string, idVal: string): boolean {
  if (!value || value === idVal) return false;
  if (value.length === 24 && /^[0-9a-f]+$/i.test(value)) return false;
  return true;
}

async function fetchTechnicianDisplayName(
  baseVendor: string,
  technicianId: string,
  headers: Record<string, string>
): Promise<string | null> {
  const url = `${baseVendor}/technicians/${encodeURIComponent(technicianId)}`;
  const res = await fetch(url, { headers, next: { revalidate: 0 } });
  if (!res.ok) return null;
  const data = (await res.json()) as Record<string, unknown>;
  const raw = String(data.name ?? data.id ?? '');
  if (!isRealDisplayName(raw, technicianId)) return null;
  return raw;
}

/**
 * Process-service task lists do not include assigned_technician_name (order details enrich via vendor).
 * Without this, the reports leaderboard cannot match tasks to technicians by name when id alignment fails.
 */
async function enrichTasksWithTechnicianNames(
  tasks: unknown[],
  baseVendor: string,
  headers: Record<string, string>
): Promise<unknown[]> {
  const ids = new Set<string>();
  for (const t of tasks) {
    if (!t || typeof t !== 'object') continue;
    const r = t as Record<string, unknown>;
    const raw =
      r.assigned_technician_id ??
      (r as { assignedTechnicianId?: unknown }).assignedTechnicianId;
    const s = raw != null ? String(raw).trim() : '';
    if (s) ids.add(s);
  }
  const nameByIdLower = new Map<string, string>();
  await Promise.all(
    [...ids].map(async (id) => {
      try {
        const name = await fetchTechnicianDisplayName(baseVendor, id, headers);
        if (name) nameByIdLower.set(id.toLowerCase(), name);
      } catch {
        /* ignore per-tech failures */
      }
    })
  );

  return tasks.map((t) => {
    if (!t || typeof t !== 'object') return t;
    const r = t as Record<string, unknown>;
    const existing = r.assigned_technician_name;
    if (typeof existing === 'string' && existing.trim() !== '') return t;
    const raw =
      r.assigned_technician_id ??
      (r as { assignedTechnicianId?: unknown }).assignedTechnicianId;
    const idKey = raw != null ? String(raw).trim().toLowerCase() : '';
    if (!idKey) return t;
    const name = nameByIdLower.get(idKey);
    if (!name) return t;
    return { ...r, assigned_technician_name: name };
  });
}

export async function GET(request: NextRequest) {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  const auth = request.headers.get('authorization');
  if (auth) headers['Authorization'] = auth;

  const errors: string[] = [];
  let orders: unknown[] = [];
  let tasks: unknown[] = [];
  let technicians: unknown[] = [];

  try {
    orders = await fetchJson<unknown[]>(`${baseOrder}/orders?limit=500`, { headers });
  } catch (e) {
    errors.push(formatBackendFetchError('orders', `${baseOrder}/orders?limit=500`, e));
  }

  try {
    tasks = await fetchJson<unknown[]>(`${baseProcess}/task-instances?limit=500`, { headers });
    if (Array.isArray(tasks) && tasks.length > 0) {
      try {
        tasks = await enrichTasksWithTechnicianNames(tasks, baseVendor, headers);
      } catch (e) {
        errors.push(
          `task technician name enrichment: ${e instanceof Error ? e.message : String(e)}`
        );
      }
    }
  } catch (e) {
    errors.push(
      formatBackendFetchError('tasks', `${baseProcess}/task-instances?limit=500`, e)
    );
  }

  try {
    technicians = await fetchJson<unknown[]>(`${baseVendor}/technicians`, { headers });
  } catch (e) {
    errors.push(formatBackendFetchError('technicians', `${baseVendor}/technicians`, e));
  }

  let technicianWorkload: TechnicianWorkloadRow[] = [];
  const workloadErrors: string[] = [];
  try {
    technicianWorkload = await fetchTechnicianWorkloadFromProcessService(
      technicians,
      baseProcess,
      headers,
      workloadErrors
    );
    if (workloadErrors.length > 0) {
      errors.push(
        `Technician workload: ${workloadErrors.length} issue(s) — ${workloadErrors.slice(0, 3).join(' · ')}`
      );
    }
    const assignedTaskCount = tasks.filter((t) => {
      if (!t || typeof t !== 'object') return false;
      return !!taskAssigneeKey(t as Record<string, unknown>);
    }).length;
    const workloadSum = technicianWorkload.reduce((s, r) => s + (r.totalAssigned ?? 0), 0);
    if (workloadSum === 0 && assignedTaskCount > 0) {
      technicianWorkload = buildTechnicianWorkload(tasks, technicians);
      errors.push(
        'Technician workload: per-tech counts were all zero but tasks list has assignees — applied merge fallback.'
      );
    }
  } catch (e) {
    errors.push(
      `technician workload aggregation: ${e instanceof Error ? e.message : String(e)}`
    );
    technicianWorkload = buildTechnicianWorkload(tasks, technicians);
  }

  return NextResponse.json({
    orders,
    tasks,
    technicians,
    technicianWorkload,
    errors: errors.length ? errors : undefined,
    sources: {
      order: baseOrder,
      process: baseProcess,
      vendor: baseVendor,
    },
  });
}
