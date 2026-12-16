"use client"

import { useCallback, useEffect, useState } from "react"
import { ProtectedRoute } from "@/components/protected-route"
import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Textarea } from "@/components/ui/textarea"
import { ClipboardCheck, RefreshCw, CheckCircle, XCircle, RotateCcw } from "lucide-react"
import {
  ManualAuditDecision,
  ManualAuditQueueItem,
  manualAuditService,
} from "@/lib/manual-audit-service"

export default function ManualAuditPage() {
  const [items, setItems] = useState<ManualAuditQueueItem[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [reason, setReason] = useState("")
  const [actor, setActor] = useState("")
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)

  const refresh = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const queue = await manualAuditService.listQueue()
      setItems(queue)
      if (selectedId && !queue.some((i) => i.id === selectedId)) {
        setSelectedId(queue[0]?.id ?? null)
      } else if (!selectedId && queue.length) {
        setSelectedId(queue[0].id)
      }
    } catch (e: any) {
      setError(e?.message ?? "Failed to load manual audit queue")
      setItems([])
    } finally {
      setLoading(false)
    }
  }, [selectedId])

  useEffect(() => {
    refresh()
  }, []) // eslint-disable-line react-hooks/exhaustive-deps

  const selected = items.find((i) => i.id === selectedId) ?? null

  const onDecide = async (decision: ManualAuditDecision) => {
    if (!selected) return
    if (!reason.trim()) {
      setMessage("Reason is required")
      return
    }
    setBusy(true)
    setMessage(null)
    try {
      const result = await manualAuditService.decide(
        selected.id,
        decision,
        reason.trim(),
        actor.trim() || undefined,
      )
      setMessage(
        `${decision.replace("_", " ")} recorded — phase is now ${result.operational_phase ?? "updated"}`,
      )
      setReason("")
      await refresh()
    } catch (e: any) {
      setMessage(e?.message ?? "Decision failed")
    } finally {
      setBusy(false)
    }
  }

  return (
    <ProtectedRoute>
      <AppShell>
        <div className="p-6 space-y-6 max-w-6xl mx-auto">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h1 className="text-2xl font-semibold flex items-center gap-2">
                <ClipboardCheck className="w-6 h-6 text-primary" />
                Manual Audit Queue
              </h1>
              <p className="text-muted-foreground text-sm mt-1">
                Tasks held in <code className="text-xs">manual_audit_pending</code> after AI evidence
                review. Approve, reject, or request a photo retake (reason required).
              </p>
            </div>
            <Button variant="outline" onClick={refresh} disabled={loading || busy}>
              <RefreshCw className={`w-4 h-4 mr-2 ${loading ? "animate-spin" : ""}`} />
              Refresh
            </Button>
          </div>

          {error ? (
            <div className="rounded-lg border border-red-200 bg-red-50 text-red-800 px-4 py-3 text-sm">
              {error}
            </div>
          ) : null}
          {message ? (
            <div className="rounded-lg border border-amber-200 bg-amber-50 text-amber-900 px-4 py-3 text-sm">
              {message}
            </div>
          ) : null}

          <div className="grid grid-cols-1 lg:grid-cols-5 gap-4">
            <Card className="lg:col-span-2">
              <CardHeader className="pb-3">
                <CardTitle className="text-base">Queue ({items.length})</CardTitle>
                <CardDescription>Oldest updates first — select a task to decide</CardDescription>
              </CardHeader>
              <CardContent className="space-y-2 max-h-[70vh] overflow-y-auto">
                {loading && !items.length ? (
                  <p className="text-sm text-muted-foreground">Loading…</p>
                ) : null}
                {!loading && !items.length ? (
                  <p className="text-sm text-muted-foreground">No tasks awaiting manual audit.</p>
                ) : null}
                {items.map((item) => {
                  const active = item.id === selectedId
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => setSelectedId(item.id)}
                      className={`w-full text-left rounded-lg border px-3 py-2 transition-colors ${
                        active
                          ? "border-primary bg-primary/5"
                          : "border-border hover:bg-muted/50"
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-medium text-sm truncate">
                          {item.name || item.id}
                        </span>
                        <Badge variant="secondary" className="text-[10px] shrink-0">
                          {item.evidence_audit?.decision || "AI"}
                        </Badge>
                      </div>
                      <p className="text-xs text-muted-foreground mt-1 truncate">
                        {item.order_id ? `WO ${item.order_id}` : item.id}
                        {item.evidence_audit?.confidence_score != null
                          ? ` · conf ${item.evidence_audit.confidence_score}`
                          : ""}
                      </p>
                    </button>
                  )
                })}
              </CardContent>
            </Card>

            <Card className="lg:col-span-3">
              <CardHeader>
                <CardTitle className="text-base">
                  {selected ? selected.name || selected.id : "Select a task"}
                </CardTitle>
                <CardDescription>
                  {selected
                    ? `Phase ${selected.operational_phase} · status ${selected.status}`
                    : "Choose an item from the queue"}
                </CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                {selected ? (
                  <>
                    <div className="rounded-md bg-muted/40 p-3 text-sm space-y-1">
                      <p>
                        <span className="text-muted-foreground">Task ID:</span>{" "}
                        <code className="text-xs">{selected.id}</code>
                      </p>
                      {selected.assigned_technician_id ? (
                        <p>
                          <span className="text-muted-foreground">Technician:</span>{" "}
                          {selected.assigned_technician_id}
                        </p>
                      ) : null}
                      {selected.error_message ? (
                        <p className="text-amber-800">{selected.error_message}</p>
                      ) : null}
                      {selected.evidence_audit?.message ? (
                        <p>
                          <span className="text-muted-foreground">AI message:</span>{" "}
                          {selected.evidence_audit.message}
                        </p>
                      ) : null}
                    </div>

                    <div className="space-y-2">
                      <label className="text-sm font-medium">Auditor (optional)</label>
                      <Input
                        value={actor}
                        onChange={(e) => setActor(e.target.value)}
                        placeholder="email or name"
                      />
                    </div>
                    <div className="space-y-2">
                      <label className="text-sm font-medium">Reason (required)</label>
                      <Textarea
                        value={reason}
                        onChange={(e) => setReason(e.target.value)}
                        placeholder="Explain approve / reject / retake…"
                        rows={3}
                      />
                    </div>

                    <div className="flex flex-wrap gap-2">
                      <Button
                        disabled={busy}
                        onClick={() => onDecide("approved")}
                        className="bg-emerald-600 hover:bg-emerald-700"
                      >
                        <CheckCircle className="w-4 h-4 mr-2" />
                        Approve
                      </Button>
                      <Button
                        disabled={busy}
                        variant="destructive"
                        onClick={() => onDecide("rejected")}
                      >
                        <XCircle className="w-4 h-4 mr-2" />
                        Reject
                      </Button>
                      <Button
                        disabled={busy}
                        variant="outline"
                        onClick={() => onDecide("retake_requested")}
                      >
                        <RotateCcw className="w-4 h-4 mr-2" />
                        Request retake
                      </Button>
                    </div>
                  </>
                ) : (
                  <p className="text-sm text-muted-foreground">No task selected.</p>
                )}
              </CardContent>
            </Card>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
