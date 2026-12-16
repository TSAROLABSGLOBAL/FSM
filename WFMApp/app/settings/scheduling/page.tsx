"use client";

import React, { useEffect, useState } from "react";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { Slider } from "@/components/ui/slider";
import { useToast } from "@/hooks/use-toast";
import {
  schedulingService,
  type SchedulingConfigResponse,
} from "@/lib/scheduling-service";
import { Loader2 } from "lucide-react";

function normalizeWeights(w: { skill: number; travel: number; workload: number }) {
  const s = w.skill + w.travel + w.workload;
  if (s <= 0) return { skill: 0.5, travel: 0.3, workload: 0.2 };
  return { skill: w.skill / s, travel: w.travel / s, workload: w.workload / s };
}

export default function SchedulingSettingsPage() {
  const { toast } = useToast();
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [skill, setSkill] = useState(50);
  const [travel, setTravel] = useState(30);
  const [workload, setWorkload] = useState(20);
  const [speed, setSpeed] = useState([40]);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const c: SchedulingConfigResponse = await schedulingService.getSchedulingConfig();
        if (cancelled) return;
        const w = c.weights;
        setSkill(Math.round(w.skill * 100));
        setTravel(Math.round(w.travel * 100));
        setWorkload(Math.round(w.workload * 100));
        setSpeed([c.avgSpeedKmh]);
      } catch (e) {
        toast({
          title: "Could not load config",
          description: e instanceof Error ? e.message : "Is the scheduling service running?",
          variant: "destructive",
        });
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [toast]);

  const save = async () => {
    setSaving(true);
    try {
      const raw = { skill: skill / 100, travel: travel / 100, workload: workload / 100 };
      const weights = normalizeWeights(raw);
      await schedulingService.updateSchedulingConfig({
        weights: {
          skill: weights.skill,
          travel: weights.travel,
          workload: weights.workload,
        },
        avgSpeedKmh: speed[0],
      });
      toast({ title: "Saved", description: "Scheduling weights and travel speed updated." });
    } catch (e) {
      toast({
        title: "Save failed",
        description: e instanceof Error ? e.message : "Try again.",
        variant: "destructive",
      });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center py-16 text-muted-foreground">
        <Loader2 className="w-8 h-8 animate-spin mr-2" />
        Loading scheduling settings…
      </div>
    );
  }

  return (
    <div className="animate-fade-in-delay-200 max-w-xl space-y-6">
      <Card>
        <CardHeader>
          <CardTitle>Scheduling</CardTitle>
          <CardDescription>
            Scoring weights (skill, travel, workload) and average travel speed used for ETA and ranking. Values are normalized to sum to 100%.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-8">
          <div className="space-y-3">
            <div className="flex justify-between text-sm">
              <Label>Skill match</Label>
              <span className="text-muted-foreground tabular-nums">{skill}%</span>
            </div>
            <Slider value={[skill]} min={0} max={100} step={1} onValueChange={(v) => setSkill(v[0] ?? 0)} />
          </div>
          <div className="space-y-3">
            <div className="flex justify-between text-sm">
              <Label>Travel</Label>
              <span className="text-muted-foreground tabular-nums">{travel}%</span>
            </div>
            <Slider value={[travel]} min={0} max={100} step={1} onValueChange={(v) => setTravel(v[0] ?? 0)} />
          </div>
          <div className="space-y-3">
            <div className="flex justify-between text-sm">
              <Label>Workload</Label>
              <span className="text-muted-foreground tabular-nums">{workload}%</span>
            </div>
            <Slider value={[workload]} min={0} max={100} step={1} onValueChange={(v) => setWorkload(v[0] ?? 0)} />
          </div>
          <div className="space-y-3">
            <div className="flex justify-between text-sm">
              <Label>Average travel speed (km/h)</Label>
              <span className="text-muted-foreground tabular-nums">{speed[0]}</span>
            </div>
            <Slider value={speed} min={5} max={120} step={1} onValueChange={setSpeed} />
          </div>
          <Button onClick={() => void save()} disabled={saving}>
            {saving ? <Loader2 className="w-4 h-4 animate-spin mr-2" /> : null}
            Save
          </Button>
        </CardContent>
      </Card>
    </div>
  );
}
