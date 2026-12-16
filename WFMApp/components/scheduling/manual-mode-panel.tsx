"use client";

import React, { useMemo, useState } from "react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ScrollArea } from "@/components/ui/scroll-area";
import { schedulingService, type TechnicianResponse } from "@/lib/scheduling-service";
import { useToast } from "@/hooks/use-toast";
import { cn } from "@/lib/utils";
import { Loader2, User } from "lucide-react";
import {
  addDays,
  format,
  startOfWeek,
  parseISO,
  isWithinInterval,
  isSameDay,
} from "date-fns";

const SKILL_OPTIONS = ["electrical", "hvac", "meter-replacement", "fiber", "general"];

function WeekStrip({
  tech,
  weekStart,
}: {
  tech: TechnicianResponse;
  weekStart: Date;
}) {
  const days = Array.from({ length: 7 }, (_, i) => addDays(weekStart, i));
  const hours = Array.from({ length: 10 }, (_, i) => 8 + i); // 8–17

  const busyBlocks = useMemo(() => {
    const cal = tech.calendar || [];
    return cal.map((e) => {
      try {
        const s = parseISO(e.start);
        const end = parseISO(e.end);
        return { start: s, end };
      } catch {
        return null;
      }
    }).filter(Boolean) as { start: Date; end: Date }[];
  }, [tech.calendar]);

  const isBusy = (day: Date, hour: number) => {
    const slotStart = new Date(day);
    slotStart.setHours(hour, 0, 0, 0);
    const slotEnd = new Date(day);
    slotEnd.setHours(hour + 1, 0, 0, 0);
    return busyBlocks.some((b) => {
      if (!isSameDay(b.start, day) && !isSameDay(b.end, day)) return false;
      return (
        isWithinInterval(slotStart, { start: b.start, end: b.end }) ||
        isWithinInterval(slotEnd, { start: b.start, end: b.end }) ||
        (b.start <= slotStart && b.end >= slotEnd)
      );
    });
  };

  return (
    <div className="overflow-x-auto border rounded-lg bg-muted/10 p-2 text-[10px] sm:text-xs">
      <div className="grid gap-0.5 min-w-[520px]" style={{ gridTemplateColumns: `56px repeat(7, 1fr)` }}>
        <div />
        {days.map((d) => (
          <div key={d.toISOString()} className="text-center font-medium text-muted-foreground py-1">
            {format(d, "EEE")}
            <br />
            {format(d, "M/d")}
          </div>
        ))}
        {hours.map((h) => (
          <React.Fragment key={h}>
            <div className="text-muted-foreground pr-1 text-right self-center">{h}:00</div>
            {days.map((day) => {
              const busy = isBusy(day, h);
              return (
                <div
                  key={`${day.toISOString()}-${h}`}
                  className={cn(
                    "h-5 rounded-sm border",
                    busy ? "bg-amber-500/40 border-amber-600/30" : "bg-emerald-500/15 border-emerald-600/20"
                  )}
                  title={busy ? "Busy" : "Free (approx.)"}
                />
              );
            })}
          </React.Fragment>
        ))}
      </div>
      <p className="text-[10px] text-muted-foreground mt-2">
        Read-only week view: calendar entries block busy hours (simplified grid).
      </p>
    </div>
  );
}

type Props = {
  className?: string;
};

export function ManualModePanel({ className }: Props) {
  const { toast } = useToast();
  const [query, setQuery] = useState("");
  const [skills, setSkills] = useState<string[]>([]);
  const [techs, setTechs] = useState<TechnicianResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selected, setSelected] = useState<TechnicianResponse | null>(null);
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date(), { weekStartsOn: 1 }));

  const load = async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const list = await schedulingService.listTechnicians(skills.length ? skills : undefined);
      const q = query.trim().toLowerCase();
      const filtered = q
        ? list.filter((t) => (t.name || "").toLowerCase().includes(q) || t.id.toLowerCase().includes(q))
        : list;
      setTechs(filtered);
      if (filtered.length && !selected) setSelected(filtered[0]);
      else if (selected && !filtered.find((t) => t.id === selected.id)) setSelected(filtered[0] || null);
    } catch (e) {
      const message = e instanceof Error ? e.message : "Could not load technicians.";
      setLoadError(message);
      setTechs([]);
      setSelected(null);
      toast({
        title: "Scheduling service unavailable",
        description: message,
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  React.useEffect(() => {
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [skills.join(",")]);

  const toggleSkill = (s: string) => {
    setSkills((prev) => (prev.includes(s) ? prev.filter((x) => x !== s) : [...prev, s]));
  };

  return (
    <div className={cn("space-y-4", className)}>
      {loadError && (
        <p className="text-sm text-destructive rounded-md border border-destructive/30 bg-destructive/5 px-3 py-2">
          {loadError}
        </p>
      )}
      <div className="space-y-2">
        <Label>Search technicians</Label>
        <div className="flex flex-wrap gap-2">
          <Input
            placeholder="Name or ID"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            className="max-w-xs"
          />
          <Button type="button" variant="secondary" onClick={() => void load()} disabled={loading}>
            {loading ? <Loader2 className="w-4 h-4 animate-spin" /> : "Search"}
          </Button>
        </div>
      </div>
      <div className="space-y-2">
        <Label>Filter by skills</Label>
        <div className="flex flex-wrap gap-2">
          {SKILL_OPTIONS.map((s) => (
            <Badge
              key={s}
              variant={skills.includes(s) ? "default" : "outline"}
              className="cursor-pointer"
              onClick={() => toggleSkill(s)}
            >
              {s}
            </Badge>
          ))}
        </div>
      </div>
      <div className="grid md:grid-cols-2 gap-4">
        <div>
          <Label className="mb-2 block">Results</Label>
          <ScrollArea className="h-[220px] rounded-md border p-2">
            {techs.length === 0 && !loading && (
              <p className="text-sm text-muted-foreground">No technicians. Adjust filters and search.</p>
            )}
            <ul className="space-y-1">
              {techs.map((t) => (
                <li key={t.id}>
                  <button
                    type="button"
                    onClick={() => setSelected(t)}
                    className={cn(
                      "w-full text-left flex items-center gap-2 px-2 py-2 rounded-md text-sm transition-colors",
                      selected?.id === t.id ? "bg-primary/10 border border-primary/20" : "hover:bg-muted/50"
                    )}
                  >
                    <User className="w-4 h-4 shrink-0 text-muted-foreground" />
                    <span className="truncate font-medium">{t.name || t.id}</span>
                  </button>
                </li>
              ))}
            </ul>
          </ScrollArea>
        </div>
        <div className="space-y-2">
          <div className="flex items-center justify-between gap-2 flex-wrap">
            <Label>Week view</Label>
            <div className="flex gap-1">
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => setWeekStart((d) => addDays(d, -7))}
              >
                Prev
              </Button>
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={() => setWeekStart((d) => addDays(d, 7))}
              >
                Next
              </Button>
            </div>
          </div>
          {selected ? (
            <WeekStrip tech={selected} weekStart={weekStart} />
          ) : (
            <p className="text-sm text-muted-foreground">Select a technician to see the week strip.</p>
          )}
        </div>
      </div>
    </div>
  );
}
