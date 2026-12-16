"use client";

import React, { useState, useCallback, useMemo, useEffect } from "react";
import { ProtectedRoute } from "@/components/protected-route";
import AppShell from "@/components/app-shell";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Badge } from "@/components/ui/badge";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { useToast } from "@/hooks/use-toast";
import { useAuth } from "@/contexts/auth-context";
import {
  schedulingService,
  type AppointmentRequestCreate,
  type SuggestionResponse,
} from "@/lib/scheduling-service";
import {
  CalendarClock,
  MapPin,
  Loader2,
  ChevronRight,
  Wrench,
  Navigation,
  Search,
} from "lucide-react";
import { cn } from "@/lib/utils";
import { SchedulingStepRail, type SchedulingStepId } from "@/components/scheduling/scheduling-step-rail";
import { SlotPicker } from "@/components/scheduling/slot-picker";
import { SuggestionList } from "@/components/scheduling/suggestion-list";
import { AiSuggestionPanel } from "@/components/scheduling/ai-suggestion-panel";
import { aiSchedulingService, type AiRecommendation } from "@/lib/ai-scheduling-service";
import { SchedulingMapStrip } from "@/components/scheduling/scheduling-map-strip";
import { ManualModePanel } from "@/components/scheduling/manual-mode-panel";
import { format, parseISO } from "date-fns";

const SKILL_OPTIONS = ["electrical", "hvac", "meter-replacement", "fiber", "general"];
const DURATION_PRESETS = [30, 60, 90, 120] as const;
const WFM_AI_MODE = process.env.NEXT_PUBLIC_WFM_AI_MODE ?? "RECOMMEND";
const AI_ENABLED = WFM_AI_MODE !== "OFF";

