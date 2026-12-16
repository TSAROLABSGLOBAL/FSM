"use client"

import { useCallback, useEffect, useState } from "react"
import Link from "next/link"
import AppShell from "@/components/app-shell"
import { ProtectedRoute } from "@/components/protected-route"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  AlertCircle,
  CheckCircle,
  Loader2,
  MapPin,
  Play,
  Radio,
  RefreshCw,
  Sparkles,
  Users,
} from "lucide-react"
import {
  dispatchService,
  type AssignmentPlan,
  type PendingTaskSummary,
  type SchedulingAnalytics,
  type TechnicianAvailability,
} from "@/lib/dispatch-service"
import {
  computeSlaStatus,
  slaStatusBadgeClass,
  slaStatusLabel,
} from "@/lib/sla-utils"

export default function DispatchPage() {
  const [pending, setPending] = useState<PendingTaskSummary[]>([])
  const [availability, setAvailability] = useState<TechnicianAvailability[]>([])
  const [analytics, setAnalytics] = useState<SchedulingAnalytics | null>(null)
  const [plan, setPlan] = useState<AssignmentPlan[]>([])
  const [unassignable, setUnassignable] = useState<string[]>([])
  const [loading, setLoading] = useState(true)
  const [optimizing, setOptimizing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [lastPlanId, setLastPlanId] = useState<string | null>(null)

  const loadData = useCallback(async () => {
    try {
      setLoading(true)
      setError(null)
      const today = new Date().toISOString().slice(0, 10)
      const [pendingTasks, techAvailability, kpi] = await Promise.all([
        dispatchService.getPendingTasks(),
        dispatchService.getTechnicianAvailability(today),
        dispatchService.getSchedulingAnalytics(),
      ])
      setPending(pendingTasks)
      setAvailability(techAvailability)
      setAnalytics(kpi)
    } catch (e) {
      setError(e instanceof Error ? e.message : "Failed to load dispatch data")
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    loadData()
  }, [loadData])

  const runOptimize = async (dryRun: boolean) => {
    try {
      setOptimizing(true)
      setError(null)
      const result = await dispatchService.optimize({ dryRun })
      setPlan(result.assignments)
      setUnassignable(result.unassignableTaskIds)
      setLastPlanId(result.planId)
      if (!dryRun) {
        await loadData()
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : "Dispatch optimize failed")
    } finally {
      setOptimizing(false)
    }
  }

  const urgentCount = pending.filter((t) =>
    ["critical", "emergency", "high", "urgent"].includes((t.priority || "").toLowerCase())
  ).length

  return (
    <ProtectedRoute>
      <AppShell
        title="Dispatch Console"
        subtitle="Smart scheduling backlog, batch assignment, and SLA visibility"
      >
        <div className="px-6 py-4 space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap gap-2">
              <Button variant="outline" size="sm" onClick={loadData} disabled={loading || optimizing}>
                <RefreshCw className={`w-4 h-4 mr-2 ${loading ? "animate-spin" : ""}`} />
                Refresh
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => runOptimize(true)}
                disabled={loading || optimizing}
              >
                <Sparkles className="w-4 h-4 mr-2" />
                Preview Plan
              </Button>
              <Button size="sm" onClick={() => runOptimize(false)} disabled={loading || optimizing}>
                {optimizing ? (
                  <Loader2 className="w-4 h-4 mr-2 animate-spin" />
                ) : (
                  <Play className="w-4 h-4 mr-2" />
                )}
                Apply Assignments
              </Button>
              <Button variant="ghost" size="sm" asChild>
                <Link href="/dispatch-map">Open Dispatch Map</Link>
              </Button>
            </div>
            {lastPlanId && (
              <span className="text-xs text-muted-foreground">Last plan: {lastPlanId.slice(0, 8)}…</span>
            )}
          </div>

          {error && (
            <div className="rounded-md border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800 flex items-center gap-2">
              <AlertCircle className="w-4 h-4 shrink-0" />
              {error}
            </div>
          )}

          <div className="grid grid-cols-2 md:grid-cols-5 gap-4">
            <Card>
              <CardContent className="p-4">
                <p className="text-sm text-muted-foreground">Pending Tasks</p>
                <p className="text-2xl font-bold">{loading ? "—" : pending.length}</p>
              </CardContent>
            </Card>
            <Card>
              <CardContent className="p-4">
                <p className="text-sm text-muted-foreground">Active Technicians</p>
                <p className="text-2xl font-bold">{loading ? "—" : availability.length}</p>
              </CardContent>
            </Card>
            <Card>
              <CardContent className="p-4">
                <p className="text-sm text-muted-foreground">Urgent / High</p>
                <p className="text-2xl font-bold text-orange-600">{loading ? "—" : urgentCount}</p>
              </CardContent>
            </Card>
            <Card>
              <CardContent className="p-4">
                <p className="text-sm text-muted-foreground">SLA Compliance</p>
                <p className="text-2xl font-bold text-green-700">
                  {analytics ? `${analytics.slaCompliancePct.toFixed(1)}%` : "—"}
                </p>
              </CardContent>
            </Card>
            <Card>
              <CardContent className="p-4">
                <p className="text-sm text-muted-foreground">Assignment Rate</p>
                <p className="text-2xl font-bold">
                  {analytics ? `${analytics.assignmentSuccessRate.toFixed(1)}%` : "—"}
                </p>
              </CardContent>
            </Card>
          </div>

          <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
            <div className="xl:col-span-2 space-y-6">
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <Radio className="w-5 h-5" />
                    Pending Dispatch Queue
                  </CardTitle>
                  <CardDescription>
                    Unassigned tasks with constraint-based top candidate (skills, distance, calendar)
                  </CardDescription>
                </CardHeader>
                <CardContent className="space-y-3">
                  {loading ? (
                    <div className="flex justify-center py-8">
                      <Loader2 className="w-6 h-6 animate-spin text-muted-foreground" />
                    </div>
                  ) : pending.length === 0 ? (
                    <p className="text-sm text-muted-foreground py-6 text-center">No pending tasks in queue</p>
                  ) : (
                    pending.map((task) => {
                      const sla = computeSlaStatus(null, task.scheduledEnd, task.priority)
                      return (
                        <div key={task.taskId} className="border rounded-lg p-4 space-y-2">
                          <div className="flex items-start justify-between gap-2">
                            <div>
                              <div className="flex flex-wrap items-center gap-2 mb-1">
                                <Badge variant="outline">{task.priority || "medium"}</Badge>
                                <Badge className={slaStatusBadgeClass(sla.status)}>{slaStatusLabel(sla.status)}</Badge>
                              </div>
                              <h4 className="font-semibold">{task.taskName || task.taskId}</h4>
                              <p className="text-xs text-muted-foreground">{task.taskId}</p>
                            </div>
                            {task.topCandidate ? (
                              <Badge className="bg-green-100 text-green-800 shrink-0">
                                Score {task.topCandidate.score.toFixed(0)}
                              </Badge>
                            ) : (
                              <Badge variant="destructive" className="shrink-0">No candidate</Badge>
                            )}
                          </div>
                          {task.topCandidate && (
                            <div className="text-sm bg-muted/50 rounded p-2">
                              <p className="font-medium">{task.topCandidate.technicianName}</p>
                              <p className="text-xs text-muted-foreground">
                                ETA ~{task.topCandidate.travelEtaMinutes} min · {task.topCandidate.rationale}
                              </p>
                            </div>
                          )}
                        </div>
                      )
                    })
                  )}
                </CardContent>
              </Card>

              {(plan.length > 0 || unassignable.length > 0) && (
                <Card>
                  <CardHeader>
                    <CardTitle className="flex items-center gap-2">
                      <CheckCircle className="w-5 h-5" />
                      Assignment Plan
                    </CardTitle>
                    <CardDescription>Result from batch optimizer (dry-run or committed)</CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-3">
                    {plan.map((row) => (
                      <div key={row.taskId} className="border rounded p-3 text-sm">
                        <div className="font-medium">{row.taskName}</div>
                        <div className="text-muted-foreground">
                          → {row.technicianName} (score {row.score.toFixed(1)}, ETA {row.travelEtaMinutes} min)
                          {row.dryRun && " · preview only"}
                        </div>
                      </div>
                    ))}
                    {unassignable.length > 0 && (
                      <div className="text-sm text-red-700 bg-red-50 border border-red-100 rounded p-3">
                        Unassignable: {unassignable.join(", ")}
                      </div>
                    )}
                  </CardContent>
                </Card>
              )}
            </div>

            <div className="space-y-6">
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <Users className="w-5 h-5" />
                    Technician Availability
                  </CardTitle>
                  <CardDescription>Today&apos;s utilization and calendar blocks</CardDescription>
                </CardHeader>
                <CardContent className="space-y-3 max-h-[420px] overflow-y-auto">
                  {loading ? (
                    <Loader2 className="w-5 h-5 animate-spin mx-auto" />
                  ) : (
                    availability.map((tech) => (
                      <div key={tech.technicianId} className="border rounded p-3 text-sm">
                        <div className="font-medium">{tech.technicianName}</div>
                        <div className="text-muted-foreground text-xs">
                          {tech.currentTaskCount}/{tech.maxConcurrentTasks} tasks · {tech.utilizationPct}% utilized
                        </div>
                        {tech.calendarEntries.length > 0 && (
                          <div className="mt-1 text-xs text-muted-foreground">
                            {tech.calendarEntries.length} calendar block(s) today
                          </div>
                        )}
                      </div>
                    ))
                  )}
                </CardContent>
              </Card>

              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <MapPin className="w-5 h-5" />
                    Dispatch Map
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  <p className="text-sm text-muted-foreground mb-3">
                    View technician and task locations on the live map with SLA indicators.
                  </p>
                  <Button variant="outline" className="w-full" asChild>
                    <Link href="/dispatch-map">Open Dispatch Map</Link>
                  </Button>
                </CardContent>
              </Card>
            </div>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
