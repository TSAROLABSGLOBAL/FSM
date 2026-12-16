"use client"

import { useState, useEffect, useCallback, useMemo } from "react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Textarea } from "@/components/ui/textarea"
import { Label } from "@/components/ui/label"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import {
  Calendar as CalendarIcon,
  Search,
  ChevronLeft,
  ChevronRight,
  RefreshCw,
  Loader2,
} from "lucide-react"
import { useToast } from "@/hooks/use-toast"
import { useAuth } from "../contexts/auth-context"
import { vendorService } from "@/lib/vendor-service"
import { schedulerService } from "@/lib/scheduler-service"
import { processService } from "@/lib/process-service"
import { schedulingService } from "@/lib/scheduling-service"
import {
  format, addDays, subDays, addWeeks, subWeeks,
  addMonths, subMonths, startOfWeek, endOfWeek,
  startOfMonth, endOfMonth, eachDayOfInterval,
  isSameDay, isSameMonth
} from 'date-fns'

interface Technician {
  id: string
  name: string
  specialization: string
  avatar: string
}

interface ScheduledTask {
  id: string
  jobNumber: string
  start: Date
  end: Date
  startTime: string
  endTime: string
  technicianId: string
  status: "in-progress" | "completed" | "newly-assigned" | "assigned" | "pending" | string
  title: string
  source: "process" | "scheduling"
  appointmentId?: string
  appointmentState?: string
  schedulingWindow?: { start: string; end: string }
  durationMinutes?: number
  cancellationReason?: string
  cancelledAt?: string
  cancelledBy?: string
  serviceLocationAddress?: string
}

