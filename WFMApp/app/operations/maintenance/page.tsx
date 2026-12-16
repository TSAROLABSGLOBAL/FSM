"use client"

import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Progress } from "@/components/ui/progress"
import { Cog, Wrench, Calendar, Clock, AlertTriangle, CheckCircle, XCircle, Search, Filter, Plus, BarChart3 } from "lucide-react"
import { ProtectedRoute } from "@/components/protected-route"

const maintenanceSchedule = [
  {
    id: "MNT001",
    equipmentId: "EQ-NET-001",
    equipmentName: "Core Network Switch",
    location: "Data Center A - Rack 12",
    type: "Preventive",
    priority: "high",
    scheduledDate: "2024-02-15",
    scheduledTime: "02:00 AM",
    estimatedDuration: "4 hours",
    assignedTechnician: "John Smith",
    status: "scheduled",
    lastMaintenance: "2023-11-15",
    nextMaintenance: "2024-05-15"
  },
  {
    id: "MNT002",
    equipmentId: "EQ-PWR-003",
    equipmentName: "Backup Generator",
    location: "Facility B - Power Room",
    type: "Corrective",
    priority: "urgent",
    scheduledDate: "2024-02-12",
    scheduledTime: "01:00 PM",
    estimatedDuration: "6 hours",
    assignedTechnician: "Sarah Johnson",
    status: "in-progress",
    lastMaintenance: "2024-01-10",
    nextMaintenance: "2024-04-10"
  },
  {
    id: "MNT003",
    equipmentId: "EQ-RF-007",
    equipmentName: "Radio Transmitter",
    location: "Tower Site C",
    type: "Inspection",
    priority: "medium",
    scheduledDate: "2024-02-20",
    scheduledTime: "09:00 AM",
    estimatedDuration: "2 hours",
    assignedTechnician: "Mike Wilson",
    status: "completed",
    lastMaintenance: "2024-02-05",
    nextMaintenance: "2024-05-05"
  },
  {
    id: "MNT004",
    equipmentId: "EQ-NET-015",
    equipmentName: "Fiber Distribution Panel",
    location: "Building D - Telecom Room",
    type: "Preventive",
    priority: "low",
    scheduledDate: "2024-02-25",
    scheduledTime: "10:30 AM",
    estimatedDuration: "3 hours",
    assignedTechnician: "Lisa Brown",
    status: "scheduled",
    lastMaintenance: "2023-12-25",
    nextMaintenance: "2024-06-25"
  }
]

const equipmentHealth = [
  {
    id: "EQ-NET-001",
    name: "Core Network Switch",
    health: 85,
    status: "good",
    uptime: "99.9%",
    lastIssue: "None"
  },
  {
    id: "EQ-PWR-003",
    name: "Backup Generator",
    health: 45,
    status: "critical",
    uptime: "78.2%",
    lastIssue: "Power fluctuation"
  },
  {
    id: "EQ-RF-007",
    name: "Radio Transmitter",
    health: 92,
    status: "excellent",
    uptime: "99.8%",
    lastIssue: "None"
  },
  {
    id: "EQ-NET-015",
    name: "Fiber Distribution Panel",
    health: 78,
    status: "good",
    uptime: "98.5%",
    lastIssue: "Minor connectivity issue"
  }
]

const getPriorityColor = (priority: string) => {
  switch (priority) {
    case "urgent": return "bg-red-500 text-white"
    case "high": return "bg-orange-500 text-white"
    case "medium": return "bg-yellow-500 text-black"
    case "low": return "bg-green-500 text-white"
    default: return "bg-gray-500 text-white"
  }
}

const getStatusColor = (status: string) => {
  switch (status) {
    case "completed": return "text-green-600 bg-green-100"
    case "in-progress": return "text-blue-600 bg-blue-100"
    case "scheduled": return "text-purple-600 bg-purple-100"
    case "overdue": return "text-red-600 bg-red-100"
    default: return "text-gray-600 bg-gray-100"
  }
}

const getStatusIcon = (status: string) => {
  switch (status) {
    case "completed": return <CheckCircle className="w-4 h-4" />
    case "in-progress": return <Cog className="w-4 h-4 animate-spin" />
    case "scheduled": return <Calendar className="w-4 h-4" />
    case "overdue": return <XCircle className="w-4 h-4" />
    default: return <Clock className="w-4 h-4" />
  }
}

