"use client"

import { useState, useEffect } from "react"
import { ProtectedRoute } from "@/components/protected-route"
import AppShell from "@/components/app-shell"
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { BarChart3, ChevronDown, Download, RefreshCw, FileText, CheckCircle2, Clock, Users, Database, PieChart, Activity, AlertTriangle } from "lucide-react"

import { authService } from "@/lib/auth-service"
import { vendorService, type TechnicianTravelHistoryPoint } from "@/lib/vendor-service"
import {
  buildTechnicianWorkload,
  taskAssigneeKey,
  vendorTechnicianId,
  type TechnicianWorkloadRow,
} from "@/lib/reports-workload"

/** Aligns with PriorityEnum: critical + urgent → urgent bucket in UI */
function priorityBucket(p: unknown): "urgent" | "high" | "medium" | "low" {
  const s = String(p ?? "").toLowerCase()
  if (s === "critical" || s === "urgent") return "urgent"
  if (s === "high") return "high"
  if (s === "medium") return "medium"
  if (s === "low") return "low"
  return "medium"
}

function normStatus(s: unknown): string {
  return String(s ?? "").toLowerCase()
}

function formatDateInput(date: Date): string {
  return date.toISOString().slice(0, 10)
}

function startOfDateIso(value: string): string | undefined {
  if (!value) return undefined
  const date = new Date(`${value}T00:00:00`)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

function endOfDateIso(value: string): string | undefined {
  if (!value) return undefined
  const date = new Date(`${value}T23:59:59.999`)
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

function getTaskEventDate(task: Record<string, unknown>): Date | null {
  const raw =
    task.completed_at ??
    task.completedAt ??
    task.scheduled_start ??
    task.scheduledStart ??
    task.updated_at ??
    task.updatedAt ??
    task.created_at ??
    task.createdAt
  if (!raw) return null
  const date = new Date(String(raw))
  return Number.isNaN(date.getTime()) ? null : date
}

function csvValue(value: unknown): string {
  return `"${String(value ?? "").replace(/"/g, '""')}"`
}

function normalizedName(value: unknown): string {
  return String(value ?? "").trim().toLowerCase()
}

function taskMatchesTechnician(task: Record<string, unknown>, technician: Record<string, unknown>): boolean {
  const idKey = vendorTechnicianId(technician).toLowerCase()
  const technicianName = normalizedName(technician.name)
  const assigneeKey = taskAssigneeKey(task)
  const leadId = String(task.assigned_lead_id ?? task.assignedLeadId ?? "").trim().toLowerCase()
  const assignedNames = [
    task.technician_name,
    task.assigned_technician_name,
    task.assignedTechnicianName,
    task.assigned_lead_name,
    task.assignedLeadName,
  ].map(normalizedName).filter(Boolean)

  return Boolean(
    (idKey && (assigneeKey === idKey || leadId === idKey)) ||
    (technicianName && assignedNames.includes(technicianName))
  )
}

type TechnicianActivityExportSection = "taskWorkLogs" | "travelLocation" | "attendancePerformance"

export default function ReportsPage() {
  const [loading, setLoading] = useState(true)
  const [orders, setOrders] = useState<any[]>([])
  const [tasks, setTasks] = useState<any[]>([])
  const [technicians, setTechnicians] = useState<any[]>([])
  const [loadError, setLoadError] = useState<string | null>(null)
  const [partialErrors, setPartialErrors] = useState<string[] | null>(null)
  const [technicianWorkload, setTechnicianWorkload] = useState<TechnicianWorkloadRow[]>([])
  const [activityTechnicianId, setActivityTechnicianId] = useState("all")
  const [activityStartDate, setActivityStartDate] = useState(() => {
    const date = new Date()
    date.setDate(date.getDate() - 7)
    return formatDateInput(date)
  })
  const [activityEndDate, setActivityEndDate] = useState(() => formatDateInput(new Date()))
  const [travelHistoryByTechnician, setTravelHistoryByTechnician] = useState<Record<string, TechnicianTravelHistoryPoint[]>>({})
  const [travelHistoryLoading, setTravelHistoryLoading] = useState(false)
  const [technicianSearch, setTechnicianSearch] = useState("All technicians")
  const [technicianDropdownOpen, setTechnicianDropdownOpen] = useState(false)

  useEffect(() => {
    fetchData()
  }, [])

  useEffect(() => {
    if (activityTechnicianId === "all") {
      setTechnicianSearch("All technicians")
      return
    }
    const selected = technicians.find((tech) => vendorTechnicianId(tech) === activityTechnicianId)
    setTechnicianSearch(String(selected?.name ?? activityTechnicianId))
  }, [activityTechnicianId, technicians])

  useEffect(() => {
    if (technicians.length === 0) {
      setTravelHistoryByTechnician({})
      return
    }

    let cancelled = false
    const startTime = startOfDateIso(activityStartDate)
    const endTime = endOfDateIso(activityEndDate)
    const selectedTechnicians = technicians.filter((tech) => {
      const id = vendorTechnicianId(tech)
      return activityTechnicianId === "all" || id === activityTechnicianId
    })

    const loadTravelHistory = async () => {
      setTravelHistoryLoading(true)
      try {
        const entries = await Promise.all(
          selectedTechnicians.map(async (tech) => {
            const id = vendorTechnicianId(tech)
            if (!id) return ["", []] as const
            const points = await vendorService.fetchTravelHistory(id, startTime, endTime, 500)
            return [id, points] as const
          })
        )
        if (cancelled) return
        setTravelHistoryByTechnician(
          Object.fromEntries(entries.filter(([id]) => Boolean(id)))
        )
      } finally {
        if (!cancelled) setTravelHistoryLoading(false)
      }
    }

    loadTravelHistory()

    return () => {
      cancelled = true
    }
  }, [activityTechnicianId, activityStartDate, activityEndDate, technicians])

  const fetchData = async () => {
    try {
      setLoading(true)
      setLoadError(null)
      setPartialErrors(null)

      const headers: Record<string, string> = {
        ...authService.getAuthHeaders(),
      }

      const res = await fetch("/api/reports", {
        headers,
        credentials: "same-origin",
        cache: "no-store",
      })
      const body = await res.json().catch(() => ({}))

      if (!res.ok) {
        setLoadError(body?.details || body?.error || `Reports API failed (${res.status})`)
        setOrders([])
        setTasks([])
        setTechnicians([])
        setTechnicianWorkload([])
        return
      }

      const rawOrders = Array.isArray(body.orders) ? body.orders : []
      const rawTasks = Array.isArray(body.tasks) ? body.tasks : []
      const rawTechs = Array.isArray(body.technicians) ? body.technicians : []
      const mappedTechs = rawTechs.map((t: any) => ({
        ...t,
        id: t.id ?? t._id,
      }))

      setOrders(
        rawOrders.map((o: any) => ({
          ...o,
          id: o.id ?? o._id,
        }))
      )
      setTasks(rawTasks)
      setTechnicians(mappedTechs)
      setTechnicianWorkload(
        Array.isArray(body.technicianWorkload)
          ? (body.technicianWorkload as TechnicianWorkloadRow[])
          : buildTechnicianWorkload(rawTasks, mappedTechs)
      )
      if (Array.isArray(body.errors) && body.errors.length > 0) {
        setPartialErrors(body.errors)
      }
    } catch (error) {
      console.error("Failed to load reporting data:", error)
      setLoadError(error instanceof Error ? error.message : "Failed to load reporting data")
      setTechnicianWorkload([])
    } finally {
      setLoading(false)
    }
  }

  // --- Aggregate Analytics Calculations ---

  // Order Calculations
  const completedOrders = orders.filter(o => normStatus(o.status) === "completed").length

  const orderPriorityCounts = {
    urgent: orders.filter(o => priorityBucket(o.priority) === "urgent").length,
    high: orders.filter(o => priorityBucket(o.priority) === "high").length,
    medium: orders.filter(o => priorityBucket(o.priority) === "medium").length,
    low: orders.filter(o => priorityBucket(o.priority) === "low").length,
  }

  // Task Calculations
  const completedTasks = tasks.filter(t => normStatus(t.status) === "completed").length
  const pendingTasks = tasks.filter(t =>
    ["pending", "in_progress", "scheduled", "assigned"].includes(normStatus(t.status))
  ).length

  const activityStart = activityStartDate ? new Date(`${activityStartDate}T00:00:00`) : null
  const activityEnd = activityEndDate ? new Date(`${activityEndDate}T23:59:59.999`) : null
  const selectedActivityTechnicians = technicians.filter((tech) => {
    const id = vendorTechnicianId(tech)
    return activityTechnicianId === "all" || id === activityTechnicianId
  })
  const selectedActivityTechIds = new Set(
    selectedActivityTechnicians.map((tech) => vendorTechnicianId(tech).toLowerCase()).filter(Boolean)
  )
  const selectedActivityTechById = new Map(
    selectedActivityTechnicians.map((tech) => [vendorTechnicianId(tech).toLowerCase(), tech])
  )
  const technicianSearchTerm = technicianSearch.trim().toLowerCase()
  const filteredTechnicianOptions = technicians.filter((tech) => {
    if (!technicianSearchTerm || technicianSearchTerm === "all technicians") return true
    const id = vendorTechnicianId(tech).toLowerCase()
    const name = normalizedName(tech.name)
    const skill = normalizedName(tech.skills?.[0] ?? tech.specialization)
    return name.includes(technicianSearchTerm) || id.includes(technicianSearchTerm) || skill.includes(technicianSearchTerm)
  })
  const activityTasks = tasks.filter((task) => {
    if (!task || typeof task !== "object") return false
    const taskRecord = task as Record<string, unknown>
    const assigneeKey = taskAssigneeKey(taskRecord)
    if (
      activityTechnicianId !== "all" &&
      selectedActivityTechIds.size > 0 &&
      (!assigneeKey || !selectedActivityTechIds.has(assigneeKey))
    ) {
      return false
    }
    const eventDate = getTaskEventDate(taskRecord)
    if (activityStart && eventDate && eventDate < activityStart) return false
    if (activityEnd && eventDate && eventDate > activityEnd) return false
    return true
  })
  const sampleWorkLogRows = activityTasks.length > 0
    ? []
    : selectedActivityTechnicians.slice(0, 6).map((tech, index) => {
      const statuses = ["completed", "in_progress", "scheduled", "completed", "assigned", "scheduled"]
      const taskNames = [
        "Completed service verification",
        "Route check and site arrival",
        "Equipment inspection log",
        "Customer sign-off update",
        "Assigned field visit",
        "Pending dispatch follow-up",
      ]
      const date = new Date()
      date.setHours(date.getHours() - (index + 1) * 3)
      return {
        technician: String(tech.name ?? vendorTechnicianId(tech) ?? "Technician"),
        task: taskNames[index % taskNames.length],
        status: statuses[index % statuses.length],
        date,
        source: "Sample work log",
      }
    })
  const activityTravelPoints = Object.values(travelHistoryByTechnician).flat()
  const activityWorkloadRows = technicianWorkload.filter((row) => {
    const id = vendorTechnicianId(row)
    return activityTechnicianId === "all" || id === activityTechnicianId
  })
  const workloadCompletedTotal = activityWorkloadRows.reduce((sum, row) => sum + Number(row.completedTasks ?? 0), 0)
  const workloadPendingTotal = activityWorkloadRows.reduce((sum, row) => sum + Number(row.pendingTasks ?? 0), 0)
  const activityCompletedTasks = activityTasks.length > 0
    ? activityTasks.filter((task) => normStatus((task as Record<string, unknown>).status) === "completed")
    : sampleWorkLogRows.filter((row) => normStatus(row.status) === "completed")
  const activityPendingTasks = activityTasks.length > 0
    ? activityTasks.filter((task) => normStatus((task as Record<string, unknown>).status) !== "completed")
    : sampleWorkLogRows.filter((row) => normStatus(row.status) !== "completed")
  const activityCompletedCount = activityTasks.length > 0 ? activityCompletedTasks.length : workloadCompletedTotal || activityCompletedTasks.length
  const activityPendingCount = activityTasks.length > 0 ? activityPendingTasks.length : workloadPendingTotal || activityPendingTasks.length
  const activityTimeline = [
    ...activityTasks.map((task) => {
      const taskRecord = task as Record<string, unknown>
      const assigneeKey = taskAssigneeKey(taskRecord)
      const tech = selectedActivityTechById.get(assigneeKey)
      return {
        timestamp: getTaskEventDate(taskRecord)?.toISOString() || "",
        technician: String(tech?.name ?? taskRecord.technician_name ?? taskRecord.assigned_technician_name ?? "Unassigned"),
        activity: "Task History",
        detail: `${String(taskRecord.name ?? taskRecord.title ?? taskRecord.id ?? "Task")} - ${String(taskRecord.status ?? "unknown")}`,
      }
    }),
    ...sampleWorkLogRows.map((row) => ({
      timestamp: row.date.toISOString(),
      technician: row.technician,
      activity: "Work Logs",
      detail: `${row.task} - ${row.status}`,
    })),
    ...Object.entries(travelHistoryByTechnician).flatMap(([technicianId, points]) => {
      const tech = selectedActivityTechById.get(technicianId.toLowerCase())
      return points.map((point) => ({
        timestamp: point.timestamp,
        technician: String(tech?.name ?? technicianId),
        activity: "Travel History",
        detail: `${point.latitude}, ${point.longitude}`,
      }))
    }),
  ].sort((a, b) => String(a.timestamp).localeCompare(String(b.timestamp)))

  // --- Export Handling ---

  const downloadCSV = (headers: string[], rows: unknown[][], filename: string) => {
    const csvContent = [
      headers.join(','),
      ...rows.map(row => row.map(csvValue).join(','))
    ].join('\n')

    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' })
    const link = document.createElement("a")
    const url = URL.createObjectURL(blob)
    link.setAttribute("href", url)
    link.setAttribute("download", filename)
    link.style.visibility = 'hidden'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    URL.revokeObjectURL(url)
  }

  const buildTaskWorkLogExportRows = () => {
    if (activityTasks.length > 0) {
      return activityTasks.map((task) => {
        const taskRecord = task as Record<string, unknown>
        const assigneeKey = taskAssigneeKey(taskRecord)
        const tech = selectedActivityTechById.get(assigneeKey)
        return [
          tech?.name ?? taskRecord.technician_name ?? taskRecord.assigned_technician_name ?? 'Unassigned',
          getTaskEventDate(taskRecord)?.toISOString() ?? '',
          taskRecord.name ?? taskRecord.title ?? taskRecord.id ?? '',
          taskRecord.status ?? '',
          taskRecord.priority ?? '',
          taskRecord.process_definition_key ?? taskRecord.processDefinitionKey ?? '',
          `Assignment: ${taskRecord.assigned_technician_id ?? taskRecord.assignedTechnicianId ?? taskRecord.assigned_lead_id ?? ''}`,
        ]
      })
    }

    return sampleWorkLogRows.map((row) => [
      row.technician,
      row.date.toISOString(),
      row.task,
      row.status,
      '',
      row.source,
      'Sample work log generated from selected technician filter',
    ])
  }

  const buildTravelLocationExportRows = () =>
    Object.entries(travelHistoryByTechnician).flatMap(([technicianId, points]) => {
      const tech = selectedActivityTechById.get(technicianId.toLowerCase())
      return points.map((point, index) => [
        tech?.name ?? technicianId,
        technicianId,
        point.timestamp,
        point.latitude,
        point.longitude,
        index + 1,
        'GPS location point for travel history and location map replay',
      ])
    })

  const buildAttendancePerformanceExportRows = () =>
    selectedActivityTechnicians.flatMap((tech) => {
      const id = vendorTechnicianId(tech)
      const techTasks = activityTasks.filter((task) => taskMatchesTechnician(task as Record<string, unknown>, tech))
      const workloadRow = technicianWorkload.find((row) => vendorTechnicianId(row).toLowerCase() === id.toLowerCase())
      const techTravel = travelHistoryByTechnician[id] ?? []
      const totalTasks = techTasks.length || Number(workloadRow?.totalAssigned ?? 0)
      const completedTasks = techTasks.length
        ? techTasks.filter((task) => normStatus((task as Record<string, unknown>).status) === 'completed').length
        : Number(workloadRow?.completedTasks ?? 0)
      const openTasks = Math.max(0, totalTasks - completedTasks)
      const timelineEvents = activityTimeline.filter((event) => event.technician === String(tech.name ?? id)).length
      return [
        [
          'Attendance',
          tech.name ?? id,
          tech.status ?? '',
          tech.skills?.[0] ?? tech.specialization ?? '',
          totalTasks,
          completedTasks,
          openTasks,
          techTravel.length,
          techTravel.length > 0 ? 'Present/Tracked' : 'No tracking points',
          timelineEvents,
          `Selected range: ${activityStartDate} to ${activityEndDate}`,
        ],
        [
          'Performance Summary',
          tech.name ?? id,
          tech.status ?? '',
          tech.skills?.[0] ?? tech.specialization ?? '',
          totalTasks,
          completedTasks,
          openTasks,
          techTravel.length,
          '',
          timelineEvents,
          `${completedTasks} completed task(s), ${openTasks} open task(s)`,
        ],
        [
          'Activity Timeline',
          tech.name ?? id,
          tech.status ?? '',
          tech.skills?.[0] ?? tech.specialization ?? '',
          totalTasks,
          completedTasks,
          openTasks,
          techTravel.length,
          '',
          timelineEvents,
          `${timelineEvents} timeline event(s) from tasks, work logs, and travel history`,
        ],
      ]
    })

  const handleExportTechnicianActivitySection = (section: TechnicianActivityExportSection) => {
    const dateSuffix = new Date().toISOString().split('T')[0]

    if (section === "taskWorkLogs") {
      downloadCSV(
        ['Technician', 'Timestamp', 'Task', 'Status', 'Priority', 'Process / Source', 'Work Log Details'],
        buildTaskWorkLogExportRows(),
        `task_history_work_logs_${dateSuffix}.csv`,
      )
      return
    }

    if (section === "travelLocation") {
      downloadCSV(
        ['Technician', 'Technician ID', 'Timestamp', 'Latitude', 'Longitude', 'Point Sequence', 'Map Details'],
        buildTravelLocationExportRows(),
        `travel_history_location_map_${dateSuffix}.csv`,
      )
      return
    }

    downloadCSV(
      ['Section', 'Technician', 'Status', 'Specialization', 'Assigned Tasks', 'Completed Tasks', 'Open Tasks', 'Travel Points', 'Attendance', 'Timeline Events', 'Details'],
      buildAttendancePerformanceExportRows(),
      `attendance_performance_activity_timeline_${dateSuffix}.csv`,
    )
  }

  const handleExportCSV = (type: 'orders' | 'tasks' | 'technicians' | 'technicianActivity') => {
    let dataToExport = []
    let headers = []

    if (type === 'orders') {
      headers = ['ID', 'External ID', 'Source', 'Status', 'Priority', 'Customer ID', 'Created At', 'Total Tasks', 'Completed Tasks']
      dataToExport = orders.map(o => [
        o.id, o.external_id, o.source, o.status, o.priority, o.customer_id, o.created_at, o.total_tasks, o.completed_tasks
      ])
    } else if (type === 'tasks') {
      headers = ['ID', 'Name', 'Status', 'Process definition', 'Scheduled Start', 'Assigned Tech', 'Technician Name']
      dataToExport = tasks.map(t => [
        t.id, t.name, t.status, t.process_definition_key, t.scheduled_start, t.assigned_technician_id, t.technician_name
      ])
    } else if (type === 'technicians') {
      headers = ['ID', 'Name', 'Specialization', 'Status', 'Shift', 'Phone', 'Location', 'Total Assigned Tasks', 'Completed Tasks']
      dataToExport = technicianWorkload.map(t => [
        t.id, t.name, t.skills?.[0] || 'Gen', t.status, t.shift, t.phone, t.location, t.totalAssigned, t.completedTasks
      ])
    } else {
      headers = ['Section', 'Technician', 'Timestamp', 'Task', 'Status', 'Latitude', 'Longitude', 'Details']
      const taskRows = activityTasks.length > 0
        ? activityTasks.map((task) => {
          const taskRecord = task as Record<string, unknown>
          const assigneeKey = taskAssigneeKey(taskRecord)
          const tech = selectedActivityTechById.get(assigneeKey)
          return [
            'Task History',
            tech?.name ?? taskRecord.technician_name ?? taskRecord.assigned_technician_name ?? 'Unassigned',
            getTaskEventDate(taskRecord)?.toISOString() ?? '',
            taskRecord.name ?? taskRecord.title ?? taskRecord.id ?? '',
            taskRecord.status ?? '',
            '',
            '',
            `Priority: ${taskRecord.priority ?? ''}; Work logs: task status and assignment events`,
          ]
        })
        : sampleWorkLogRows.map((row) => [
          'Sample Work Logs',
          row.technician,
          row.date.toISOString(),
          row.task,
          row.status,
          '',
          '',
          row.source,
        ])
      const travelRows = Object.entries(travelHistoryByTechnician).flatMap(([technicianId, points]) => {
        const tech = selectedActivityTechById.get(technicianId.toLowerCase())
        return points.map((point) => [
          'Travel History / Location Map',
          tech?.name ?? technicianId,
          point.timestamp,
          '',
          '',
          point.latitude,
          point.longitude,
          'GPS location point',
        ])
      })
      const summaryRows = selectedActivityTechnicians.flatMap((tech) => {
        const id = vendorTechnicianId(tech)
        const techTasks = activityTasks.filter((task) => taskMatchesTechnician(task as Record<string, unknown>, tech))
        const workloadRow = technicianWorkload.find((row) => vendorTechnicianId(row).toLowerCase() === id.toLowerCase())
        const totalTasks = techTasks.length || Number(workloadRow?.totalAssigned ?? 0)
        const completedTasks = techTasks.length
          ? techTasks.filter((task) => normStatus((task as Record<string, unknown>).status) === 'completed').length
          : Number(workloadRow?.completedTasks ?? 0)
        const techTravel = travelHistoryByTechnician[vendorTechnicianId(tech)] ?? []
        return [
          ['Attendance', tech.name ?? vendorTechnicianId(tech), '', '', tech.status ?? '', '', '', `${techTravel.length > 0 ? 'Present/Tracked' : 'No tracking points'} in selected period`],
          ['Performance Summary', tech.name ?? vendorTechnicianId(tech), '', '', tech.status ?? '', '', '', `${totalTasks} tasks, ${completedTasks} completed`],
          ['Activity Timeline', tech.name ?? vendorTechnicianId(tech), '', '', tech.status ?? '', '', '', `${techTasks.length + techTravel.length} timeline event(s)`],
        ]
      })
      dataToExport = [...taskRows, ...travelRows, ...summaryRows]
    }

    const csvContent = [
      headers.join(','),
      ...dataToExport.map(row => row.map(csvValue).join(','))
    ].join('\n')

    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' })
    const link = document.createElement("a")
    const url = URL.createObjectURL(blob)
    link.setAttribute("href", url)
    link.setAttribute("download", `${type}_report_${new Date().toISOString().split('T')[0]}.csv`)
    link.style.visibility = 'hidden'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
  }

  if (loading) {
    return (
      <ProtectedRoute>
        <AppShell title="Reports & Analytics" subtitle="Comprehensive insights and analytics">
          <div className="flex flex-col items-center justify-center p-12 h-64 text-muted-foreground">
            <RefreshCw className="h-10 w-10 animate-spin text-primary mb-4" />
            <p>Gathering analytics data from systems...</p>
          </div>
        </AppShell>
      </ProtectedRoute>
    )
  }

  return (
    <ProtectedRoute>
      <AppShell title="Reports & Analytics" subtitle="Comprehensive insights and analytics">
        <div className="max-w-7xl mx-auto space-y-6 pb-12 animate-fade-in">

          <div className="flex justify-between items-center mb-6">
            <div>
              <h1 className="text-2xl font-semibold">Activity Reports</h1>
              <p className="text-gray-600 text-sm">System performance metrics and reporting endpoints</p>
            </div>
            <Button variant="outline" onClick={fetchData} className="gap-2">
              <RefreshCw className="h-4 w-4" /> Refresh Data
            </Button>
          </div>

          {loadError && (
            <Alert variant="destructive">
              <AlertTriangle className="h-4 w-4" />
              <AlertTitle>Could not load analytics</AlertTitle>
              <AlertDescription>
                {loadError} Ensure WFMBackend (8080) is running and PostgreSQL is seeded.
              </AlertDescription>
            </Alert>
          )}

          {partialErrors && partialErrors.length > 0 && !loadError && (
            <Alert className="border-amber-200 bg-amber-50 text-amber-900">
              <AlertTriangle className="h-4 w-4 text-amber-700" />
              <AlertTitle>Partial data</AlertTitle>
              <AlertDescription>
                <ul className="list-disc pl-4 mt-1 space-y-1">
                  {partialErrors.map((e, i) => (
                    <li key={i} className="text-sm">{e}</li>
                  ))}
                </ul>
              </AlertDescription>
            </Alert>
          )}

          <div className="grid grid-cols-1 md:grid-cols-4 gap-4 mb-6">
            <Card className="bg-primary/5 border-primary/20">
              <CardContent className="p-4 flex items-center gap-4">
                <div className="p-3 bg-primary/20 rounded-lg"><Activity className="h-6 w-6 text-primary" /></div>
                <div>
                  <h3 className="text-sm font-medium text-gray-600">Total System Orders</h3>
                  <p className="text-2xl font-bold">{orders.length}</p>
                </div>
              </CardContent>
            </Card>
            <Card className="bg-green-50 border-green-200">
              <CardContent className="p-4 flex items-center gap-4">
                <div className="p-3 bg-green-200 rounded-lg"><CheckCircle2 className="h-6 w-6 text-green-700" /></div>
                <div>
                  <h3 className="text-sm font-medium text-gray-600">Completed Ords</h3>
                  <p className="text-2xl font-bold text-green-700">{completedOrders}</p>
                </div>
              </CardContent>
            </Card>
            <Card className="bg-orange-50 border-orange-200">
              <CardContent className="p-4 flex items-center gap-4">
                <div className="p-3 bg-orange-200 rounded-lg"><Clock className="h-6 w-6 text-orange-700" /></div>
                <div>
                  <h3 className="text-sm font-medium text-gray-600">Pending Tasks</h3>
                  <p className="text-2xl font-bold text-orange-700">{pendingTasks}</p>
                </div>
              </CardContent>
            </Card>
            <Card className="bg-blue-50 border-blue-200">
              <CardContent className="p-4 flex items-center gap-4">
                <div className="p-3 bg-blue-200 rounded-lg"><Users className="h-6 w-6 text-blue-700" /></div>
                <div>
                  <h3 className="text-sm font-medium text-gray-600">Total Personnel</h3>
                  <p className="text-2xl font-bold text-blue-700">{technicians.length}</p>
                </div>
              </CardContent>
            </Card>
          </div>

          <Tabs defaultValue="operations" className="w-full">
            <TabsList className="bg-muted w-full justify-start rounded-md h-auto p-1 mb-6">
              <TabsTrigger value="operations" className="px-6 py-2">Operations Summary</TabsTrigger>
              <TabsTrigger value="technicians" className="px-6 py-2">Technician Leaderboard</TabsTrigger>
              <TabsTrigger value="technicianActivity" className="px-6 py-2">Technician Activity Report</TabsTrigger>
              <TabsTrigger value="exports" className="px-6 py-2">Export Center</TabsTrigger>
            </TabsList>

            <TabsContent value="operations" className="space-y-6 animate-slide-up">
              <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                <Card>
                  <CardHeader>
                    <CardTitle className="text-lg flex items-center gap-2"><PieChart className="h-5 w-5" /> Order Priority Breakdown</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="space-y-4">
                      <div className="flex justify-between items-center bg-red-50 p-3 rounded-lg border border-red-100">
                        <span className="font-semibold text-red-800 text-sm">Urgent Priority</span>
                        <span className="font-bold text-red-900">{orderPriorityCounts.urgent} orders</span>
                      </div>
                      <div className="flex justify-between items-center bg-orange-50 p-3 rounded-lg border border-orange-100">
                        <span className="font-semibold text-orange-800 text-sm">High Priority</span>
                        <span className="font-bold text-orange-900">{orderPriorityCounts.high} orders</span>
                      </div>
                      <div className="flex justify-between items-center bg-yellow-50 p-3 rounded-lg border border-yellow-100">
                        <span className="font-semibold text-yellow-800 text-sm">Medium Priority</span>
                        <span className="font-bold text-yellow-900">{orderPriorityCounts.medium} orders</span>
                      </div>
                      <div className="flex justify-between items-center bg-gray-50 p-3 rounded-lg border border-gray-100">
                        <span className="font-semibold text-gray-800 text-sm">Low Priority</span>
                        <span className="font-bold text-gray-900">{orderPriorityCounts.low} orders</span>
                      </div>
                    </div>
                  </CardContent>
                </Card>

                <Card>
                  <CardHeader>
                    <CardTitle className="text-lg flex items-center gap-2"><BarChart3 className="h-5 w-5" /> Task Completion Rate</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="flex flex-col items-center justify-center p-6 h-full space-y-4">
                      <div className="w-full bg-gray-200 rounded-full h-4 overflow-hidden shadow-inner">
                        <div
                          className="bg-primary h-4 rounded-full transition-all duration-1000"
                          style={{ width: `${tasks.length > 0 ? (completedTasks / tasks.length) * 100 : 0}%` }}
                        />
                      </div>
                      <div className="flex justify-between w-full text-sm text-gray-600 font-medium mt-2">
                        <span>{completedTasks} Completed</span>
                        <span>{tasks.length} Total Tasks</span>
                      </div>
                      <div className="text-4xl font-extrabold text-primary py-4">
                        {tasks.length > 0 ? Math.round((completedTasks / tasks.length) * 100) : 0}%
                      </div>
                    </div>
                  </CardContent>
                </Card>
              </div>
            </TabsContent>

            <TabsContent value="technicians" className="animate-slide-up">
              <Card>
                <CardHeader>
                  <CardTitle className="text-lg">Technician Performance</CardTitle>
                  <CardDescription>
                    Breakdown of task completion grouped by field personnel
                  </CardDescription>
                </CardHeader>
                <CardContent>
                  <div className="border rounded-md overflow-hidden">
                    <Table>
                      <TableHeader className="bg-muted/50">
                        <TableRow>
                          <TableHead>Technician Name</TableHead>
                          <TableHead>Role/Skills</TableHead>
                          <TableHead>Status</TableHead>
                          <TableHead className="text-center">Total Assigned</TableHead>
                          <TableHead className="text-center">Completed</TableHead>
                          <TableHead className="text-center">Pending</TableHead>
                        </TableRow>
                      </TableHeader>
                      <TableBody>
                        {technicianWorkload.map((tech, idx) => (
                          <TableRow key={String(tech.id ?? tech._id ?? idx)}>
                            <TableCell className="font-medium">{tech.name}</TableCell>
                            <TableCell className="text-sm text-gray-600 truncate max-w-[150px]">{tech.skills?.join(', ') || 'N/A'}</TableCell>
                            <TableCell>{tech.status}</TableCell>
                            <TableCell className="text-center font-semibold text-gray-900">{tech.totalAssigned}</TableCell>
                            <TableCell className="text-center font-bold text-green-600">{tech.completedTasks}</TableCell>
                            <TableCell className="text-center font-bold text-orange-600">{tech.pendingTasks}</TableCell>
                          </TableRow>
                        ))}
                      </TableBody>
                    </Table>
                  </div>
                </CardContent>
              </Card>
            </TabsContent>

            <TabsContent value="technicianActivity" className="space-y-6 animate-slide-up">
              <Card>
                <CardHeader>
                  <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
                    <div>
                      <CardTitle className="text-lg">Technician Activity Report</CardTitle>
                      <CardDescription>
                        Custom report for travel history, task history, work logs, location map, attendance, performance, and activity timeline.
                      </CardDescription>
                    </div>
                    <Button
                      variant="outline"
                      className="gap-2"
                      onClick={() => handleExportCSV('technicianActivity')}
                    >
                      <Download className="h-4 w-4" /> Export Report
                    </Button>
                  </div>
                </CardHeader>
                <CardContent className="space-y-6">
                  <div className="grid grid-cols-1 gap-4 rounded-lg border bg-muted/20 p-4 md:grid-cols-3">
                    <div className="space-y-1.5">
                      <label className="text-xs font-semibold uppercase tracking-wide text-gray-600">Technician</label>
                      <div
                        className="relative"
                        onBlur={() => window.setTimeout(() => setTechnicianDropdownOpen(false), 120)}
                      >
                        <input
                          value={technicianSearch}
                          onFocus={() => {
                            setTechnicianDropdownOpen(true)
                            if (technicianSearch === "All technicians") setTechnicianSearch("")
                          }}
                          onChange={(event) => {
                            setTechnicianSearch(event.target.value)
                            setTechnicianDropdownOpen(true)
                          }}
                          placeholder="Search technician"
                          className="h-10 w-full rounded-md border border-gray-200 bg-white px-3 pr-9 text-sm outline-none transition-colors focus:border-primary"
                        />
                        <ChevronDown className="pointer-events-none absolute right-3 top-1/2 h-4 w-4 -translate-y-1/2 text-gray-500" />
                        {technicianDropdownOpen && (
                          <div className="absolute left-0 right-0 top-full z-50 mt-1 max-h-64 overflow-y-auto rounded-md border border-gray-200 bg-white py-1 shadow-lg">
                            <button
                              type="button"
                              onMouseDown={(event) => event.preventDefault()}
                              onClick={() => {
                                setActivityTechnicianId("all")
                                setTechnicianSearch("All technicians")
                                setTechnicianDropdownOpen(false)
                              }}
                              className={`w-full px-3 py-2 text-left text-sm hover:bg-orange-50 ${
                                activityTechnicianId === "all" ? "font-semibold text-orange-700" : "text-gray-800"
                              }`}
                            >
                              All technicians
                            </button>
                            {filteredTechnicianOptions.length === 0 ? (
                              <div className="px-3 py-2 text-sm text-gray-500">No technicians found</div>
                            ) : (
                              filteredTechnicianOptions.map((tech) => {
                                const id = vendorTechnicianId(tech)
                                return (
                                  <button
                                    key={id || String(tech.name)}
                                    type="button"
                                    onMouseDown={(event) => event.preventDefault()}
                                    onClick={() => {
                                      setActivityTechnicianId(id)
                                      setTechnicianSearch(String(tech.name || id))
                                      setTechnicianDropdownOpen(false)
                                    }}
                                    className={`w-full px-3 py-2 text-left text-sm hover:bg-orange-50 ${
                                      activityTechnicianId === id ? "font-semibold text-orange-700" : "text-gray-800"
                                    }`}
                                  >
                                    <span className="block truncate">{String(tech.name || id)}</span>
                                    <span className="block truncate text-xs text-gray-500">
                                      {String(tech.skills?.[0] ?? tech.specialization ?? tech.status ?? "Technician")}
                                    </span>
                                  </button>
                                )
                              })
                            )}
                          </div>
                        )}
                      </div>
                    </div>
                    <div className="space-y-1.5">
                      <label className="text-xs font-semibold uppercase tracking-wide text-gray-600">Start Date</label>
                      <input
                        type="date"
                        value={activityStartDate}
                        onChange={(event) => setActivityStartDate(event.target.value)}
                        className="h-10 w-full rounded-md border border-gray-200 bg-white px-3 text-sm outline-none focus:border-primary"
                      />
                    </div>
                    <div className="space-y-1.5">
                      <label className="text-xs font-semibold uppercase tracking-wide text-gray-600">End Date</label>
                      <input
                        type="date"
                        value={activityEndDate}
                        onChange={(event) => setActivityEndDate(event.target.value)}
                        className="h-10 w-full rounded-md border border-gray-200 bg-white px-3 text-sm outline-none focus:border-primary"
                      />
                    </div>
                  </div>

                  <div className="grid grid-cols-1 gap-4 md:grid-cols-4">
                    <Card className="border-blue-100 bg-blue-50">
                      <CardContent className="p-4">
                        <p className="text-xs font-semibold uppercase text-blue-700">Travel Points</p>
                        <p className="mt-1 text-2xl font-bold text-blue-900">
                          {travelHistoryLoading ? <RefreshCw className="h-5 w-5 animate-spin" /> : activityTravelPoints.length}
                        </p>
                      </CardContent>
                    </Card>
                    <Card className="border-green-100 bg-green-50">
                      <CardContent className="p-4">
                        <p className="text-xs font-semibold uppercase text-green-700">Completed Tasks</p>
                        <p className="mt-1 text-2xl font-bold text-green-900">{activityCompletedCount}</p>
                      </CardContent>
                    </Card>
                    <Card className="border-orange-100 bg-orange-50">
                      <CardContent className="p-4">
                        <p className="text-xs font-semibold uppercase text-orange-700">Open Tasks</p>
                        <p className="mt-1 text-2xl font-bold text-orange-900">{activityPendingCount}</p>
                      </CardContent>
                    </Card>
                    <Card className="border-slate-200 bg-slate-50">
                      <CardContent className="p-4">
                        <p className="text-xs font-semibold uppercase text-slate-600">Technicians</p>
                        <p className="mt-1 text-2xl font-bold text-slate-900">{selectedActivityTechnicians.length}</p>
                      </CardContent>
                    </Card>
                  </div>

                  <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
                    <Card>
                      <CardHeader>
                        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                          <div>
                            <CardTitle className="text-base">Task History and Work Logs</CardTitle>
                            <CardDescription>Includes completed tasks in the selected date range.</CardDescription>
                          </div>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            className="gap-2 sm:shrink-0"
                            onClick={() => handleExportTechnicianActivitySection("taskWorkLogs")}
                          >
                            <Download className="h-4 w-4" /> Export
                          </Button>
                        </div>
                      </CardHeader>
                      <CardContent>
                        <div className="max-h-[360px] overflow-auto rounded-md border">
                          <Table>
                            <TableHeader className="bg-muted/50">
                              <TableRow>
                                <TableHead>Technician</TableHead>
                                <TableHead>Task</TableHead>
                                <TableHead>Status</TableHead>
                                <TableHead>Date</TableHead>
                              </TableRow>
                            </TableHeader>
                            <TableBody>
                              {activityTasks.length === 0 && sampleWorkLogRows.length === 0 ? (
                                <TableRow>
                                  <TableCell colSpan={4} className="py-8 text-center text-gray-500">
                                    No task activity found for the selected filters.
                                  </TableCell>
                                </TableRow>
                              ) : activityTasks.length > 0 ? (
                                activityTasks.map((task, index) => {
                                  const taskRecord = task as Record<string, unknown>
                                  const tech = selectedActivityTechById.get(taskAssigneeKey(taskRecord))
                                  return (
                                    <TableRow key={String(taskRecord.id ?? taskRecord._id ?? index)}>
                                      <TableCell className="font-medium">{String(tech?.name ?? taskRecord.technician_name ?? taskRecord.assigned_technician_name ?? "Unassigned")}</TableCell>
                                      <TableCell>{String(taskRecord.name ?? taskRecord.title ?? taskRecord.id ?? "Task")}</TableCell>
                                      <TableCell>{String(taskRecord.status ?? "unknown")}</TableCell>
                                      <TableCell>{getTaskEventDate(taskRecord)?.toLocaleDateString() ?? "-"}</TableCell>
                                    </TableRow>
                                  )
                                })
                              ) : (
                                sampleWorkLogRows.map((row, index) => (
                                  <TableRow key={`sample-work-log-${index}`}>
                                    <TableCell className="font-medium">{row.technician}</TableCell>
                                    <TableCell>
                                      <div>{row.task}</div>
                                      <div className="text-xs text-gray-500">{row.source}</div>
                                    </TableCell>
                                    <TableCell>{row.status}</TableCell>
                                    <TableCell>{row.date.toLocaleDateString()}</TableCell>
                                  </TableRow>
                                ))
                              )}
                            </TableBody>
                          </Table>
                        </div>
                      </CardContent>
                    </Card>

                    <Card>
                      <CardHeader>
                        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                          <div>
                            <CardTitle className="text-base">Travel History and Location Map Data</CardTitle>
                            <CardDescription>GPS points available for map replay or location audit.</CardDescription>
                          </div>
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            className="gap-2 sm:shrink-0"
                            onClick={() => handleExportTechnicianActivitySection("travelLocation")}
                          >
                            <Download className="h-4 w-4" /> Export
                          </Button>
                        </div>
                      </CardHeader>
                      <CardContent>
                        <div className="max-h-[360px] overflow-auto rounded-md border">
                          <Table>
                            <TableHeader className="bg-muted/50">
                              <TableRow>
                                <TableHead>Technician</TableHead>
                                <TableHead>Timestamp</TableHead>
                                <TableHead>Latitude</TableHead>
                                <TableHead>Longitude</TableHead>
                              </TableRow>
                            </TableHeader>
                            <TableBody>
                              {travelHistoryLoading ? (
                                <TableRow>
                                  <TableCell colSpan={4} className="py-8 text-center text-gray-500">
                                    Loading travel history...
                                  </TableCell>
                                </TableRow>
                              ) : activityTravelPoints.length === 0 ? (
                                <TableRow>
                                  <TableCell colSpan={4} className="py-8 text-center text-gray-500">
                                    No travel history found for the selected filters.
                                  </TableCell>
                                </TableRow>
                              ) : (
                                Object.entries(travelHistoryByTechnician).flatMap(([technicianId, points]) => {
                                  const tech = selectedActivityTechById.get(technicianId.toLowerCase())
                                  return points.slice(0, 250).map((point, index) => (
                                    <TableRow key={`${technicianId}-${point.timestamp}-${index}`}>
                                      <TableCell className="font-medium">{String(tech?.name ?? technicianId)}</TableCell>
                                      <TableCell>{new Date(point.timestamp).toLocaleString()}</TableCell>
                                      <TableCell>{point.latitude}</TableCell>
                                      <TableCell>{point.longitude}</TableCell>
                                    </TableRow>
                                  ))
                                })
                              )}
                            </TableBody>
                          </Table>
                        </div>
                      </CardContent>
                    </Card>
                  </div>

                  <Card>
                    <CardHeader>
                      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                        <div>
                          <CardTitle className="text-base">Attendance, Performance Summary, and Activity Timeline</CardTitle>
                          <CardDescription>Generated from current technician status, task assignments, completed tasks, and GPS history.</CardDescription>
                        </div>
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          className="gap-2 sm:shrink-0"
                          onClick={() => handleExportTechnicianActivitySection("attendancePerformance")}
                        >
                          <Download className="h-4 w-4" /> Export
                        </Button>
                      </div>
                    </CardHeader>
                    <CardContent>
                      <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
                        {selectedActivityTechnicians.map((tech) => {
                          const id = vendorTechnicianId(tech)
                          const techTasks = activityTasks.filter((task) => taskMatchesTechnician(task as Record<string, unknown>, tech))
                          const workloadRow = technicianWorkload.find((row) => vendorTechnicianId(row).toLowerCase() === id.toLowerCase())
                          const techTravel = travelHistoryByTechnician[id] ?? []
                          const totalTasks = techTasks.length || Number(workloadRow?.totalAssigned ?? 0)
                          const completed = techTasks.length
                            ? techTasks.filter((task) => normStatus((task as Record<string, unknown>).status) === "completed").length
                            : Number(workloadRow?.completedTasks ?? 0)
                          return (
                            <div key={id || String(tech.name)} className="rounded-lg border bg-white p-4">
                              <div className="flex items-start justify-between gap-3">
                                <div>
                                  <h4 className="font-semibold text-gray-900">{tech.name || id}</h4>
                                  <p className="text-sm text-gray-500">{tech.skills?.[0] || tech.specialization || "Field Technician"}</p>
                                </div>
                                <span className="rounded-full bg-cyan-50 px-2 py-1 text-xs font-semibold text-cyan-700">
                                  {tech.status || "active"}
                                </span>
                              </div>
                              <div className="mt-4 grid grid-cols-3 gap-2 text-sm">
                                <div className="rounded bg-slate-50 p-2">
                                  <p className="text-xs text-gray-500">Attendance</p>
                                  <p className="font-semibold">{techTravel.length > 0 ? "Tracked" : "No GPS"}</p>
                                </div>
                                <div className="rounded bg-slate-50 p-2">
                                  <p className="text-xs text-gray-500">Tasks</p>
                                  <p className="font-semibold">{totalTasks}</p>
                                </div>
                                <div className="rounded bg-slate-50 p-2">
                                  <p className="text-xs text-gray-500">Done</p>
                                  <p className="font-semibold">{completed}</p>
                                </div>
                              </div>
                            </div>
                          )
                        })}
                      </div>

                      <div className="mt-6 max-h-[300px] overflow-auto rounded-md border">
                        <Table>
                          <TableHeader className="bg-muted/50">
                            <TableRow>
                              <TableHead>Time</TableHead>
                              <TableHead>Technician</TableHead>
                              <TableHead>Activity</TableHead>
                              <TableHead>Details</TableHead>
                            </TableRow>
                          </TableHeader>
                          <TableBody>
                            {activityTimeline.length === 0 ? (
                              <TableRow>
                                <TableCell colSpan={4} className="py-8 text-center text-gray-500">
                                  No timeline activity available for the selected filters.
                                </TableCell>
                              </TableRow>
                            ) : (
                              activityTimeline.slice(0, 300).map((event, index) => (
                                <TableRow key={`${event.timestamp}-${index}`}>
                                  <TableCell>{event.timestamp ? new Date(event.timestamp).toLocaleString() : "-"}</TableCell>
                                  <TableCell className="font-medium">{event.technician}</TableCell>
                                  <TableCell>{event.activity}</TableCell>
                                  <TableCell>{event.detail}</TableCell>
                                </TableRow>
                              ))
                            )}
                          </TableBody>
                        </Table>
                      </div>
                    </CardContent>
                  </Card>
                </CardContent>
              </Card>
            </TabsContent>

            <TabsContent value="exports" className="animate-slide-up">
              <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
                <Card className="hover:border-primary transition-colors cursor-pointer group" onClick={() => handleExportCSV('orders')}>
                  <CardContent className="p-8 flex flex-col items-center justify-center text-center space-y-4">
                    <div className="h-16 w-16 bg-blue-50 rounded-full flex items-center justify-center group-hover:bg-blue-100 transition-colors">
                      <Database className="h-8 w-8 text-blue-600" />
                    </div>
                    <h3 className="text-lg font-semibold">Orders Source Data</h3>
                    <p className="text-sm text-gray-500">Export all raw order parameters in CSV format.</p>
                    <Button variant="outline" className="w-full mt-2 gap-2"><Download className="h-4 w-4" /> Download</Button>
                  </CardContent>
                </Card>

                <Card className="hover:border-primary transition-colors cursor-pointer group" onClick={() => handleExportCSV('tasks')}>
                  <CardContent className="p-8 flex flex-col items-center justify-center text-center space-y-4">
                    <div className="h-16 w-16 bg-orange-50 rounded-full flex items-center justify-center group-hover:bg-orange-100 transition-colors">
                      <FileText className="h-8 w-8 text-orange-600" />
                    </div>
                    <h3 className="text-lg font-semibold">Tasks Pipeline Data</h3>
                    <p className="text-sm text-gray-500">Export granular step records and scheduling events.</p>
                    <Button variant="outline" className="w-full mt-2 gap-2"><Download className="h-4 w-4" /> Download</Button>
                  </CardContent>
                </Card>

                <Card className="hover:border-primary transition-colors cursor-pointer group" onClick={() => handleExportCSV('technicians')}>
                  <CardContent className="p-8 flex flex-col items-center justify-center text-center space-y-4">
                    <div className="h-16 w-16 bg-green-50 rounded-full flex items-center justify-center group-hover:bg-green-100 transition-colors">
                      <Users className="h-8 w-8 text-green-600" />
                    </div>
                    <h3 className="text-lg font-semibold">Personnel Productivity</h3>
                    <p className="text-sm text-gray-500">Export technician workload statistics and status.</p>
                    <Button variant="outline" className="w-full mt-2 gap-2"><Download className="h-4 w-4" /> Download</Button>
                  </CardContent>
                </Card>
              </div>
            </TabsContent>
          </Tabs>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