export default function TasksCalendar() {
  useAuth()
  const { toast } = useToast()
  const [searchTerm, setSearchTerm] = useState("")
  const [statusFilter, setStatusFilter] = useState("show-all")
  const [currentDate, setCurrentDate] = useState(new Date()) // Today
  const [loading, setLoading] = useState(true)
  const [technicians, setTechnicians] = useState<Technician[]>([])
  const [scheduledTasks, setScheduledTasks] = useState<ScheduledTask[]>([])

  const [selectedTechIds, setSelectedTechIds] = useState<string[]>([])
  const [viewMode, setViewMode] = useState<"day" | "week" | "month">("month")
  const [appointmentCalendarFilter, setAppointmentCalendarFilter] = useState<
    "active" | "cancelled" | "both"
  >("active")

  const [dialogTask, setDialogTask] = useState<ScheduledTask | null>(null)
  const [cancelReason, setCancelReason] = useState("")
  const [rescheduleStart, setRescheduleStart] = useState("")
  const [rescheduleDuration, setRescheduleDuration] = useState("60")
  const [rescheduleTechId, setRescheduleTechId] = useState("")
  const [actionLoading, setActionLoading] = useState(false)

  const fetchData = useCallback(async () => {
    try {
      setLoading(true)
      // fetch technicians, process tasks, and scheduling data in parallel
      const statesParam: ("SCHEDULED" | "CANCELLED")[] =
        appointmentCalendarFilter === "active"
          ? ["SCHEDULED"]
          : appointmentCalendarFilter === "cancelled"
            ? ["CANCELLED"]
            : ["SCHEDULED", "CANCELLED"]

      const [vendors, processTasks, schedulingData] = await Promise.all([
        vendorService.getVendors({ limit: 100 }),
        processService.getTasks({ limit: 500 }),
        Promise.all([
          schedulingService.listAppointmentsForCalendar({ states: statesParam, limit: 500 }).catch(() => []),
          schedulingService.listTechnicians().catch(() => []),
        ]),
      ]).catch(err => {
        console.error("Error fetching data", err);
        return [[], [], [[], []]] as [any[], any[], [any[], any[]]];
      })
      const [scheduledAppointments, schedulingTechnicians] = schedulingData || [[], []]

      // Extract technicians from all vendors
      let allTechs: Technician[] = []
      if (vendors && vendors.length > 0) {
        for (const vendor of vendors) {
          try {
            const users = await vendorService.getVendorUsers(vendor.id)
            const techs = users.filter(u => u.role === 'user').map(u => ({
              id: u.id,
              name: u.name,
              specialization: u.skills?.[0] || 'General',
              avatar: u.name ? u.name.split(' ').map((n: string) => n[0]).join('').substring(0, 2).toUpperCase() : 'U'
            }))
            allTechs = [...allTechs, ...techs]
          } catch (e) {
            console.warn(`Failed to fetch users for vendor ${vendor.id}`, e)
          }
        }
      }

      // Merge and deduplicate technicians (vendor + direct + scheduling)
      const techMap = new Map<string, Technician>();
      allTechs.forEach(t => techMap.set(t.id, t));
      try {
        const directTechs = await vendorService.getAllTechnicians();
        const mappedTechs = directTechs.map((u: any) => ({
          id: u.id || u._id,
          name: u.name || 'Unknown',
          specialization: u.skills?.[0] || 'General Maintenance',
          avatar: (u.name || 'UN').substring(0, 2).toUpperCase()
        }));
        mappedTechs.forEach((t: any) => techMap.set(t.id, t));
      } catch (e) { }
      (schedulingTechnicians || []).forEach((t: { id: string; name: string; skills?: string[] }) => {
        if (!t?.id) return;
        techMap.set(t.id, {
          id: t.id,
          name: t.name || 'Unknown',
          specialization: t.skills?.[0] || 'Appointment',
          avatar: (t.name || 'UN').substring(0, 2).toUpperCase(),
        });
      });
      allTechs = Array.from(techMap.values());

      const mappedTasks: ScheduledTask[] = (processTasks || []).map((job: any) => {
        const start = job.scheduled_start ? new Date(job.scheduled_start) : (job.created_at ? new Date(job.created_at) : new Date());
        const duration = job.estimated_duration ? Number(job.estimated_duration) : 60;
        const end = job.scheduled_end ? new Date(job.scheduled_end) : new Date(start.getTime() + duration * 60000);

        let statusFixed = job.status === 'completed' ? 'completed' : job.status === 'in_progress' ? 'in-progress' : job.status === 'assigned' ? 'assigned' : 'newly-assigned'

        return {
          id: job.id,
          jobNumber: job.name || job.id.substring(0, 8),
          start,
          end,
          startTime: `${start.getHours()}:${start.getMinutes().toString().padStart(2, '0')}`,
          endTime: `${end.getHours()}:${end.getMinutes().toString().padStart(2, '0')}`,
          technicianId: job.assigned_technician_id || job.assigned_lead_id || "",
          status: statusFixed,
          title: job.description || job.type || "Field Service Task",
          source: "process" as const,
        }
      }).filter((t: ScheduledTask) => t.technicianId) // Only show assigned tasks

      // Add scheduled appointments (from Scheduling) so they show on calendar
      const appointmentTasks: ScheduledTask[] = (scheduledAppointments || [])
        .filter((a: any) => a.assignedTechnicianId && a.window?.start)
        .map((a: any) => {
          const start = new Date(a.window.start);
          const duration = a.durationMinutes || 60;
          const end = new Date(start.getTime() + duration * 60000);
          const st = String(a.state || "").toUpperCase();
          return {
            id: `appt-${a.id}`,
            jobNumber: `Appt ${(a.id || "").slice(-6)}`,
            start,
            end,
            startTime: `${start.getHours()}:${start.getMinutes().toString().padStart(2, "0")}`,
            endTime: `${end.getHours()}:${end.getMinutes().toString().padStart(2, "0")}`,
            technicianId: a.assignedTechnicianId,
            status: st === "CANCELLED" ? ("completed" as const) : ("assigned" as const),
            title:
              st === "CANCELLED"
                ? "Appointment (cancelled)"
                : "Appointment",
            source: "scheduling" as const,
            appointmentId: a.id,
            appointmentState: st,
            schedulingWindow: { start: a.window.start, end: a.window.end },
            durationMinutes: duration,
            cancellationReason: a.cancellationReason,
            cancelledAt: a.cancelledAt,
            cancelledBy: a.cancelledBy,
            serviceLocationAddress: a.serviceLocation?.address,
          };
        });
      const allTasks = [...mappedTasks, ...appointmentTasks];

      setTechnicians(allTechs)
      setScheduledTasks(allTasks)

    } catch (error) {
      console.error("Failed to fetch calendar data:", error)
    } finally {
      setLoading(false)
    }
  }, [appointmentCalendarFilter])

  useEffect(() => {
    fetchData()
  }, [fetchData])

  useEffect(() => {
    if (!dialogTask || dialogTask.source !== "scheduling" || !dialogTask.appointmentId) return
    setCancelReason("")
    setRescheduleStart(format(dialogTask.start, "yyyy-MM-dd'T'HH:mm"))
    setRescheduleDuration(String(dialogTask.durationMinutes || 60))
    setRescheduleTechId(String(dialogTask.technicianId))
  }, [dialogTask])

  const timeSlots = ["6 AM", "7 AM", "8 AM", "9 AM", "10 AM", "11 AM", "12 PM", "1 PM", "2 PM", "3 PM", "4 PM", "5 PM"]

  const getTaskStyle = (status: string) => {
    switch (status) {
      case "in-progress":
        return "bg-orange-300 text-orange-800 border-orange-400"
      case "completed":
        return "bg-gray-300 text-gray-700 border-gray-400"
      case "newly-assigned":
      case "assigned":
        return "bg-orange-200 text-orange-700 border-orange-300"
      default:
        return "bg-orange-200 text-orange-800 border-orange-400"
    }
  }

  const getTaskBlockClass = (task: ScheduledTask) => {
    if (task.source === "scheduling" && task.appointmentState === "CANCELLED") {
      return "bg-gray-100 text-gray-600 border-gray-400 border-dashed line-through decoration-gray-500/80"
    }
    return getTaskStyle(task.status)
  }

  const onTaskBlockClick = (task: ScheduledTask) => {
    if (task.source === "process") {
      toast({
        title: "Process task",
        description: "This task comes from the process engine. Edit it in Work Orders.",
      })
      return
    }
    setDialogTask(task)
  }

  const handleConfirmCancel = async () => {
    if (!dialogTask?.appointmentId || !cancelReason.trim()) {
      toast({
        title: "Reason required",
        description: "Enter a cancellation reason.",
        variant: "destructive",
      })
      return
    }
    setActionLoading(true)
    try {
      await schedulingService.cancelAppointment(dialogTask.appointmentId, {
        cancellationReason: cancelReason.trim(),
      })
      toast({ title: "Appointment cancelled", description: "The calendar has been updated." })
      setDialogTask(null)
      await fetchData()
    } catch (e) {
      toast({
        title: "Cancel failed",
        description: e instanceof Error ? e.message : "Unknown error",
        variant: "destructive",
      })
    } finally {
      setActionLoading(false)
    }
  }

  const getFriendlyErrorMessage = (err: unknown): string => {
    const fallback = "Request failed. Please try again."
    if (!(err instanceof Error)) return fallback
    const raw = (err.message || "").trim()
    if (!raw) return fallback

    const jsonTailMatch = raw.match(/ - (\{.*\})$/)
    if (jsonTailMatch?.[1]) {
      try {
        const parsed = JSON.parse(jsonTailMatch[1]) as { detail?: string }
        const detail = parsed?.detail?.trim()
        if (detail) return detail
      } catch {
        // Keep raw message when payload is not valid JSON
      }
    }

    if (
      /already assigned|duplicate|could not remove existing calendar entry/i.test(raw)
    ) {
      return "This scheduling change conflicts with an existing appointment for the selected technician/time. Pick a different technician or time slot, then save."
    }
    return raw
  }

  const isSchedulingConflictError = (err: unknown): boolean => {
    if (!(err instanceof Error)) return false
    const raw = (err.message || "").trim()
    if (!raw) return false
    return /already assigned|duplicate|could not remove existing calendar entry|not available|conflict/i.test(raw)
  }

  const handleReschedule = async () => {
    if (!dialogTask?.appointmentId || !dialogTask.schedulingWindow) return
    const dm = Math.max(15, parseInt(rescheduleDuration, 10) || 60)
    const newStart = new Date(rescheduleStart)
    if (Number.isNaN(newStart.getTime())) {
      toast({ title: "Invalid time", description: "Choose a valid start time.", variant: "destructive" })
      return
    }
    const spanMs =
      new Date(dialogTask.schedulingWindow.end).getTime() -
      new Date(dialogTask.schedulingWindow.start).getTime()
    const minEnd = newStart.getTime() + dm * 60000 + 30 * 60000 * 2
    const endMs = Math.max(newStart.getTime() + spanMs, minEnd)
    const newWindow = {
      start: newStart.toISOString(),
      end: new Date(endMs).toISOString(),
    }
    setActionLoading(true)
    try {
      await schedulingService.updateAppointment(dialogTask.appointmentId, {
        window: newWindow,
        durationMinutes: dm,
        assignedTechnicianId: rescheduleTechId || undefined,
      })
      toast({ title: "Appointment updated", description: "The schedule has been refreshed." })
      setDialogTask(null)
      await fetchData()
    } catch (e) {
      toast({
        title: "Update failed",
        description: getFriendlyErrorMessage(e),
        variant: isSchedulingConflictError(e) ? "warning" : "destructive",
      })
    } finally {
      setActionLoading(false)
    }
  }

  const getTaskPosition = (task: ScheduledTask) => {
    const hours = task.start.getHours();
    const minutes = task.start.getMinutes();

    const endHours = task.end.getHours();
    const endMinutes = task.end.getMinutes();

    const startFloat = hours + (minutes / 60);
    let endFloat = endHours + (endMinutes / 60);

    // Minimum task width
    if (endFloat - startFloat < 0.5) endFloat = startFloat + 0.5;

    const calendarStart = 6
    const calendarDuration = 12

    if (endFloat <= calendarStart || startFloat >= calendarStart + calendarDuration) return { display: 'none' }

    const effectiveStart = Math.max(startFloat, calendarStart)
    const effectiveEnd = Math.min(endFloat, calendarStart + calendarDuration)
    const duration = effectiveEnd - effectiveStart

    const leftPercent = ((effectiveStart - calendarStart) / calendarDuration) * 100
    const widthPercent = (duration / calendarDuration) * 100

    if (widthPercent <= 0) return { display: 'none' }

    return { left: `${leftPercent}%`, width: `${widthPercent}%` }
  }

  const navigateDate = (direction: "prev" | "next") => {
    if (viewMode === 'day') {
      setCurrentDate(direction === 'next' ? addDays(currentDate, 1) : subDays(currentDate, 1))
    } else if (viewMode === 'week') {
      setCurrentDate(direction === 'next' ? addWeeks(currentDate, 1) : subWeeks(currentDate, 1))
    } else {
      setCurrentDate(direction === 'next' ? addMonths(currentDate, 1) : subMonths(currentDate, 1))
    }
  }

  const getHeaderDateLabel = () => {
    if (viewMode === 'day') {
      return format(currentDate, "E, MMMM d, yyyy");
    } else if (viewMode === 'week') {
      const start = startOfWeek(currentDate);
      const end = endOfWeek(currentDate);
      return `${format(start, "MMM d")} - ${format(end, "MMM d, yyyy")}`;
    } else {
      return format(currentDate, "MMMM yyyy");
    }
  }

  const toggleTech = (techId: string, isMulti: boolean) => {
    if (isMulti) {
      if (selectedTechIds.includes(techId)) {
        setSelectedTechIds(selectedTechIds.filter(id => id !== techId))
      } else {
        setSelectedTechIds([...selectedTechIds, techId])
      }
    } else {
      setSelectedTechIds([techId])
    }
  }

  const filteredTasks = scheduledTasks.filter((task) => {
    if (statusFilter !== "show-all" && task.status !== statusFilter) {
      return false
    }
    if (selectedTechIds.length > 0 && !selectedTechIds.includes(task.technicianId)) {
      return false;
    }
    return true
  })

  // Filter techs by search term
  const filteredTechnicians = technicians.filter(
    (tech) =>
      tech.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
      tech.specialization.toLowerCase().includes(searchTerm.toLowerCase()),
  )

  const getTechName = (id: string) =>
    technicians.find((t) => String(t.id) === String(id))?.name || id

  /** Same people as the left sidebar; ensures appointment assignedTechnicianId matches every SelectItem. */
  const rescheduleTechnicianOptions = useMemo(() => {
    const list = technicians.map((t) => ({ id: String(t.id), name: t.name }))
    const currentId = rescheduleTechId ? String(rescheduleTechId) : ""
    if (currentId && !list.some((o) => o.id === currentId)) {
      const name =
        technicians.find((t) => String(t.id) === currentId)?.name || currentId
      list.push({ id: currentId, name })
    }
    return list
  }, [technicians, rescheduleTechId])

  if (loading && technicians.length === 0) {
    return (
      <div className="flex h-96 items-center justify-center">
        <Loader2 className="h-8 w-8 animate-spin text-gray-400" />
      </div>
    )
  }

  return (
    <div className="p-0 md:p-2 lg:p-4">
      {/* Calendar Content */}
      <div>
        <div className="mb-6 flex justify-between items-end flex-wrap gap-4">
          <div>
            <h2 className="text-xl font-semibold text-gray-900 mb-2">Tasks Calendar</h2>
            <p className="text-gray-600">View all scheduled tasks and assignments</p>
          </div>
          <div className="flex items-center gap-4">
            <div className="flex border rounded-md">
              <Button
                variant={viewMode === "day" ? "secondary" : "ghost"}
                size="sm"
                className="rounded-none rounded-l-md px-4"
                onClick={() => setViewMode("day")}
              >
                Day
              </Button>
              <Button
                variant={viewMode === "week" ? "secondary" : "ghost"}
                size="sm"
                className="rounded-none px-4 border-l border-r"
                onClick={() => setViewMode("week")}
              >
                Week
              </Button>
              <Button
                variant={viewMode === "month" ? "secondary" : "ghost"}
                size="sm"
                className="rounded-none rounded-r-md px-4"
                onClick={() => setViewMode("month")}
              >
                Month
              </Button>
            </div>
            <div className="flex items-center gap-2">
              <Label htmlFor="appt-filter" className="text-xs text-muted-foreground whitespace-nowrap">
                Scheduling
              </Label>
              <Select
                value={appointmentCalendarFilter}
                onValueChange={(v) =>
                  setAppointmentCalendarFilter(v as "active" | "cancelled" | "both")
                }
              >
                <SelectTrigger id="appt-filter" size="sm" className="h-8 w-[200px]">
                  <SelectValue placeholder="Appointments" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="active">Active</SelectItem>
                  <SelectItem value="cancelled">Cancelled</SelectItem>
                  <SelectItem value="both">Active + Cancelled</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <Button variant="outline" size="sm" onClick={fetchData}>
              <RefreshCw className={`w-4 h-4 mr-2 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </Button>
          </div>
        </div>

        <div className="flex flex-col lg:flex-row gap-6">
          {/* Left Panel - Technicians */}
          <div className="w-full lg:w-80 bg-white rounded-lg border border-gray-200 animate-fade-in hover:shadow-lg transition-all duration-300 flex flex-col max-h-[800px]">
            <div className="p-4 border-b border-gray-200 bg-gray-50/50 rounded-t-lg">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 w-4 h-4" />
                <Input
                  placeholder="Search technicians..."
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  className="pl-10 bg-white border-gray-300 focus:border-orange-500 focus:ring-orange-500"
                />
              </div>
              <p className="text-[11px] text-muted-foreground mt-3 text-center">
                Click a technician, or <kbd className="bg-gray-200 px-1 py-0.5 rounded text-black text-[10px] mx-0.5 font-mono">Ctrl</kbd> + click for multiple.
              </p>
            </div>
            <div className="p-2 space-y-1 overflow-y-auto flex-1 max-h-[500px]">
              {filteredTechnicians.length === 0 ? (
                <div className="text-center text-gray-500 py-8 text-sm">No technicians found</div>
              ) : (
                filteredTechnicians.map((tech) => {
                  const isSelected = selectedTechIds.includes(tech.id);
                  return (
                    <div
                      key={tech.id}
                      onClick={(e) => toggleTech(tech.id, e.ctrlKey || e.metaKey)}
                      className={`flex items-center gap-3 p-2 rounded-lg cursor-pointer transition-colors border ${isSelected ? 'bg-orange-50 border-orange-200 shadow-sm' : 'border-transparent hover:bg-gray-50'}`}
                    >
                      <div className={`w-10 h-10 rounded-full flex items-center justify-center text-white font-bold shrink-0 shadow-sm transition-colors ${isSelected ? 'bg-gradient-to-br from-orange-400 to-orange-600' : 'bg-gray-300 text-gray-600'}`}>
                        <span className="text-sm">{tech.avatar}</span>
                      </div>
                      <div className="overflow-hidden flex-1">
                        <p className={`font-medium text-sm truncate ${isSelected ? 'text-orange-900' : 'text-gray-900'}`}>{tech.name}</p>
                        <p className={`text-xs truncate ${isSelected ? 'text-orange-700/80' : 'text-gray-500'}`}>{tech.specialization}</p>
                      </div>
                    </div>
                  )
                })
              )}
            </div>
          </div>

          {/* Right Panel - Calendar */}
          <div className="flex-1 bg-white rounded-lg border border-gray-200 animate-fade-in-delay-100 shadow-sm overflow-hidden flex flex-col">
            {/* Date Navigation */}
            <div className="flex items-center justify-center gap-4 p-4 border-b border-gray-200 bg-gray-50/50">
              <Button
                variant="outline"
                size="icon"
                onClick={() => navigateDate("prev")}
                className="h-8 w-8 rounded-full hover:bg-orange-50 hover:text-orange-600"
              >
                <ChevronLeft className="w-4 h-4" />
              </Button>
              <div className="bg-white border text-gray-900 px-6 py-2 rounded-full font-semibold shadow-sm min-w-[200px] text-center">
                {getHeaderDateLabel()}
              </div>
              <Button
                variant="outline"
                size="icon"
                onClick={() => navigateDate("next")}
                className="h-8 w-8 rounded-full hover:bg-orange-50 hover:text-orange-600"
              >
                <ChevronRight className="w-4 h-4" />
              </Button>
            </div>

            {/* Scrollable View Area */}
            <div className="flex-1 overflow-auto bg-white relative min-h-[500px]">
              {selectedTechIds.length === 0 ? (
                <div className="absolute inset-0 flex flex-col items-center justify-center text-gray-400 bg-gray-50">
                  <CalendarIcon className="h-16 w-16 mb-4 text-gray-300" />
                  <p className="text-lg font-medium text-gray-500">No technicians selected</p>
                  <p className="text-sm mt-1 text-gray-400">Select one or more technicians from the list</p>
                </div>
              ) : (
                <>
                  {/* --- DAY VIEW --- */}
                  {viewMode === 'day' && (
                    <div className="min-w-[800px]">
                      {/* Time Header */}
                      <div className="grid grid-cols-12 border-b border-gray-200 bg-white sticky top-0 z-20">
                        {timeSlots.map((time) => (
                          <div key={time} className="p-3 text-center font-medium text-xs text-gray-500 border-l border-gray-200 first:border-l-0">
                            {time}
                          </div>
                        ))}
                      </div>

                      {/* Daily Grid By Technician */}
                      <div className="relative">
                        {selectedTechIds.map((techId) => {
                          const techInfo = technicians.find(t => t.id === techId);
                          const dayTasks = filteredTasks.filter(t => t.technicianId === techId && isSameDay(t.start, currentDate));

                          return (
                            <div key={techId} className="grid grid-cols-12 border-b border-gray-200 min-h-24 relative group hover:bg-gray-50/50 transition-colors">
                              {/* Grid lines background */}
                              {timeSlots.map((_, i) => (
                                <div key={i} className="border-l border-gray-100 h-full absolute top-0 bottom-0 pointer-events-none" style={{ left: `${(i / 12) * 100}%` }}></div>
                              ))}

                              {/* Technician sidebar label - absolute left */}
                              <div className="absolute -left-0 flex items-center h-full z-20 w-10 group-hover:w-48 overflow-hidden transition-all duration-300 bg-white border-r border-gray-200 shadow-sm opacity-60 group-hover:opacity-100">
                                <div className="w-10 flex justify-center flex-shrink-0 bg-gray-50 h-full items-center border-r border-gray-100">
                                  <span className="text-xs font-bold text-gray-500 transform -rotate-90 origin-center absolute w-24 text-center">{techInfo?.name.split(' ')[0]}</span>
                                </div>
                                <div className="min-w-32 px-3 py-1 opacity-0 group-hover:opacity-100 whitespace-nowrap bg-white flex items-center gap-2">
                                  <div className="w-6 h-6 bg-orange-100 rounded-full flex items-center justify-center text-[10px] font-bold text-orange-700">{techInfo?.avatar}</div>
                                  <span className="font-semibold text-sm">{techInfo?.name}</span>
                                </div>
                              </div>

                              <div className="col-span-12 relative h-24 pl-10">
                                {dayTasks.map((task, idx) => {
                                  const position = getTaskPosition(task)
                                  if (!position || (position as any).display === 'none') return null

                                  // Adjust top slightly based on index to avoid total overlap
                                  const topOffset = 0.5 + (idx % 3) * 0.5;

                                  return (
                                    <div
                                      key={task.id}
                                      role="button"
                                      tabIndex={0}
                                      onClick={() => onTaskBlockClick(task)}
                                      onKeyDown={(e) => {
                                        if (e.key === "Enter" || e.key === " ") {
                                          e.preventDefault()
                                          onTaskBlockClick(task)
                                        }
                                      }}
                                      className={`absolute rounded-md border p-1.5 text-xs font-medium shadow-sm transition-transform hover:-translate-y-1 hover:shadow-md cursor-pointer z-10 ${getTaskBlockClass(task)}`}
                                      style={{ ...position, top: `${topOffset}rem`, bottom: '0.5rem' }}
                                      title={`${task.title} (${task.startTime} - ${task.endTime})`}
                                    >
                                      <div className="truncate font-bold mb-0.5 leading-tight">{task.jobNumber}</div>
                                      <div className="text-[9px] opacity-90 leading-tight overflow-hidden text-ellipsis line-clamp-2">
                                        {task.title}
                                      </div>
                                    </div>
                                  )
                                })}
                                {dayTasks.length === 0 && (
                                  <div className="absolute inset-0 flex items-center justify-center opacity-0 group-hover:opacity-100 transition-opacity">
                                    <span className="text-xs text-gray-400 font-medium">No schedule</span>
                                  </div>
                                )}
                              </div>
                            </div>
                          )
                        })}
                      </div>
                    </div>
                  )}

                  {/* --- WEEK VIEW --- */}
                  {viewMode === 'week' && (() => {
                    const startOfWk = startOfWeek(currentDate);
                    const weekDays = eachDayOfInterval({ start: startOfWk, end: endOfWeek(currentDate) });

                    return (
                      <div className="min-w-[800px] flex flex-col h-full">
                        {/* Days Header */}
                        <div className="grid grid-cols-7 border-b border-gray-200 bg-white sticky top-0 z-20">
                          {weekDays.map((day) => (
                            <div key={day.toString()} className={`p-3 text-center border-l ${isSameDay(day, new Date()) ? 'bg-orange-50 text-orange-800' : 'border-gray-200 text-gray-600'} first:border-l-0`}>
                              <div className="text-[10px] font-bold uppercase">{format(day, "EEE")}</div>
                              <div className={`text-lg font-light ${isSameDay(day, new Date()) ? 'font-bold' : ''}`}>{format(day, "d")}</div>
                            </div>
                          ))}
                        </div>

                        {/* Weekly Grid By Technician */}
                        <div className="relative flex-1">
                          {selectedTechIds.map((techId) => {
                            const techInfo = technicians.find(t => t.id === techId);
                            return (
                              <div key={techId} className="flex border-b border-gray-200 group relative">
                                {/* Tech Name Head */}
                                <div className="w-24 border-r bg-gray-50 flex flex-col items-center justify-center p-2 flex-shrink-0 z-10 relative">
                                  <div className="w-8 h-8 rounded-full bg-orange-100 text-orange-600 flex items-center justify-center font-bold mb-1 text-xs">{techInfo?.avatar}</div>
                                  <div className="text-[10px] font-semibold text-center w-full leading-tight truncate px-1" title={techInfo?.name}>{techInfo?.name.split(' ')[0]}</div>
                                </div>
                                <div className="grid grid-cols-7 flex-1">
                                  {weekDays.map((day, i) => {
                                    const dayTasks = filteredTasks.filter(t => t.technicianId === techId && isSameDay(t.start, day));
                                    return (
                                      <div key={i} className={`border-r last:border-r-0 p-1 min-h-[100px] ${isSameDay(day, new Date()) ? 'bg-orange-50/20' : 'hover:bg-gray-50/50'}`}>
                                        <div className="space-y-1">
                                          {dayTasks.map(task => (
                                            <div
                                              key={task.id}
                                              role="button"
                                              tabIndex={0}
                                              onClick={() => onTaskBlockClick(task)}
                                              onKeyDown={(e) => {
                                                if (e.key === "Enter" || e.key === " ") {
                                                  e.preventDefault()
                                                  onTaskBlockClick(task)
                                                }
                                              }}
                                              className={`p-1.5 rounded ${getTaskBlockClass(task)} border text-xs shadow-sm cursor-pointer hover:opacity-80 transition-opacity`}
                                              title={task.title}
                                            >
                                              <div className="font-semibold truncate leading-tight">{task.jobNumber}</div>
                                              <div className="text-[9px] opacity-80 mt-0.5">{task.startTime}-{task.endTime}</div>
                                            </div>
                                          ))}
                                          {dayTasks.length === 0 && (
                                            <div className="h-full w-full py-6 flex items-center justify-center opacity-0 group-hover:opacity-100 transition-opacity">
                                              <span className="text-[10px] text-gray-300">Free</span>
                                            </div>
                                          )}
                                        </div>
                                      </div>
                                    )
                                  })}
                                </div>
                              </div>
                            )
                          })}
                        </div>
                      </div>
                    )
                  })()}

                  {/* --- MONTH VIEW --- */}
                  {viewMode === 'month' && (() => {
                    const startOfMonthDt = startOfMonth(currentDate);
                    const endOfMonthDt = endOfMonth(currentDate);
                    const startDate = startOfWeek(startOfMonthDt);
                    const endDate = endOfWeek(endOfMonthDt);
                    const monthDays = eachDayOfInterval({ start: startDate, end: endDate });

                    return (
                      <div className="flex flex-col h-full min-w-[800px]">
                        {/* Days Header */}
                        <div className="grid grid-cols-7 border-b border-gray-200 bg-gray-50 sticky top-0 z-20 shadow-sm">
                          {["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"].map((day) => (
                            <div key={day} className="p-2 text-center text-xs font-bold text-gray-500 border-l border-gray-200 first:border-l-0">
                              {day}
                            </div>
                          ))}
                        </div>

                        {/* Month Grid */}
                        <div className="grid grid-cols-7 flex-1 auto-rows-[minmax(120px,1fr)] bg-gray-200 gap-[1px]">
                          {monthDays.map((day, i) => {
                            const isCurrentMonth = isSameMonth(day, currentDate);
                            const dayTasks = filteredTasks.filter(t => isSameDay(t.start, day));

                            return (
                              <div key={i} className={`bg-white p-1.5 flex flex-col ${!isCurrentMonth ? 'text-gray-400 bg-gray-50/50' : 'text-gray-900'} hover:bg-gray-50 transition-colors group`}>
                                <div className={`text-right text-xs font-medium mb-1 ${isSameDay(day, new Date()) ? 'bg-orange-500 text-white rounded-full w-6 h-6 flex items-center justify-center ml-auto shadow-sm' : 'pr-1 pt-1'}`}>
                                  {format(day, "d")}
                                </div>
                                <div className="flex-1 overflow-y-auto space-y-1 pb-1 custom-scrollbar">
                                  {dayTasks.slice(0, 4).map(task => (
                                    <div
                                      key={task.id}
                                      role="button"
                                      tabIndex={0}
                                      onClick={() => onTaskBlockClick(task)}
                                      onKeyDown={(e) => {
                                        if (e.key === "Enter" || e.key === " ") {
                                          e.preventDefault()
                                          onTaskBlockClick(task)
                                        }
                                      }}
                                      className={`p-1 rounded text-[10px] truncate ${getTaskBlockClass(task)} border cursor-pointer hover:shadow-md transition-shadow`}
                                      title={`${getTechName(task.technicianId)}: ${task.jobNumber}`}
                                    >
                                      <span className="font-bold opacity-75">{getTechName(task.technicianId).split(' ')[0]}:</span> {task.jobNumber}
                                    </div>
                                  ))}
                                  {dayTasks.length > 4 && (
                                    <div className="text-[10px] text-center font-bold text-orange-600 bg-orange-50 border border-orange-100 cursor-pointer rounded py-0.5 hover:bg-orange-100 transition-colors">
                                      + {dayTasks.length - 4} more
                                    </div>
                                  )}
                                  {dayTasks.length === 0 && (
                                    <div className="h-full w-full flex items-center justify-center opacity-0 group-hover:opacity-100 transition-opacity">
                                      {/* Spacer/empty state */}
                                    </div>
                                  )}
                                </div>
                              </div>
                            )
                          })}
                        </div>
                      </div>
                    )
                  })()}
                </>
              )}
            </div>

            {/* Status Filter Buttons / Footer */}
            <div className="p-4 border-t border-gray-200 bg-gray-50">
              <div className="flex gap-4 justify-center flex-wrap">
                <Button
                  size="sm"
                  variant={statusFilter === "in-progress" ? "default" : "outline"}
                  onClick={() => setStatusFilter(statusFilter === "in-progress" ? "show-all" : "in-progress")}
                  className={
                    statusFilter === "in-progress"
                      ? "bg-orange-300 text-orange-800 hover:bg-orange-400 border-orange-400"
                      : "text-gray-600 bg-white"
                  }
                >
                  <div className="w-2 h-2 rounded-full bg-orange-500 mr-2 border border-orange-700"></div>
                  In Progress
                </Button>
                <Button
                  size="sm"
                  variant={statusFilter === "completed" ? "default" : "outline"}
                  onClick={() => setStatusFilter(statusFilter === "completed" ? "show-all" : "completed")}
                  className={
                    statusFilter === "completed" ? "bg-gray-400 text-gray-700 hover:bg-gray-500 border-gray-400" : "text-gray-600 bg-white"
                  }
                >
                  <div className="w-2 h-2 rounded-full bg-gray-500 mr-2 border border-gray-700"></div>
                  Completed
                </Button>
                <Button
                  size="sm"
                  variant={statusFilter === "newly-assigned" ? "default" : "outline"}
                  onClick={() => setStatusFilter(statusFilter === "newly-assigned" ? "show-all" : "newly-assigned")}
                  className={
                    statusFilter === "newly-assigned"
                      ? "bg-orange-200 text-orange-700 hover:bg-orange-300 border-orange-300"
                      : "text-gray-600 bg-white"
                  }
                >
                  <div className="w-2 h-2 rounded-full bg-orange-400 mr-2 border border-orange-600"></div>
                  Assigned
                </Button>
                <Button
                  size="sm"
                  variant={statusFilter === "show-all" ? "default" : "outline"}
                  onClick={() => setStatusFilter("show-all")}
                  className={
                    statusFilter === "show-all"
                      ? "bg-white text-orange-600 border-orange-400 shadow-sm"
                      : "text-gray-600 bg-white"
                  }
                >
                  Show All Filters
                </Button>
              </div>
            </div>

            {/* Custom scrollbar styles */}
            <style jsx global>{`
              .custom-scrollbar::-webkit-scrollbar {
                width: 3px;
              }
              .custom-scrollbar::-webkit-scrollbar-track {
                background: transparent; 
              }
              .custom-scrollbar::-webkit-scrollbar-thumb {
                background: #cbd5e1; 
                border-radius: 4px;
              }
              .custom-scrollbar::-webkit-scrollbar-thumb:hover {
                background: #94a3b8; 
              }
            `}</style>
          </div>
        </div>
      </div>

      <Dialog
        open={!!dialogTask}
        onOpenChange={(open) => {
          if (!open) setDialogTask(null)
        }}
      >
        <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>
              {dialogTask?.source === "scheduling"
                ? dialogTask.appointmentState === "CANCELLED"
                  ? "Cancelled appointment"
                  : "Appointment"
                : "Task"}
            </DialogTitle>
            <DialogDescription>
              {dialogTask?.source === "scheduling"
                ? dialogTask.appointmentState === "CANCELLED"
                  ? "This scheduling appointment was cancelled."
                  : "Scheduling service appointment details."
                : "Process engine task."}
            </DialogDescription>
          </DialogHeader>

          {dialogTask && dialogTask.source === "scheduling" && dialogTask.appointmentId && (
            <div className="space-y-3 text-sm">
              <p>
                <span className="font-medium text-foreground">Technician:</span>{" "}
                {getTechName(dialogTask.technicianId)}
              </p>
              <p>
                <span className="font-medium text-foreground">Time:</span>{" "}
                {format(dialogTask.start, "MMM d, yyyy h:mm a")} –{" "}
                {format(dialogTask.end, "h:mm a")}
              </p>
              <p>
                <span className="font-medium text-foreground">Duration:</span>{" "}
                {dialogTask.durationMinutes ?? 60} min
              </p>
              {dialogTask.serviceLocationAddress && (
                <p>
                  <span className="font-medium text-foreground">Location:</span>{" "}
                  {dialogTask.serviceLocationAddress}
                </p>
              )}

              {dialogTask.appointmentState === "CANCELLED" ? (
                <div className="rounded-md border bg-muted/40 p-3 space-y-2">
                  <p className="font-medium">Cancellation</p>
                  {dialogTask.cancellationReason && (
                    <p>
                      <span className="text-muted-foreground">Reason:</span> {dialogTask.cancellationReason}
                    </p>
                  )}
                  {dialogTask.cancelledAt && (
                    <p className="text-xs text-muted-foreground">
                      Cancelled at: {format(new Date(dialogTask.cancelledAt), "PPpp")}
                    </p>
                  )}
                  {dialogTask.cancelledBy && (
                    <p className="text-xs text-muted-foreground">By: {dialogTask.cancelledBy}</p>
                  )}
                </div>
              ) : (
                <>
                  <div className="space-y-2">
                    <Label htmlFor="cancel-reason">Cancel (reason required)</Label>
                    <Textarea
                      id="cancel-reason"
                      value={cancelReason}
                      onChange={(e) => setCancelReason(e.target.value)}
                      placeholder="Why is this appointment being cancelled?"
                      rows={3}
                    />
                  </div>
                  <DialogFooter className="gap-2 sm:gap-0">
                    <Button
                      variant="destructive"
                      disabled={actionLoading}
                      onClick={handleConfirmCancel}
                    >
                      Cancel appointment
                    </Button>
                  </DialogFooter>

                  <div className="border-t pt-4 space-y-3">
                    <p className="font-medium">Reschedule / change technician</p>
                    <div className="space-y-1">
                      <Label htmlFor="rs-start">Start (local)</Label>
                      <Input
                        id="rs-start"
                        type="datetime-local"
                        value={rescheduleStart}
                        onChange={(e) => setRescheduleStart(e.target.value)}
                      />
                    </div>
                    <div className="space-y-1">
                      <Label htmlFor="rs-dur">Duration (minutes)</Label>
                      <Input
                        id="rs-dur"
                        type="number"
                        min={15}
                        max={480}
                        value={rescheduleDuration}
                        onChange={(e) => setRescheduleDuration(e.target.value)}
                      />
                    </div>
                    <div className="space-y-1">
                      <Label>Technician</Label>
                      <Select
                        modal={false}
                        value={rescheduleTechId ? String(rescheduleTechId) : undefined}
                        onValueChange={(v) => setRescheduleTechId(v)}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue placeholder="Choose technician" />
                        </SelectTrigger>
                        <SelectContent className="z-[100] max-h-[min(280px,50vh)]">
                          {rescheduleTechnicianOptions.map((t) => (
                            <SelectItem key={t.id} value={t.id}>
                              {t.name}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                    </div>
                    <Button
                      variant="secondary"
                      disabled={actionLoading}
                      onClick={handleReschedule}
                    >
                      Apply changes
                    </Button>
                  </div>
                </>
              )}
            </div>
          )}
        </DialogContent>
      </Dialog>
    </div>
  )
}
