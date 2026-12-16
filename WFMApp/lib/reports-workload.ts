/**
 * Technician leaderboard counts for Reports & Analytics.
 * Vendor API often returns technician `_id` only; process tasks use `assigned_technician_id` (24-char hex id).
 */

function normStatus(s: unknown): string {
  return String(s ?? "").toLowerCase();
}

function unwrapOid(raw: unknown): unknown {
  if (typeof raw === "object" && raw !== null && "$oid" in (raw as Record<string, unknown>)) {
    return (raw as { $oid: unknown }).$oid;
  }
  return raw;
}

/**
 * Vendor GET /technicians often has only `_id`. Some serializers send `id: ""` — use `??` on id alone
 * would keep the empty string; prefer `_id` first.
 */
export function vendorTechnicianId(tr: Record<string, unknown>): string {
  const raw = tr._id ?? tr.id;
  if (raw == null || raw === "") return "";
  const u = unwrapOid(raw);
  return String(u).trim();
}

function technicianRowId(t: Record<string, unknown>): string {
  const s = vendorTechnicianId(t);
  return s.toLowerCase();
}

/** Normalize assignee id from a task (snake/camel, optional Extended JSON $oid, legacy keys). */
export function taskAssigneeKey(t: Record<string, unknown>): string {
  let raw: unknown =
    t.assigned_technician_id ??
    (t as { assignedTechnicianId?: unknown }).assignedTechnicianId ??
    (t as { technician_id?: unknown }).technician_id;

  if ((raw == null || raw === "") && t.output_data && typeof t.output_data === "object") {
    const od = t.output_data as Record<string, unknown>;
    raw = od.assigned_technician_id ?? od.assignedTechnicianId ?? od.technician_id;
  }
  if ((raw == null || raw === "") && t.input_data && typeof t.input_data === "object") {
    const ind = t.input_data as Record<string, unknown>;
    raw = ind.assigned_technician_id ?? ind.assignedTechnicianId;
  }

  raw = unwrapOid(raw);
  if (raw == null || raw === "") return "";
  return String(raw).trim().toLowerCase();
}

export type TechnicianWorkloadRow = Record<string, unknown> & {
  totalAssigned: number;
  completedTasks: number;
  pendingTasks: number;
};

export function buildTechnicianWorkload(
  tasks: unknown[],
  technicians: unknown[]
): TechnicianWorkloadRow[] {
  const taskList = Array.isArray(tasks) ? tasks : [];
  const techList = Array.isArray(technicians) ? technicians : [];

  const tasksByAssigneeKey = new Map<string, unknown[]>();
  for (const t of taskList) {
    if (!t || typeof t !== "object") continue;
    const tr = t as Record<string, unknown>;
    const key = taskAssigneeKey(tr);
    if (!key) continue;
    const list = tasksByAssigneeKey.get(key) ?? [];
    list.push(t);
    tasksByAssigneeKey.set(key, list);
  }

  const rows: TechnicianWorkloadRow[] = techList.map((tech) => {
    const techRecord = tech as Record<string, unknown>;
    const techName = String(techRecord.name ?? techRecord.id ?? "");
    const idKey = technicianRowId(techRecord);

    let assignedTasks =
      idKey && tasksByAssigneeKey.has(idKey) ? [...(tasksByAssigneeKey.get(idKey) ?? [])] : [];

    if (assignedTasks.length === 0 && techName) {
      const want = techName.trim().toLowerCase();
      assignedTasks = taskList.filter((task) => {
        if (!task || typeof task !== "object") return false;
        const k = task as Record<string, unknown>;
        const tn =
          (typeof k.technician_name === "string" && k.technician_name) ||
          (typeof k.assigned_technician_name === "string" && k.assigned_technician_name);
        return typeof tn === "string" && tn.trim().toLowerCase() === want;
      });
    }

    const completed = assignedTasks.filter((t) => normStatus((t as Record<string, unknown>).status) === "completed")
      .length;
    const total = assignedTasks.length;
    return {
      ...techRecord,
      id: vendorTechnicianId(techRecord) || techRecord._id || techRecord.id,
      totalAssigned: total,
      completedTasks: completed,
      pendingTasks: total - completed,
    } as TechnicianWorkloadRow;
  });

  return rows.sort((a, b) => b.totalAssigned - a.totalAssigned);
}
