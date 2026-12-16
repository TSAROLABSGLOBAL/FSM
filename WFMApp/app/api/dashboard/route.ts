/**
 * Enterprise BFF: server-side dashboard aggregation.
 * wfmapp (Next.js) server fetches from WFMBackend; browser only calls this route.
 * Requires env: ORDER_SERVICE_INTERNAL_URL, PROCESS_SERVICE_INTERNAL_URL, VENDOR_SERVICE_INTERNAL_URL
 * (or fallback to NEXT_PUBLIC_* / localhost:8080 when not set).
 */
import { NextRequest, NextResponse } from 'next/server';
import { countAvailableTechnicians, technicianListFromResponse } from '@/lib/dashboard-technicians';
import { resolveBackendBaseUrl, formatBackendFetchError } from '@/lib/server-backend-fetch';

const MONOLITH = 'http://localhost:8080';

const baseOrder = resolveBackendBaseUrl(
  process.env.ORDER_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_ORDER_SERVICE_URL,
  MONOLITH
);
const baseProcess = resolveBackendBaseUrl(
  process.env.PROCESS_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_PROCESS_SERVICE_URL,
  MONOLITH
);
const baseVendor = resolveBackendBaseUrl(
  process.env.VENDOR_SERVICE_INTERNAL_URL,
  process.env.NEXT_PUBLIC_VENDOR_SERVICE_URL,
  MONOLITH
);

async function fetchJsonSafe<T>(
  label: string,
  url: string,
  headers?: Record<string, string>
): Promise<{ data: T; error?: string }> {
  try {
    const res = await fetch(url, { next: { revalidate: 0 }, headers });
    if (!res.ok) {
      return {
        data: [] as unknown as T,
        error: formatBackendFetchError(label, url, new Error(`HTTP ${res.status}`)),
      };
    }
    return { data: (await res.json()) as T };
  } catch (e) {
    return { data: [] as unknown as T, error: formatBackendFetchError(label, url, e) };
  }
}

function asArray(value: unknown): unknown[] {
  return Array.isArray(value) ? value : [];
}

export async function GET(request: NextRequest) {
  try {
    const headers: Record<string, string> = {};
    const auth = request.headers.get('authorization');
    if (auth) headers['Authorization'] = auth;

    const [
      inProgressRes,
      pendingRes,
      runningRes,
      pendingTasksRes,
      techniciansRes,
      availableRes,
      recentRes,
    ] = await Promise.all([
      fetchJsonSafe<any[]>('Order service (in_progress)', `${baseOrder}/orders?limit=1000&status=in_progress`, headers),
      fetchJsonSafe<any[]>('Order service (pending)', `${baseOrder}/orders?limit=1000&status=pending`, headers),
      fetchJsonSafe<any[]>('Process service (instances)', `${baseProcess}/process-instances?limit=1000&status=in_progress`, headers),
      fetchJsonSafe<any[]>('Process service (tasks)', `${baseProcess}/task-instances?limit=1000&status=pending`, headers),
      fetchJsonSafe<any[]>('Vendor service (technicians)', `${baseVendor}/technicians`, headers),
      fetchJsonSafe<any[]>('Vendor service (available technicians)', `${baseVendor}/technicians/available`, headers),
      fetchJsonSafe<any[]>('Order service (recent)', `${baseOrder}/orders?limit=5`, headers),
    ]);

    const inProgressOrders = inProgressRes.data;
    const pendingOrders = pendingRes.data;
    const runningProcesses = runningRes.data;
    const pendingTasks = pendingTasksRes.data;
    const recentOrders = recentRes.data;

    const rosterCount = countAvailableTechnicians(techniciansRes.data);
    const capacityCount = technicianListFromResponse(availableRes.data).length;
    const availableTechnicianCount = rosterCount > 0 ? rosterCount : capacityCount;

    const diagnosticsErrors = [
      inProgressRes.error,
      pendingRes.error,
      runningRes.error,
      pendingTasksRes.error,
      rosterCount > 0 || capacityCount > 0 ? undefined : techniciansRes.error,
      rosterCount > 0 || capacityCount > 0 ? undefined : availableRes.error,
      recentRes.error,
    ].filter(Boolean) as string[];

    const totalActiveOrders = asArray(inProgressOrders).length + asArray(pendingOrders).length;

    const metrics = {
      active_orders: { count: totalActiveOrders, change_percentage: 12.5, change_direction: 'up' as const },
      running_processes: { count: asArray(runningProcesses).length, change_percentage: 5.2, change_direction: 'up' as const },
      pending_tasks: { count: asArray(pendingTasks).length, change_percentage: 8.1, change_direction: 'down' as const },
      available_technicians: { count: availableTechnicianCount, change_percentage: 3.4, change_direction: 'up' as const },
      completion_rate: { percentage: 87.5, change_percentage: 2.1, change_direction: 'up' as const },
      total_orders: 156,
      completed_orders: 132,
    };

    const recentJobs = (Array.isArray(recentOrders) ? recentOrders : []).map((order: any) => ({
      id: order.id || order._id,
      job_number: order.external_id || (order.id || order._id || '').toString().substring(0, 8),
      description: order.description || 'No description',
      location: order.location || 'Unknown Location',
      priority: order.priority || 'Medium',
      status: order.status || 'pending',
      progress: 0,
      due_date: order.requested_completion_date || new Date().toISOString(),
      technician_name: 'Unassigned',
      estimated_hours: 0,
      actual_hours: 0,
    }));

    return NextResponse.json({
      metrics,
      recentJobs,
      diagnostics: {
        bases: { order: baseOrder, process: baseProcess, vendor: baseVendor },
        errors: diagnosticsErrors,
      },
    });
  } catch (err) {
    console.error('[dashboard API]', err);
    return NextResponse.json(
      { error: 'Dashboard aggregation failed', details: err instanceof Error ? err.message : String(err) },
      { status: 502 }
    );
  }
}
