"use client"

import { useState, useEffect } from "react"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogTrigger } from "@/components/ui/dialog"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table"
import TaskDetailsModal from "./task-details-modal"
import {
  LayoutDashboard,
  CheckSquare,
  Users,
  Building2,
  BarChart3,
  Settings,
  Bell,
  User,
  Search,
  Filter,
  LogOut,
  Eye,
  Clock,
  AlertCircle,
  CheckCircle2,
  RefreshCw
} from "lucide-react"
import { useAuth } from "../contexts/auth-context"
import { processService } from "@/lib/process-service"

function humanizeProcessKey(key: string | undefined): string {
  if (!key || key === "Unknown Process") return "—"
  return key
    .replace(/_/g, " ")
    .replace(/\w\S*/g, (w) => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase())
}

interface TaskInstance {
  id: string
  name: string
  type: string
  status: "pending" | "in_progress" | "completed" | "failed"
  priority: "urgent" | "high" | "medium" | "low"
  order_id: string
  /** Human-readable order ref (e.g. ORD-2025-0001); falls back to raw order id. */
  order_display: string
  process_id: string
  process_definition_key: string
  process_label: string
  assigned_technician_id?: string
  assigned_lead_id?: string
  technician_name?: string
  lead_name?: string
  required_skills: string[]
  estimated_duration?: number
  scheduled_start?: string
  scheduled_end?: string
  actual_start?: string
  actual_end?: string
  location?: string
  description?: string
  created_at: string
  updated_at: string
}

