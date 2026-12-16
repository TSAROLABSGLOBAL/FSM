/**
 * Dashboard "Available Technicians" matches the Technicians page:
 * backend status is `active`; the UI treats that (and missing status) as available.
 */
export function technicianListFromResponse(data: unknown): unknown[] {
  if (Array.isArray(data)) return data;
  if (data && typeof data === 'object') {
    const rec = data as Record<string, unknown>;
    for (const key of ['technicians', 'content', 'items', 'data']) {
      if (Array.isArray(rec[key])) return rec[key] as unknown[];
    }
  }
  return [];
}

export function isAvailableTechnician(tech: unknown): boolean {
  if (!tech || typeof tech !== 'object') return false;
  const status = String(
    (tech as { status?: unknown; availability_status?: unknown }).status ??
      (tech as { availability_status?: unknown }).availability_status ??
      ''
  )
    .trim()
    .toLowerCase();
  if (!status) return true;
  if (['inactive', 'suspended', 'disabled', 'on leave', 'on_leave', 'on-leave'].includes(status)) {
    return false;
  }
  return status === 'active' || status === 'available';
}

export function countAvailableTechnicians(data: unknown): number {
  return technicianListFromResponse(data).filter(isAvailableTechnician).length;
}