const getHealthColor = (health: number) => {
  if (health >= 80) return "text-green-600"
  if (health >= 60) return "text-yellow-600"
  return "text-red-600"
}

const getHealthStatus = (health: number) => {
  if (health >= 90) return "excellent"
  if (health >= 80) return "good"
  if (health >= 60) return "fair"
  return "critical"
}

export default function MaintenancePage() {
  const totalScheduled = maintenanceSchedule.length
  const inProgress = maintenanceSchedule.filter(item => item.status === "in-progress").length
  const completed = maintenanceSchedule.filter(item => item.status === "completed").length
  const avgHealth = Math.round(equipmentHealth.reduce((sum, eq) => sum + eq.health, 0) / equipmentHealth.length)

  return (
    <ProtectedRoute>
      <AppShell title="Maintenance Management" subtitle="Schedule and track equipment maintenance activities">
        <div className="animate-fade-in">
          <div className="flex items-center justify-end mb-6 animate-slide-up">
            <div className="flex gap-2">
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.1s" }}>
                <Filter className="w-4 h-4 mr-2" />
                Filter
              </Button>
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
                <BarChart3 className="w-4 h-4 mr-2" />
                Reports
              </Button>
              <Button className="animate-fade-in" style={{ animationDelay: "0.3s" }}>
                <Plus className="w-4 h-4 mr-2" />
                Schedule Maintenance
              </Button>
            </div>
          </div>

          <div className="grid gap-6 animate-fade-in-up" style={{ animationDelay: "0.1s" }}>
            {/* Maintenance Overview */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Wrench className="w-5 h-5" />
                  Maintenance Overview
                </CardTitle>
              </CardHeader>
              <CardContent>
                <div className="flex gap-4 mb-4">
                  <div className="flex-1">
                    <Input placeholder="Search maintenance by equipment, technician, or location..." className="w-full" />
                  </div>
                  <Button variant="outline">Search</Button>
                </div>
                <div className="grid grid-cols-4 gap-4 text-center">
                  <div className="animate-float" style={{ animationDelay: "0.5s" }}>
                    <div className="text-2xl font-bold text-blue-600">{totalScheduled}</div>
                    <div className="text-sm text-muted-foreground">Total Scheduled</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.7s" }}>
                    <div className="text-2xl font-bold text-orange-600">{inProgress}</div>
                    <div className="text-sm text-muted-foreground">In Progress</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.9s" }}>
                    <div className="text-2xl font-bold text-green-600">{completed}</div>
                    <div className="text-sm text-muted-foreground">Completed</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.1s" }}>
                    <div className={`text-2xl font-bold ${getHealthColor(avgHealth)}`}>{avgHealth}%</div>
                    <div className="text-sm text-muted-foreground">Avg Health</div>
                  </div>
                </div>
              </CardContent>
            </Card>

            <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
              {/* Maintenance Schedule */}
              <div className="xl:col-span-2">
                <Card className="animate-fade-in" style={{ animationDelay: "0.3s" }}>
                  <CardHeader>
                    <CardTitle>Maintenance Schedule</CardTitle>
                    <CardDescription>Upcoming and current maintenance activities</CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {maintenanceSchedule.map((maintenance, index) => (
                      <Card key={maintenance.id} className="animate-fade-in-up hover:shadow-md transition-all duration-300" style={{ animationDelay: `${0.4 + index * 0.1}s` }}>
                        <CardContent className="p-4">
                          <div className="flex items-start justify-between mb-3">
                            <div>
                              <div className="flex items-center gap-2 mb-1">
                                <Badge className={`text-xs ${getPriorityColor(maintenance.priority)} animate-pulse-glow`}>
                                  {maintenance.priority.toUpperCase()}
                                </Badge>
                                <span className="text-sm font-medium">{maintenance.id}</span>
                              </div>
                              <h4 className="font-semibold">{maintenance.equipmentName}</h4>
                              <p className="text-sm text-muted-foreground">{maintenance.equipmentId}</p>
                            </div>
                            <div className="flex items-center gap-2">
                              {getStatusIcon(maintenance.status)}
                              <Badge className={`text-xs ${getStatusColor(maintenance.status)}`}>
                                {maintenance.status.replace("-", " ")}
                              </Badge>
                            </div>
                          </div>

                          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 text-sm">
                            <div className="space-y-2">
                              <div>
                                <span className="text-muted-foreground">Location:</span>
                                <div className="font-medium">{maintenance.location}</div>
                              </div>
                              <div>
                                <span className="text-muted-foreground">Type:</span>
                                <div className="font-medium">{maintenance.type}</div>
                              </div>
                              <div>
                                <span className="text-muted-foreground">Technician:</span>
                                <div className="font-medium">{maintenance.assignedTechnician}</div>
                              </div>
                            </div>
                            <div className="space-y-2">
                              <div>
                                <span className="text-muted-foreground">Scheduled:</span>
                                <div className="font-medium">{maintenance.scheduledDate} at {maintenance.scheduledTime}</div>
                              </div>
                              <div>
                                <span className="text-muted-foreground">Duration:</span>
                                <div className="font-medium">{maintenance.estimatedDuration}</div>
                              </div>
                              <div>
                                <span className="text-muted-foreground">Last Maintenance:</span>
                                <div className="font-medium">{maintenance.lastMaintenance}</div>
                              </div>
                            </div>
                          </div>

                          <div className="flex gap-2 mt-4">
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              View Details
                            </Button>
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              Reschedule
                            </Button>
                            <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                              Update Status
                            </Button>
                          </div>
                        </CardContent>
                      </Card>
                    ))}
                  </CardContent>
                </Card>
              </div>

              {/* Equipment Health */}
              <div>
                <Card className="animate-fade-in" style={{ animationDelay: "0.5s" }}>
                  <CardHeader>
                    <CardTitle>Equipment Health</CardTitle>
                    <CardDescription>Real-time equipment status and health metrics</CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {equipmentHealth.map((equipment, index) => (
                      <Card key={equipment.id} className="animate-fade-in-up hover:shadow-md transition-all duration-300" style={{ animationDelay: `${0.6 + index * 0.1}s` }}>
                        <CardContent className="p-4">
                          <div className="flex items-start justify-between mb-3">
                            <div>
                              <h4 className="font-semibold">{equipment.name}</h4>
                              <p className="text-sm text-muted-foreground">{equipment.id}</p>
                            </div>
                            <Badge
                              variant={equipment.status === "excellent" ? "default" : equipment.status === "critical" ? "destructive" : "secondary"}
                              className="text-xs capitalize"
                            >
                              {equipment.status}
                            </Badge>
                          </div>

                          <div className="space-y-3">
                            <div>
                              <div className="flex items-center justify-between text-sm mb-1">
                                <span>Health Score</span>
                                <span className={`font-bold ${getHealthColor(equipment.health)}`}>
                                  {equipment.health}%
                                </span>
                              </div>
                              <Progress
                                value={equipment.health}
                                className="h-2 animate-fade-in"
                                style={{ animationDelay: `${1 + index * 0.1}s` }}
                              />
                            </div>

                            <div className="grid grid-cols-1 gap-2 text-sm">
                              <div className="flex justify-between">
                                <span className="text-muted-foreground">Uptime:</span>
                                <span className="font-medium animate-float" style={{ animationDelay: `${1.2 + index * 0.1}s` }}>
                                  {equipment.uptime}
                                </span>
                              </div>
                              <div className="flex justify-between">
                                <span className="text-muted-foreground">Last Issue:</span>
                                <span className="font-medium">{equipment.lastIssue}</span>
                              </div>
                            </div>
                          </div>

                          <div className="flex gap-2 mt-4">
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              Monitor
                            </Button>
                            <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                              Schedule
                            </Button>
                          </div>
                        </CardContent>
                      </Card>
                    ))}

                    <Card className="border-dashed border-2 animate-fade-in" style={{ animationDelay: "1s" }}>
                      <CardContent className="p-4 text-center">
                        <AlertTriangle className="w-8 h-8 mx-auto mb-2 text-muted-foreground" />
                        <p className="text-sm text-muted-foreground mb-2">Critical maintenance needed</p>
                        <Button variant="outline" size="sm">
                          View All Alerts
                        </Button>
                      </CardContent>
                    </Card>
                  </CardContent>
                </Card>
              </div>
            </div>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