export default function TaskManagement() {
  const { user, logout } = useAuth()
  const [searchTerm, setSearchTerm] = useState("")
  const [statusFilter, setStatusFilter] = useState("all")
  const [priorityFilter, setPriorityFilter] = useState("all")
  const [assignmentFilter, setAssignmentFilter] = useState("all")
  const [tasks, setTasks] = useState<TaskInstance[]>([])
  const [selectedTask, setSelectedTask] = useState<TaskInstance | null>(null)
  const [loading, setLoading] = useState(true)
  const [isTaskDetailsOpen, setIsTaskDetailsOpen] = useState(false)

  useEffect(() => {
    fetchTasks()
  }, [])

  const fetchTasks = async () => {
    try {
      setLoading(true)
      const raw = await processService.getTasks({ limit: 500 })
      const data = Array.isArray(raw) ? raw : []
      // Join process instances so we always have process_id (tasks only have process_instance_id).
      let procByInstanceId: Record<string, string> = {}
      try {
        const procs = await processService.getProcessInstances({ limit: 500 })
        for (const p of procs) {
          const pid = (p as any).id ?? (p as any)._id
          const def = (p as any).process_id
          if (pid && def) procByInstanceId[String(pid)] = def
        }
      } catch {
        /* process list optional */
      }
      // Map API task instances to frontend instances as safely as possible
      const mappedTasks = data.map((t: any) => {
        const instId = t.process_instance_id ? String(t.process_instance_id) : ""
        const procKey =
          t.process_definition_key ||
          (instId ? procByInstanceId[instId] : undefined) ||
          undefined
        const orderRef = t.order_id || t.process_instance_id || "Unknown"
        const fromName = typeof t.name === "string" ? (t.name.match(/ORD-\d{4}-\d{4}/)?.[0] ?? null) : null
        const orderDisplay =
          (t.input_data && t.input_data.external_order_id) || fromName || orderRef
        return {
        id: t.id || t._id || Date.now().toString(),
        name: t.name || t.task_type || "Unnamed Task",
        type: t.type || t.task_type || "userTask",
        task_definition_id: t.task_definition_id || t.taskDefinitionId,
        status: t.status || "pending",
        priority: t.priority || "medium",
        order_id: orderRef,
        order_display: orderDisplay,
        process_id: t.process_instance_id || "Unknown",
        process_definition_key: procKey || "Unknown Process",
        process_label: humanizeProcessKey(procKey),
        assigned_technician_id: t.assigned_technician_id,
        assigned_lead_id: t.assigned_lead_id,
        technician_name: t.technician_name,
        lead_name: t.lead_name,
        required_skills: t.required_skills || [],
        estimated_duration: t.estimated_duration,
        scheduled_start: t.scheduled_start || t.created_at,
        scheduled_end: t.scheduled_end,
        actual_start: t.actual_start,
        actual_end: t.actual_end,
        location: (() => {
          const loc = t.location
          if (!loc || typeof loc !== "object") return "Unknown"
          const lat = (loc as any).lat ?? (loc as any).latitude
          const lng = (loc as any).lng ?? (loc as any).longitude
          return lat != null && lng != null ? `${lat}, ${lng}` : "Unknown"
        })(),
        description: t.description || "No description provided",
        created_at: t.created_at || new Date().toISOString(),
        updated_at: t.updated_at || new Date().toISOString()
      }})
      setTasks(mappedTasks)
    } catch (error) {
      console.error('Failed to fetch tasks:', error)
    } finally {
      setLoading(false)
    }
  }

  const assignTask = async (taskId: string, technicianId: string, leadId: string) => {
    try {
      // Call API to assign task
      console.log('Assigning task:', taskId, 'to technician:', technicianId, 'lead:', leadId)
      await fetchTasks() // Refresh tasks
    } catch (error) {
      console.error('Failed to assign task:', error)
    }
  }

  const completeTask = async (taskId: string) => {
    try {
      // Call API to complete task
      console.log('Completing task:', taskId)
      await fetchTasks() // Refresh tasks
    } catch (error) {
      console.error('Failed to complete task:', error)
    }
  }

  const getStatusBadgeVariant = (status: string) => {
    switch (status) {
      case "completed": return "default"
      case "in_progress": return "secondary"
      case "pending": return "outline"
      case "failed": return "destructive"
      default: return "outline"
    }
  }

  const getPriorityBadgeVariant = (priority: string) => {
    switch (priority) {
      case "urgent": return "destructive"
      case "high": return "secondary"
      case "medium": return "outline"
      case "low": return "outline"
      default: return "outline"
    }
  }

  const getStatusIcon = (status: string) => {
    switch (status) {
      case "completed": return <CheckCircle2 className="h-4 w-4 text-green-600" />
      case "in_progress": return <Clock className="h-4 w-4 text-blue-600" />
      case "pending": return <AlertCircle className="h-4 w-4 text-yellow-600" />
      case "failed": return <AlertCircle className="h-4 w-4 text-red-600" />
      default: return <AlertCircle className="h-4 w-4 text-gray-600" />
    }
  }

  const filteredTasks = tasks.filter((task) => {
    const matchesSearch =
      task.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
      (task.location && task.location.toLowerCase().includes(searchTerm.toLowerCase())) ||
      (task.technician_name && task.technician_name.toLowerCase().includes(searchTerm.toLowerCase())) ||
      task.process_definition_key.toLowerCase().includes(searchTerm.toLowerCase())

    const matchesStatus = statusFilter === "all" || task.status === statusFilter
    const matchesPriority = priorityFilter === "all" || task.priority === priorityFilter
    const matchesAssignment = assignmentFilter === "all" ||
      (assignmentFilter === "assigned" && task.assigned_technician_id) ||
      (assignmentFilter === "unassigned" && !task.assigned_technician_id)

    return matchesSearch && matchesStatus && matchesPriority && matchesAssignment
  })

  return (
    <div className="w-full p-6 space-y-6">
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-3xl font-bold">Task Management</h1>
          <p className="text-muted-foreground">Manage and track task assignments and progress</p>
        </div>
        <Button onClick={() => fetchTasks()}>
          <RefreshCw className="mr-2 h-4 w-4" />
          Refresh
        </Button>
      </div>

      {/* Filters */}
      <Card className="animate-fade-in hover:shadow-md transition-all duration-300">
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <Filter className="h-5 w-5" />
            Filters
          </CardTitle>
        </CardHeader>
        <CardContent>
          <div className="flex gap-4">
            <div className="flex-1">
              <Input
                placeholder="Search tasks..."
                value={searchTerm}
                onChange={(e) => setSearchTerm(e.target.value)}
                className="max-w-sm"
              />
            </div>
            <Select value={statusFilter} onValueChange={setStatusFilter}>
              <SelectTrigger className="w-[180px]">
                <SelectValue placeholder="Status" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="all">All Statuses</SelectItem>
                <SelectItem value="pending">Pending</SelectItem>
                <SelectItem value="in_progress">In Progress</SelectItem>
                <SelectItem value="completed">Completed</SelectItem>
                <SelectItem value="failed">Failed</SelectItem>
              </SelectContent>
            </Select>
            <Select value={priorityFilter} onValueChange={setPriorityFilter}>
              <SelectTrigger className="w-[180px]">
                <SelectValue placeholder="Priority" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="all">All Priorities</SelectItem>
                <SelectItem value="urgent">Urgent</SelectItem>
                <SelectItem value="high">High</SelectItem>
                <SelectItem value="medium">Medium</SelectItem>
                <SelectItem value="low">Low</SelectItem>
              </SelectContent>
            </Select>
            <Select value={assignmentFilter} onValueChange={setAssignmentFilter}>
              <SelectTrigger className="w-[180px]">
                <SelectValue placeholder="Assignment" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="all">All Tasks</SelectItem>
                <SelectItem value="assigned">Assigned</SelectItem>
                <SelectItem value="unassigned">Unassigned</SelectItem>
              </SelectContent>
            </Select>
          </div>
        </CardContent>
      </Card>

      {/* Tasks Table */}
      <Card className="animate-slide-up hover:shadow-lg transition-all duration-300">
        <CardHeader>
          <CardTitle>Tasks ({filteredTasks.length})</CardTitle>
          <CardDescription>
            Track task progress and manage assignments
          </CardDescription>
        </CardHeader>
        <CardContent>
          {loading ? (
            <div className="flex justify-center p-8">
              <RefreshCw className="h-8 w-8 animate-spin" />
            </div>
          ) : (
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Task</TableHead>
                  <TableHead>Process</TableHead>
                  <TableHead>Status</TableHead>
                  <TableHead>Priority</TableHead>
                  <TableHead>Actions</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {filteredTasks.map((task) => (
                  <TableRow key={task.id}>
                    <TableCell>
                      <div className="font-medium">{task.name || 'Task'}</div>
                    </TableCell>
                    <TableCell>
                      <div>
                        <div className="text-sm">{task.process_label}</div>
                        <div className="text-xs text-muted-foreground">Order: {task.order_display}</div>
                      </div>
                    </TableCell>
                    <TableCell>
                      <div className="flex items-center gap-2">
                        {getStatusIcon(task.status)}
                        <Badge variant={getStatusBadgeVariant(task.status)}>
                          {task.status === 'in_progress' ? 'In progress' : task.status.replace(/_/g, ' ')}
                        </Badge>
                      </div>
                    </TableCell>
                    <TableCell>
                      <Badge variant={getPriorityBadgeVariant(task.priority)}>
                        {task.priority}
                      </Badge>
                    </TableCell>
                    <TableCell>
                      <div className="flex gap-2">
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => {
                            setSelectedTask(task);
                            setIsTaskDetailsOpen(true);
                          }}
                        >
                          <Eye className="h-4 w-4" />
                        </Button>
                        {task.status === 'in_progress' && (
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => completeTask(task.id)}
                          >
                            <CheckCircle2 className="h-4 w-4" />
                          </Button>
                        )}
                      </div>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>

      {filteredTasks.length === 0 && !loading && (
        <div className="text-center py-12">
          <p className="text-muted-foreground">No tasks found matching your criteria.</p>
        </div>
      )}

      <TaskDetailsModal
        task={selectedTask}
        isOpen={isTaskDetailsOpen}
        onClose={() => setIsTaskDetailsOpen(false)}
      />
    </div>
  )
}
