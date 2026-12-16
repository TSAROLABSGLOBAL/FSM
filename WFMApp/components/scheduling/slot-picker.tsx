"use client";

import React, { useMemo, useState } from "react";
import { Label } from "@/components/ui/label";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { ALL_TIME_SLOTS, getRecommendedSlots, type TimeSlot } from "./scheduling-utils";
import { ChevronDown, ChevronUp } from "lucide-react";

type Props = {
  selected: { start: string; end: string } | null;
  onSelect: (slot: { start: string; end: string }) => void;
  idPrefix?: string;
};

export function SlotPicker({ selected, onSelect, idPrefix = "slot" }: Props) {
  const [showAll, setShowAll] = useState(false);
  const recommended = useMemo(() => getRecommendedSlots(ALL_TIME_SLOTS, 5), []);

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between gap-2">
        <Label htmlFor={`${idPrefix}-recommended`}>Suggested times</Label>
        <span className="text-xs text-muted-foreground">15-minute windows</span>
      </div>
      <div
        id={`${idPrefix}-recommended`}
        className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-2"
        role="listbox"
        aria-label="Recommended arrival slots"
      >
        {recommended.map((slot) => (
          <button
            key={slot.start}
            type="button"
            role="option"
            aria-selected={selected?.start === slot.start}
            onClick={() => onSelect({ start: slot.start, end: slot.end })}
            className={cn(
              "text-left px-3 py-2 rounded-md border text-sm transition-colors min-w-[7rem]",
              selected?.start === slot.start
                ? "border-primary bg-primary/10 text-primary font-medium"
                : "border-border hover:bg-muted/50"
            )}
          >
            {slot.label}
          </button>
        ))}
      </div>
      <Button
        type="button"
        variant="ghost"
        size="sm"
        className="w-full text-muted-foreground"
        onClick={() => setShowAll((v) => !v)}
      >
        {showAll ? (
          <>
            <ChevronUp className="w-4 h-4 mr-1" />
            Hide more times
          </>
        ) : (
          <>
            <ChevronDown className="w-4 h-4 mr-1" />
            More times
          </>
        )}
      </Button>
      {showAll && (
        <div
          className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 xl:grid-cols-6 gap-2 max-h-56 overflow-y-auto p-1 rounded-md border bg-muted/20"
          role="listbox"
          aria-label="All arrival slots"
        >
          {ALL_TIME_SLOTS.map((slot: TimeSlot) => (
            <button
              key={slot.start}
              type="button"
              role="option"
              aria-selected={selected?.start === slot.start}
              onClick={() => onSelect({ start: slot.start, end: slot.end })}
              className={cn(
                "text-left px-2.5 py-1.5 rounded border text-xs transition-colors",
                selected?.start === slot.start
                  ? "border-primary bg-primary/10 text-primary"
                  : "border-border hover:bg-muted/50"
              )}
            >
              {slot.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