export default function SchedulingPage() {
  const { toast } = useToast();
  const { user } = useAuth();
  const [mode, setMode] = useState<"wizard" | "manual">("wizard");
  const [step, setStep] = useState<SchedulingStepId>("location");
  const [address, setAddress] = useState("");
  const [lat, setLat] = useState(41.9);
  const [lon, setLon] = useState(-87.65);
  const [locatedLabel, setLocatedLabel] = useState<string | null>(null);
  const [geocoding, setGeocoding] = useState(false);
  const [windowDate, setWindowDate] = useState("");
  const [selectedSlot, setSelectedSlot] = useState<{ start: string; end: string } | null>(null);
  const [durationMinutes, setDurationMinutes] = useState(60);
  const [requiredSkills, setRequiredSkills] = useState<string[]>([]);
  const [appointmentId, setAppointmentId] = useState<string | null>(null);
  const [suggestions, setSuggestions] = useState<SuggestionResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [assigningId, setAssigningId] = useState<string | null>(null);
  const [confirmAssign, setConfirmAssign] = useState<SuggestionResponse | null>(null);
  const [assignedTo, setAssignedTo] = useState<{ technicianId: string; technicianName: string } | null>(null);
  const [unassigning, setUnassigning] = useState(false);
  const [topN, setTopN] = useState(5);
  const [techLocations, setTechLocations] = useState<Record<string, { lat: number; lon: number }>>({});
  const [suggestionView, setSuggestionView] = useState<"heuristic" | "ai">("heuristic");
  const [aiRecommendations, setAiRecommendations] = useState<AiRecommendation[]>([]);
  const [aiLoading, setAiLoading] = useState(false);

  const [dateError, setDateError] = useState<string | null>(null);
  const [slotError, setSlotError] = useState<string | null>(null);

  const toISO = useCallback((dateStr: string, timeStr: string, offset = "-05:00") => {
    if (!dateStr) return "";
    const [h, m] = timeStr.split(":").map(Number);
    const pad = (n: number) => String(n).padStart(2, "0");
    return `${dateStr}T${pad(h)}:${pad(m || 0)}:00${offset}`;
  }, []);

  const windowStart = selectedSlot?.start ?? "09:00";
  const windowEnd = selectedSlot?.end ?? "12:00";

  const windowLabel = useMemo(() => {
    if (!windowDate || !selectedSlot) return "—";
    return `${windowDate} · ${selectedSlot.start}–${selectedSlot.end}`;
  }, [windowDate, selectedSlot]);

  /** Human-readable date + time for the Details step summary */
  const scheduleSummary = useMemo(() => {
    if (!windowDate) return { dateLine: null as string | null, timeLine: null as string | null };
    let dateLine: string;
    try {
      dateLine = format(parseISO(windowDate), "EEEE, MMMM d, yyyy");
    } catch {
      dateLine = windowDate;
    }
    const timeLine = selectedSlot ? `${selectedSlot.start} – ${selectedSlot.end}` : null;
    return { dateLine, timeLine };
  }, [windowDate, selectedSlot]);

  const handleGeocode = async () => {
    const q = address.trim();
    if (q.length < 3) {
      toast({ title: "Address needed", description: "Enter a street or city to find on map.", variant: "destructive" });
      return;
    }
    setGeocoding(true);
    try {
      const res = await fetch("/api/geocode", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ q }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        throw new Error(data.error || "Geocode failed");
      }
      setLat(data.lat);
      setLon(data.lon);
      setLocatedLabel(data.label || q);
      toast({ title: "Location set", description: data.label || "Coordinates updated." });
    } catch (e) {
      toast({
        title: "Could not locate",
        description: e instanceof Error ? e.message : "Try a fuller address.",
        variant: "destructive",
      });
    } finally {
      setGeocoding(false);
    }
  };

  const handleUseMyLocation = () => {
    if (!navigator.geolocation) {
      toast({ title: "Not supported", description: "Browser location is unavailable.", variant: "destructive" });
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setLat(pos.coords.latitude);
        setLon(pos.coords.longitude);
        setLocatedLabel("Current position");
        toast({ title: "Location set", description: "Using your device location." });
      },
      () => {
        toast({ title: "Permission denied", description: "Allow location access to use this.", variant: "destructive" });
      }
    );
  };

  const handleGetSuggestions = async () => {
    setDateError(null);
    setSlotError(null);
    if (!windowDate) {
      setDateError("Choose a date.");
      toast({ title: "Select date", description: "Choose a date first.", variant: "destructive" });
      return;
    }
    if (!selectedSlot) {
      setSlotError("Choose an arrival slot.");
      toast({ title: "Select time slot", description: "Choose when the technician should arrive.", variant: "destructive" });
      return;
    }
    setLoading(true);
    setSuggestions([]);
    setAssignedTo(null);
    setStep("suggestions");
    try {
      const body: AppointmentRequestCreate = {
        serviceLocation: { lat, lon, address: address || undefined },
        window: {
          start: toISO(windowDate, windowStart),
          end: toISO(windowDate, windowEnd),
        },
        requiredSkills,
        durationMinutes,
        createdBy: user?.id,
      };
      const res = await schedulingService.createAppointment(body, topN);
      setAppointmentId(res.appointmentId);
      setSuggestions(res.suggestions);
      if (res.suggestions.length === 0) {
        toast({ title: "No technicians available", description: "Try a different date or time, or relax skill filters." });
      } else {
        toast({
          title: "Suggestions ready",
          description: `${res.suggestions.length} technician(s) available in this window.`,
        });
      }
    } catch (e) {
      console.error("Failed to get technician suggestions", e);
      toast({
        title: "Could not load suggestions",
        description: "Please check that the scheduling service is running and try again.",
        variant: "destructive",
      });
      setStep("details");
    } finally {
      setLoading(false);
    }
  };

  const refetchSuggestions = async (n: number) => {
    if (!appointmentId) return;
    setLoading(true);
    try {
      const list = await schedulingService.getSuggestions(appointmentId, n);
      setSuggestions(list);
    } catch (e) {
      toast({
        title: "Could not refresh list",
        description: e instanceof Error ? e.message : "Try again.",
        variant: "destructive",
      });
    } finally {
      setLoading(false);
    }
  };

  const onTopNChange = (n: number) => {
    if (n === topN) return;
    setTopN(n);
    if (!appointmentId) return;
    void refetchSuggestions(n);
  };

  useEffect(() => {
    if (step !== "suggestions" || suggestions.length === 0) return;
    let cancelled = false;
    (async () => {
      try {
        const techs = await schedulingService.listTechnicians();
        if (cancelled) return;
        const map: Record<string, { lat: number; lon: number }> = {};
        for (const t of techs) {
          if (t.location?.lat != null && t.location?.lon != null) {
            map[t.id] = { lat: t.location.lat, lon: t.location.lon };
          }
        }
        setTechLocations(map);
      } catch {
        /* optional map */
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [step, suggestions.length]);

  const handleAssignBestFit = () => {
    if (suggestions.length > 0) setConfirmAssign(suggestions[0]);
  };

  const doAssign = async () => {
    if (!confirmAssign || !appointmentId) return;
    setAssigningId(confirmAssign.technicianId);
    setConfirmAssign(null);
    try {
      await schedulingService.assignAppointment(appointmentId, {
        technicianId: confirmAssign.technicianId,
        assignedBy: user?.id || "dispatcher",
        manual: false,
      });
      toast({
        title: "Assigned",
        description: `${confirmAssign.technicianName || confirmAssign.technicianId} is scheduled. ETA ~${confirmAssign.estimatedTravelMinutes} min.`,
      });
      setAssignedTo({
        technicianId: confirmAssign.technicianId,
        technicianName: confirmAssign.technicianName || confirmAssign.technicianId,
      });
      setSuggestions((prev) => prev.filter((s) => s.technicianId !== confirmAssign.technicianId));
    } catch (e) {
      toast({
        title: "Assign failed",
        description: e instanceof Error ? e.message : "Could not assign",
        variant: "destructive",
      });
    } finally {
      setAssigningId(null);
    }
  };

  const assignTechnician = (s: SuggestionResponse) => setConfirmAssign(s);

  const mapAiToSuggestion = (rec: AiRecommendation): SuggestionResponse => ({
    technicianId: rec.technicianId,
    technicianName: rec.technicianName,
    score: rec.score,
    scoreBreakdown: rec.scoreBreakdown,
    estimatedTravelMinutes: rec.estimatedTravelMinutes ?? 0,
    distanceKm: rec.distanceKm,
    availableWindow: rec.availableWindow,
  });

  const handleGenerateAi = async () => {
    if (!appointmentId) return;
    setAiLoading(true);
    try {
      const batch = await aiSchedulingService.generateForAppointment(appointmentId);
      const mapped: AiRecommendation[] = (batch.recommendations ?? []).map((r) => ({
        recommendationId: r.recommendationId,
        technicianId: r.technicianId,
        technicianName: r.technicianName,
        score: r.score,
        scoreBreakdown: r.scoreBreakdown ?? { skillMatch: 0, travelScore: 0, workloadScore: 0 },
        estimatedTravelMinutes: r.estimatedTravelMinutes ?? 0,
        distanceKm: r.distanceKm,
        confidence: r.confidence,
        rationale: r.rationale ?? "",
        rank: r.rank,
        source: r.source,
        status: r.status,
      }));
      setAiRecommendations(mapped);
      setSuggestionView("ai");
      toast({ title: "AI suggestions ready", description: `${mapped.length} recommendation(s) generated.` });
    } catch (e) {
      toast({
        title: "AI suggestions failed",
        description: e instanceof Error ? e.message : "Check backend AI mode (RECOMMEND).",
        variant: "destructive",
      });
    } finally {
      setAiLoading(false);
    }
  };

  const handleApproveAi = async (rec: AiRecommendation) => {
    setAssigningId(rec.technicianId);
    try {
      await aiSchedulingService.approve(rec.recommendationId);
      setAssignedTo({
        technicianId: rec.technicianId,
        technicianName: rec.technicianName || rec.technicianId,
      });
      setAiRecommendations((prev) =>
        prev.map((r) =>
          r.recommendationId === rec.recommendationId ? { ...r, status: "APPROVED" } : { ...r, status: "REJECTED" }
        )
      );
      toast({
        title: "AI recommendation approved",
        description: `${rec.technicianName || rec.technicianId} assigned.`,
      });
    } catch (e) {
      toast({
        title: "Approve failed",
        description: e instanceof Error ? e.message : "Could not approve",
        variant: "destructive",
      });
    } finally {
      setAssigningId(null);
    }
  };

  const handleUnassign = async () => {
    if (!appointmentId || !assignedTo) return;
    setUnassigning(true);
    try {
      await schedulingService.unassignAppointment(appointmentId, user?.id);
      setAssignedTo(null);
      toast({ title: "Unassigned", description: `${assignedTo.technicianName} has been removed from this appointment.` });
      const refreshed = await schedulingService.getSuggestions(appointmentId, topN);
      setSuggestions(refreshed);
    } catch (e) {
      toast({
        title: "Unassign failed",
        description: e instanceof Error ? e.message : "Could not unassign",
        variant: "destructive",
      });
    } finally {
      setUnassigning(false);
    }
  };

  const toggleSkill = (skill: string) => {
    setRequiredSkills((prev) =>
      prev.includes(skill) ? prev.filter((x) => x !== skill) : [...prev, skill]
    );
  };

  const goStep = (s: SchedulingStepId) => setStep(s);

  const primaryFooter = (
    <div
      className={cn(
        "sticky bottom-0 z-10 mt-6 -mx-4 px-4 py-3 border-t bg-background/95 backdrop-blur supports-[backdrop-filter]:bg-background/80 md:static md:border-0 md:bg-transparent md:p-0 md:mt-0"
      )}
    >
      {step === "location" && (
        <Button className="w-full md:w-auto" onClick={() => setStep("when")}>
          Next: When <ChevronRight className="w-4 h-4 ml-1" />
        </Button>
      )}
      {step === "when" && (
        <div className="flex flex-wrap gap-2 w-full md:w-auto">
          <Button variant="outline" onClick={() => setStep("location")}>
            Back
          </Button>
          <Button className="flex-1 md:flex-initial" onClick={() => setStep("details")}>
            Next: Details <ChevronRight className="w-4 h-4 ml-1" />
          </Button>
        </div>
      )}
      {step === "details" && (
        <div className="flex flex-wrap gap-2 w-full md:w-auto">
          <Button variant="outline" onClick={() => setStep("when")}>
            Back
          </Button>
          <Button className="flex-1 md:flex-initial" onClick={() => void handleGetSuggestions()} disabled={loading}>
            {loading ? <Loader2 className="w-4 h-4 animate-spin mr-2" /> : null}
            Get suggestions
          </Button>
        </div>
      )}
      {step === "suggestions" && !loading && (
        <Button
          variant="outline"
          className="w-full md:w-auto"
          onClick={() => {
            setStep("details");
            setSuggestions([]);
          }}
        >
          Change details
        </Button>
      )}
    </div>
  );

  return (
    <ProtectedRoute>
      <AppShell title="Appointment Scheduling" subtitle="One hub: schedule a visit and assign the best-fit technician">
        <div className="w-full max-w-6xl xl:max-w-7xl 2xl:max-w-[100rem] mx-auto px-4 sm:px-6 lg:px-8 xl:px-10 space-y-6 pb-24 md:pb-8">
          <Tabs value={mode} onValueChange={(v) => setMode(v as "wizard" | "manual")} className="w-full">
            <TabsList className="grid w-full max-w-xl sm:max-w-2xl lg:max-w-none lg:w-full grid-cols-2 h-11">
              <TabsTrigger value="wizard">Assistant</TabsTrigger>
              <TabsTrigger value="manual">Manual</TabsTrigger>
            </TabsList>
            <TabsContent value="manual" className="mt-4">
              <Card>
                <CardHeader>
                  <CardTitle className="text-lg">Technicians & calendar</CardTitle>
                  <p className="text-sm text-muted-foreground">
                    Search technicians and view a read-only week strip (no drag-and-drop).
                  </p>
                </CardHeader>
                <CardContent>
                  {/* Only mount when Manual tab is active — avoids scheduling API calls on Assistant tab */}
                  {mode === "manual" ? <ManualModePanel /> : null}
                </CardContent>
              </Card>
            </TabsContent>
            <TabsContent value="wizard" className="mt-4 space-y-6">
              <SchedulingStepRail current={step} onStepChange={goStep} />

              {step === "location" && (
                <div className="grid gap-6 xl:grid-cols-[1fr_minmax(260px,340px)] xl:items-start">
                  <Card className="min-w-0">
                    <CardHeader>
                      <CardTitle className="flex items-center gap-2 text-lg">
                        <MapPin className="w-5 h-5" />
                        Where is the service?
                      </CardTitle>
                      <p className="text-sm text-muted-foreground">
                        Enter the address. Coordinates power travel estimates — use locate or your position.
                      </p>
                    </CardHeader>
                    <CardContent className="space-y-4">
                      <div className="space-y-2">
                        <Label htmlFor="addr">Service address</Label>
                        <Input
                          id="addr"
                          className="text-base sm:text-sm"
                          placeholder="Street, city, or landmark"
                          value={address}
                          onChange={(e) => setAddress(e.target.value)}
                        />
                      </div>
                      <div className="flex flex-wrap gap-2">
                        <Button type="button" variant="secondary" size="sm" onClick={() => void handleGeocode()} disabled={geocoding}>
                          {geocoding ? <Loader2 className="w-4 h-4 animate-spin mr-1" /> : <Search className="w-4 h-4 mr-1" />}
                          Find on map
                        </Button>
                        <Button type="button" variant="outline" size="sm" onClick={handleUseMyLocation}>
                          <Navigation className="w-4 h-4 mr-1" />
                          Use my location
                        </Button>
                      </div>
                      {locatedLabel && (
                        <p className="text-sm text-muted-foreground">
                          Located: <span className="text-foreground font-medium">{locatedLabel}</span>
                        </p>
                      )}
                      {primaryFooter}
                    </CardContent>
                  </Card>
                  <aside className="rounded-xl border bg-muted/25 p-4 sm:p-5 text-sm space-y-3 xl:sticky xl:top-4">
                    <p className="font-semibold text-foreground">Quick tips</p>
                    <ul className="list-disc pl-4 space-y-2 text-muted-foreground leading-relaxed">
                      <li>Include city or ZIP so travel distance is accurate.</li>
                      <li>
                        <strong className="text-foreground font-medium">Find on map</strong> looks up coordinates from your text.
                      </li>
                      <li>
                        <strong className="text-foreground font-medium">Use my location</strong> when you’re at the job site.
                      </li>
                    </ul>
                  </aside>
                </div>
              )}

              {step === "when" && (
                <Card>
                  <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                      <CalendarClock className="w-5 h-5" />
                      When should we come?
                    </CardTitle>
                    <p className="text-sm text-muted-foreground">Pick a date, then a 15-minute arrival window.</p>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    <div className="space-y-2">
                      <Label htmlFor="win-date">Date</Label>
                      <Input
                        id="win-date"
                        type="date"
                        value={windowDate}
                        onChange={(e) => {
                          setWindowDate(e.target.value);
                          setDateError(null);
                        }}
                      />
                      {dateError && <p className="text-sm text-destructive">{dateError}</p>}
                    </div>
                    <SlotPicker selected={selectedSlot} onSelect={(s) => { setSelectedSlot(s); setSlotError(null); }} />
                    {slotError && <p className="text-sm text-destructive">{slotError}</p>}
                    {primaryFooter}
                  </CardContent>
                </Card>
              )}

              {step === "details" && (
                <Card>
                  <CardHeader>
                    <CardTitle className="flex items-center gap-2 text-lg">
                      <Wrench className="w-5 h-5" />
                      Appointment details
                    </CardTitle>
                    <p className="text-sm text-muted-foreground">
                      Duration and optional skills — skills affect ranking, not who appears.
                    </p>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    <div className="rounded-lg border bg-muted/30 px-3 py-3 text-sm space-y-2">
                      <div className="flex items-start justify-between gap-3">
                        <div className="flex items-start gap-2 min-w-0">
                          <CalendarClock className="w-4 h-4 text-muted-foreground shrink-0 mt-0.5" aria-hidden />
                          <div className="min-w-0 space-y-0.5">
                            <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">
                              Visit window
                            </p>
                            {scheduleSummary.dateLine ? (
                              <p className="font-semibold text-foreground">{scheduleSummary.dateLine}</p>
                            ) : (
                              <p className="text-destructive text-sm">No date selected — go back to When.</p>
                            )}
                            {scheduleSummary.timeLine ? (
                              <p className="text-muted-foreground">
                                Arrival slot <span className="text-foreground font-medium">{scheduleSummary.timeLine}</span>
                              </p>
                            ) : (
                              windowDate && (
                                <p className="text-amber-700 dark:text-amber-500 text-sm">Pick a time slot on the When step.</p>
                              )
                            )}
                          </div>
                        </div>
                        <Button type="button" variant="outline" size="sm" className="shrink-0" onClick={() => setStep("when")}>
                          Edit
                        </Button>
                      </div>
                      {(address.trim() || locatedLabel) && (
                        <div className="flex items-start gap-2 pt-2 border-t border-border/60">
                          <MapPin className="w-4 h-4 text-muted-foreground shrink-0 mt-0.5" aria-hidden />
                          <div className="min-w-0">
                            <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Location</p>
                            <p className="text-foreground break-words">{address.trim() || locatedLabel}</p>
                          </div>
                        </div>
                      )}
                    </div>
                    <div className="space-y-2">
                      <Label>Estimated duration</Label>
                      <div className="flex flex-wrap gap-2">
                        {DURATION_PRESETS.map((d) => (
                          <Button
                            key={d}
                            type="button"
                            variant={durationMinutes === d ? "default" : "outline"}
                            size="sm"
                            onClick={() => setDurationMinutes(d)}
                          >
                            {d === 60 ? "1 hr" : d < 60 ? `${d} min` : `${d / 60} hr`}
                          </Button>
                        ))}
                        <Input
                          type="number"
                          min={15}
                          max={480}
                          step={15}
                          className="w-20 inline-flex"
                          value={durationMinutes}
                          onChange={(e) => setDurationMinutes(Number(e.target.value) || 60)}
                        />
                        <span className="text-sm text-muted-foreground self-center">min</span>
                      </div>
                    </div>
                    <div className="space-y-2">
                      <Label>Optional skills</Label>
                      <div className="flex flex-wrap gap-2">
                        {SKILL_OPTIONS.map((skill) => (
                          <Badge
                            key={skill}
                            variant={requiredSkills.includes(skill) ? "default" : "outline"}
                            className="cursor-pointer"
                            onClick={() => toggleSkill(skill)}
                          >
                            {skill}
                          </Badge>
                        ))}
                      </div>
                    </div>
                    {primaryFooter}
                  </CardContent>
                </Card>
              )}

              {step === "suggestions" && (
                <Card>
                  <CardHeader>
                    <CardTitle className="text-lg">Suggested technicians</CardTitle>
                    <p className="text-sm text-muted-foreground">
                      {loading
                        ? "Loading…"
                        : suggestions.length > 0
                          ? `Technicians available in this window: ${suggestions.length}. Best match first.`
                          : "No technicians for this slot — adjust time or filters."}
                    </p>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {assignedTo && (
                      <div className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-lg bg-primary/10 border border-primary/20">
                        <span className="text-sm font-medium">
                          Assigned to <strong>{assignedTo.technicianName}</strong>
                        </span>
                        <Button variant="outline" size="sm" onClick={() => void handleUnassign()} disabled={unassigning}>
                          {unassigning ? <Loader2 className="w-4 h-4 animate-spin mr-1" /> : null}
                          Unassign
                        </Button>
                      </div>
                    )}
                    {loading && (
                      <div className="flex items-center justify-center py-12">
                        <Loader2 className="w-8 h-8 animate-spin text-muted-foreground" />
                      </div>
                    )}
                    {!loading && suggestions.length > 0 && (
                      <>
                        {AI_ENABLED && (
                          <div className="flex gap-2 border-b pb-2">
                            <Button
                              type="button"
                              size="sm"
                              variant={suggestionView === "heuristic" ? "default" : "outline"}
                              onClick={() => setSuggestionView("heuristic")}
                            >
                              Heuristic
                            </Button>
                            <Button
                              type="button"
                              size="sm"
                              variant={suggestionView === "ai" ? "default" : "outline"}
                              onClick={() => setSuggestionView("ai")}
                            >
                              AI recommendations
                            </Button>
                          </div>
                        )}
                        {suggestionView === "heuristic" && (
                          <SuggestionList
                            suggestions={suggestions}
                            topN={topN}
                            onTopNChange={onTopNChange}
                            assigningId={assigningId}
                            assignedTo={!!assignedTo}
                            onAssign={assignTechnician}
                            onAssignBestFit={handleAssignBestFit}
                          />
                        )}
                        {suggestionView === "ai" && AI_ENABLED && (
                          <AiSuggestionPanel
                            recommendations={aiRecommendations}
                            loading={aiLoading}
                            approvingId={assigningId}
                            assignedTo={!!assignedTo}
                            onGenerate={handleGenerateAi}
                            onApprove={handleApproveAi}
                          />
                        )}
                        <SchedulingMapStrip
                          jobLat={lat}
                          jobLon={lon}
                          suggestions={suggestionView === "ai" && aiRecommendations.length > 0 ? aiRecommendations.map(mapAiToSuggestion) : suggestions}
                          techLocations={techLocations}
                        />
                      </>
                    )}
                    {!loading && suggestions.length === 0 && appointmentId === null && (
                      <Button variant="outline" onClick={() => setStep("details")}>
                        Back to details
                      </Button>
                    )}
                    {primaryFooter}
                  </CardContent>
                </Card>
              )}
            </TabsContent>
          </Tabs>
        </div>

        <Dialog open={!!confirmAssign} onOpenChange={() => setConfirmAssign(null)}>
          <DialogContent>
            <DialogHeader>
              <DialogTitle>Confirm assignment</DialogTitle>
              {confirmAssign ? (
                <DialogDescription className="space-y-2">
                  <span className="block">
                    Assign to{" "}
                    <strong className="text-foreground">{confirmAssign.technicianName || confirmAssign.technicianId}</strong>
                  </span>
                  <span className="block text-muted-foreground">
                    ETA ~{confirmAssign.estimatedTravelMinutes} min · Window {windowLabel}
                  </span>
                </DialogDescription>
              ) : (
                <DialogDescription>Review and confirm.</DialogDescription>
              )}
            </DialogHeader>
            <DialogFooter>
              <Button variant="outline" onClick={() => setConfirmAssign(null)}>
                Cancel
              </Button>
              <Button onClick={() => void doAssign()} disabled={!confirmAssign || assigningId !== null}>
                Assign
              </Button>
            </DialogFooter>
          </DialogContent>
        </Dialog>
      </AppShell>
    </ProtectedRoute>
  );
}
