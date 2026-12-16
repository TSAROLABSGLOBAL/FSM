"use client";

import React from "react";
import { cn } from "@/lib/utils";

export type SchedulingStepId = "location" | "when" | "details" | "suggestions";

export type StepDef = { id: SchedulingStepId; label: string };

const DEFAULT_STEPS: StepDef[] = [
  { id: "location", label: "Location" },
  { id: "when", label: "When" },
  { id: "details", label: "Details" },
  { id: "suggestions", label: "Assign" },
];

type Props = {
  steps?: StepDef[];
  current: SchedulingStepId;
  onStepChange: (id: SchedulingStepId) => void;
  className?: string;
};

export function SchedulingStepRail({
  steps = DEFAULT_STEPS,
  current,
  onStepChange,
  className,
}: Props) {
  return (
    <nav
      className={cn(
        "w-full grid grid-cols-2 sm:grid-cols-4 gap-2 p-2 sm:p-3 rounded-xl border bg-muted/30",
        className
      )}
      aria-label="Scheduling steps"
    >
      {steps.map((s, i) => (
        <button
          key={s.id}
          type="button"
          onClick={() => onStepChange(s.id)}
          className={cn(
            "flex items-center justify-center gap-2 px-2 sm:px-3 py-2.5 rounded-lg text-xs sm:text-sm font-medium transition-colors min-h-[44px]",
            current === s.id
              ? "bg-primary text-primary-foreground shadow-sm"
              : "text-muted-foreground hover:bg-muted/80 hover:text-foreground"
          )}
        >
          <span
            className={cn(
              "flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-[11px] tabular-nums",
              current === s.id ? "bg-primary-foreground/20" : "bg-muted"
            )}
          >
            {i + 1}
          </span>
          <span className="truncate">{s.label}</span>
        </button>
      ))}
    </nav>
  );
}
