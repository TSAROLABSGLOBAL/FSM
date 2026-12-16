"use client";

import React, { useState } from "react";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Tooltip,
  TooltipContent,
  TooltipProvider,
  TooltipTrigger,
} from "@/components/ui/tooltip";
import type { SuggestionResponse } from "@/lib/scheduling-service";
import { User, Car, Wrench, BarChart3, ChevronDown, ChevronRight, Loader2 } from "lucide-react";

type Props = {
  suggestions: SuggestionResponse[];
  topN: number;
  onTopNChange: (n: number) => void;
  assigningId: string | null;
  assignedTo: boolean;
  onAssign: (s: SuggestionResponse) => void;
  onAssignBestFit: () => void;
};

export function SuggestionList({
  suggestions,
  topN,
  onTopNChange,
  assigningId,
  assignedTo,
  onAssign,
  onAssignBestFit,
}: Props) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});

  const toggle = (id: string) =>
    setExpanded((prev) => ({ ...prev, [id]: !prev[id] }));

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap gap-2">
          <Button
            type="button"
            onClick={onAssignBestFit}
            disabled={assigningId !== null || assignedTo || suggestions.length === 0}
          >
            Assign best fit
          </Button>
        </div>
        <div className="flex items-center gap-2 text-sm">
          <span className="text-muted-foreground whitespace-nowrap">Show top</span>
          <Select value={String(topN)} onValueChange={(v) => onTopNChange(Number(v))}>
            <SelectTrigger className="w-[88px] h-9">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="5">5</SelectItem>
              <SelectItem value="10">10</SelectItem>
            </SelectContent>
          </Select>
        </div>
      </div>

      <ul className="space-y-2">
        {suggestions.map((s) => {
          const isOpen = expanded[s.technicianId];
          return (
            <li
              key={s.technicianId}
              className="rounded-xl border bg-card overflow-hidden"
            >
              <div className="flex flex-wrap items-stretch gap-3 p-3 sm:p-4">
                <div className="flex h-11 w-11 rounded-full bg-primary/10 items-center justify-center shrink-0">
                  <User className="w-5 h-5 text-primary" />
                </div>
                <div className="flex-1 min-w-0 space-y-1">
                  <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0">
                    <p className="font-semibold truncate">{s.technicianName || s.technicianId}</p>
                    <TooltipProvider>
                      <Tooltip>
                        <TooltipTrigger asChild>
                          <span className="text-sm tabular-nums font-medium text-primary cursor-help">
                            Score {s.score.toFixed(0)}
                          </span>
                        </TooltipTrigger>
                        <TooltipContent>
                          <p>Composite score (higher is better)</p>
                        </TooltipContent>
                      </Tooltip>
                    </TooltipProvider>
                  </div>
                  <p className="text-sm text-muted-foreground">
                    ETA ~{s.estimatedTravelMinutes} min
                    {s.distanceKm != null ? ` · ${s.distanceKm.toFixed(1)} km` : ""}
                  </p>
                  <div className="pt-1 max-w-xs">
                    <Progress value={Math.min(100, s.score)} className="h-1.5" />
                  </div>
                  <button
                    type="button"
                    onClick={() => toggle(s.technicianId)}
                    className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground mt-1"
                  >
                    {isOpen ? (
                      <ChevronDown className="w-3.5 h-3.5" />
                    ) : (
                      <ChevronRight className="w-3.5 h-3.5" />
                    )}
                    Score details
                  </button>
                  {isOpen && (
                    <div className="flex flex-wrap gap-4 text-xs text-muted-foreground pt-1 border-t mt-2 pt-2">
                      <span className="flex items-center gap-1">
                        <Wrench className="w-3.5 h-3.5" />
                        Skill {s.scoreBreakdown.skillMatch}
                      </span>
                      <span className="flex items-center gap-1">
                        <Car className="w-3.5 h-3.5" />
                        Travel {s.scoreBreakdown.travelScore}
                      </span>
                      <span className="flex items-center gap-1">
                        <BarChart3 className="w-3.5 h-3.5" />
                        Workload {s.scoreBreakdown.workloadScore}
                      </span>
                    </div>
                  )}
                </div>
                <div className="flex items-center shrink-0">
                  <Button
                    size="sm"
                    onClick={() => onAssign(s)}
                    disabled={assigningId !== null || assignedTo}
                  >
                    {assigningId === s.technicianId ? (
                      <Loader2 className="w-4 h-4 animate-spin" />
                    ) : (
                      "Assign"
                    )}
                  </Button>
                </div>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
