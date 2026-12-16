/** Default SLA windows (hours from task start) when backend has not set scheduledEnd. */
export const DEFAULT_SLA_HOURS: Record<string, number> = {
  critical: 4,
  emergency: 4,
  high: 8,
  medium: 24,
  low: 48,
};

export type SlaStatus = "ok" | "at_risk" | "breached" | "unknown";

export function slaHoursForPriority(priority?: string | null): number {
  if (!priority) return DEFAULT_SLA_HOURS.medium;
  const key = priority.toLowerCase();
  return DEFAULT_SLA_HOURS[key] ?? DEFAULT_SLA_HOURS.medium;
}

export function resolveScheduledEnd(
  scheduledStart?: string | null,
  scheduledEnd?: string | null,
  priority?: string | null,
  createdAt?: string | null
): Date | null {
  if (scheduledEnd) {
    const end = new Date(scheduledEnd);
    return Number.isNaN(end.getTime()) ? null : end;
  }
  const baseRaw = scheduledStart || createdAt;
  if (!baseRaw) return null;
  const base = new Date(baseRaw);
  if (Number.isNaN(base.getTime())) return null;
  const hours = slaHoursForPriority(priority);
  return new Date(base.getTime() + hours * 60 * 60 * 1000);
}

/** At risk when less than 25% of SLA window remains (or already past deadline). */
export function computeSlaStatus(
  scheduledStart?: string | null,
  scheduledEnd?: string | null,
  priority?: string | null,
  createdAt?: string | null,
  now: Date = new Date()
): { status: SlaStatus; deadline: Date | null; hoursRemaining: number | null } {
  const startRaw = scheduledStart || createdAt;
  const start = startRaw ? new Date(startRaw) : null;
  const deadline = resolveScheduledEnd(scheduledStart, scheduledEnd, priority, createdAt);

  if (!deadline || Number.isNaN(deadline.getTime())) {
    return { status: "unknown", deadline: null, hoursRemaining: null };
  }

  const msRemaining = deadline.getTime() - now.getTime();
  const hoursRemaining = msRemaining / (1000 * 60 * 60);

  if (msRemaining <= 0) {
    return { status: "breached", deadline, hoursRemaining };
  }

  const totalMs =
    start && !Number.isNaN(start.getTime())
      ? deadline.getTime() - start.getTime()
      : slaHoursForPriority(priority) * 60 * 60 * 1000;

  if (totalMs > 0 && msRemaining / totalMs < 0.25) {
    return { status: "at_risk", deadline, hoursRemaining };
  }

  return { status: "ok", deadline, hoursRemaining };
}

export function slaStatusLabel(status: SlaStatus): string {
  switch (status) {
    case "at_risk":
      return "SLA At Risk";
    case "breached":
      return "SLA Breached";
    case "ok":
      return "SLA OK";
    default:
      return "SLA Unknown";
  }
}

export function slaStatusBadgeClass(status: SlaStatus): string {
  switch (status) {
    case "at_risk":
      return "bg-amber-100 text-amber-800";
    case "breached":
      return "bg-red-100 text-red-800";
    case "ok":
      return "bg-green-100 text-green-800";
    default:
      return "bg-gray-100 text-gray-600";
  }
}
