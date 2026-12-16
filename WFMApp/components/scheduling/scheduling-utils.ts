/** 15-min slots 08:00–18:00 (business window). */
export type TimeSlot = { label: string; start: string; end: string };

export function getTimeSlots(): TimeSlot[] {
  const slots: TimeSlot[] = [];
  for (let h = 8; h <= 17; h++) {
    for (const m of [0, 15, 30, 45]) {
      const start = `${h.toString().padStart(2, "0")}:${m.toString().padStart(2, "0")}`;
      const endM = m + 15;
      const endH = endM === 60 ? h + 1 : h;
      const endMAdj = endM === 60 ? 0 : endM;
      const end = `${endH.toString().padStart(2, "0")}:${endMAdj.toString().padStart(2, "0")}`;
      if (endH < 18 || (endH === 18 && endMAdj === 0))
        slots.push({ label: `${start} – ${end}`, start, end });
    }
  }
  return slots;
}

export const ALL_TIME_SLOTS = getTimeSlots();

/** 3–5 recommended slots: evenly spread across business hours (from 09:00 when possible). */
export function getRecommendedSlots(slots: TimeSlot[] = ALL_TIME_SLOTS, count = 5): TimeSlot[] {
  if (slots.length === 0) return [];
  const startIdx = slots.findIndex((s) => s.start >= "09:00");
  const usable = (startIdx >= 0 ? slots.slice(startIdx) : slots).filter(Boolean);
  if (usable.length <= count) return usable;
  const out: TimeSlot[] = [];
  for (let i = 0; i < count; i++) {
    const idx = Math.round((i * (usable.length - 1)) / Math.max(1, count - 1));
    out.push(usable[idx]);
  }
  return Array.from(new Map(out.map((s) => [s.start, s])).values()).slice(0, count);
}
