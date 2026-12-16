"use client";

import React, { useState } from "react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Progress } from "@/components/ui/progress";
import type { AiRecommendation } from "@/lib/ai-scheduling-service";
import { Bot, ChevronDown, ChevronRight, Loader2, Sparkles } from "lucide-react";

type Props = {
  recommendations: AiRecommendation[];
  loading: boolean;
  approvingId: string | null;
  assignedTo: boolean;
  confidenceThreshold?: number;
  onGenerate: () => void;
  onApprove: (rec: AiRecommendation) => void;
};

export function AiSuggestionPanel({
  recommendations,
  loading,
  approvingId,
  assignedTo,
  confidenceThreshold = 0.65,
  onGenerate,
  onApprove,
}: Props) {
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Sparkles className="w-5 h-5 text-primary" />
          <span className="font-medium">AI recommendations</span>
          <Badge variant="secondary">Human approval required</Badge>
        </div>
        <Button type="button" variant="outline" onClick={onGenerate} disabled={loading || assignedTo}>
          {loading ? <Loader2 className="w-4 h-4 animate-spin mr-2" /> : <Bot className="w-4 h-4 mr-2" />}
          Generate AI suggestions
        </Button>
      </div>

      {recommendations.length === 0 && !loading && (
        <p className="text-sm text-muted-foreground">
          No AI recommendations yet. Generate suggestions to compare with heuristic rankings.
        </p>
      )}

      <ul className="space-y-2">
        {recommendations.map((rec) => {
          const isOpen = expanded[rec.recommendationId];
          const lowConfidence = rec.confidence < confidenceThreshold;
          return (
            <li
              key={rec.recommendationId}
              className={`rounded-xl border bg-card overflow-hidden ${lowConfidence ? "border-amber-500/50" : ""}`}
            >
              <div className="flex flex-wrap items-stretch gap-3 p-3 sm:p-4">
                <div className="flex-1 min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <p className="font-semibold truncate">{rec.technicianName || rec.technicianId}</p>
                    <Badge variant={rec.source === "AI" ? "default" : "outline"}>{rec.source}</Badge>
                    <Badge variant={lowConfidence ? "destructive" : "secondary"}>
                      {(rec.confidence * 100).toFixed(0)}% confidence
                    </Badge>
                    {lowConfidence && (
                      <Badge variant="outline" className="text-amber-700 border-amber-500">
                        SLA risk — review
                      </Badge>
                    )}
                  </div>
                  <p className="text-sm text-muted-foreground">
                    Score {rec.score.toFixed(0)} · ETA ~{rec.estimatedTravelMinutes} min
                    {rec.distanceKm != null ? ` · ${rec.distanceKm.toFixed(1)} km` : ""}
                  </p>
                  <Progress value={Math.min(100, rec.confidence * 100)} className="h-1.5 max-w-xs" />
                  <button
                    type="button"
                    onClick={() =>
                      setExpanded((prev) => ({ ...prev, [rec.recommendationId]: !prev[rec.recommendationId] }))
                    }
                    className="flex items-center gap-1 text-xs text-muted-foreground hover:text-foreground"
                  >
                    {isOpen ? <ChevronDown className="w-3.5 h-3.5" /> : <ChevronRight className="w-3.5 h-3.5" />}
                    Rationale
                  </button>
                  {isOpen && (
                    <p className="text-sm text-muted-foreground border-t pt-2 mt-1">{rec.rationale}</p>
                  )}
                </div>
                <Button
                  size="sm"
                  onClick={() => onApprove(rec)}
                  disabled={approvingId !== null || assignedTo || rec.status !== "PENDING"}
                >
                  {approvingId === rec.recommendationId ? (
                    <Loader2 className="w-4 h-4 animate-spin" />
                  ) : (
                    "Approve"
                  )}
                </Button>
              </div>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
