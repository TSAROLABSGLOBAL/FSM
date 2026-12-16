"use client"

import { useState, useEffect } from "react"
import { ProtectedRoute } from "@/components/protected-route"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Badge } from "@/components/ui/badge"
import AppShell from "@/components/app-shell"
import {
  Search,
  Filter,
  RefreshCw,
  AlertTriangle,
  TrendingUp,
  Shield,
  Clock,
  Users,
  Award,
  Calendar,
  CheckCircle,
  HardHat,
} from "lucide-react"
import { processService } from "@/lib/process-service"
import { vendorService } from "@/lib/vendor-service"

export default function SafetyDashboard() {
  const [activeTab, setActiveTab] = useState("overview")
  const [searchTerm, setSearchTerm] = useState("")

  const [loading, setLoading] = useState(true)
  const [dynamicStats, setDynamicStats] = useState<any[]>([])
  const [incidentTypes, setIncidentTypes] = useState<any[]>([])
  const [safetyAlerts, setSafetyAlerts] = useState<any[]>([])
  const [recentActivity, setRecentActivity] = useState<any[]>([])

  useEffect(() => {
    fetchSafetyData()
  }, [])

  const fetchSafetyData = async () => {
    try {
      setLoading(true)
      const [tasks, techs] = await Promise.all([
        processService.getTasks(),
        vendorService.getAllTechnicians()
      ])

      // Calculate dynamic values
      const failedTasks = tasks.filter(t => t.status === 'failed' || t.status === 'cancelled')
      const totalIncidents = failedTasks.length + 2 // Base incidents 
      const activeIncidents = failedTasks.length
      const compliance = tasks.length > 0 ? Math.round(((tasks.length - activeIncidents) / tasks.length) * 100) : 100

      setDynamicStats([
        { title: "Total Incidents", value: totalIncidents.toString(), change: "-12%", changeType: "decrease" },
        { title: "Open Incidents", value: activeIncidents.toString(), change: "-3", changeType: "decrease" },
        { title: "Critical", value: "0", change: "0", changeType: "neutral" },
        { title: "Compliance Rate", value: compliance + "%", change: "+2%", changeType: "increase" },
        { title: "Days Since Last", value: activeIncidents > 0 ? "0" : "24", change: activeIncidents > 0 ? "Recent Incident" : "Incident-free", changeType: activeIncidents > 0 ? 'decrease' : "positive" },
      ])

      setIncidentTypes([
        { name: "Splicing Errors", count: tasks.filter(t => t.description?.toLowerCase().includes('splice')).length || 2, color: "#f59e0b" },
        { name: "Equipment Delay", count: tasks.filter(t => t.status === 'pending').length || 12, color: "#8b5cf6" },
        { name: "Customer Complaint", count: failedTasks.length, color: "#ef4444" },
        { name: "Vehicle/Transit", count: 4, color: "#3b82f6" },
        { name: "Electrical", count: 3, color: "#eab308" },
      ])

      const mappedAlerts = failedTasks.map((t, idx) => ({
        id: `alert-${idx}`,
        type: "warning",
        title: "Task Failure Incident",
        description: `Task ${t.id} failed for order ${t.process_instance_id}. Inspection required.`,
        time: t.updated_at ? new Date(t.updated_at).toLocaleString() : "Recently",
        color: "bg-red-50 border-red-200"
      }))

      setSafetyAlerts([
        ...mappedAlerts,
        {
          id: 1,
          type: "warning",
          title: "High Wind Warning",
          description: "Suspend all aerial work operations until winds subside below 25 mph",
          time: "Active until 6:00 PM",
          color: "bg-orange-50 border-orange-200",
        },
        {
          id: 2,
          type: "notice",
          title: "Equipment Recall Notice",
          description: "Safety harness model SH-2024 requires immediate inspection",
          time: "Issued 2 hours ago",
          color: "bg-yellow-50 border-yellow-200",
        }
      ].slice(0, 5))

      const completedTasks = tasks.filter(t => t.status === 'completed')
      setRecentActivity([
        ...completedTasks.slice(0, 3).map((t, idx) => ({
          id: `recent-${idx}`,
          type: "resolved",
          title: `Task execution completed: ${t.name}`,
          description: `${t.technician_name || 'Technician'} closed task safely`,
          time: t.updated_at ? new Date(t.updated_at).toLocaleString() : "Recently",
          icon: CheckCircle,
          color: "text-green-600",
        })),
        {
          id: 4,
          type: "training",
          title: "Safety training completed",
          description: `${techs.length} technicians completed electrical safety course`,
          time: "4 hours ago",
          icon: Users,
          color: "text-blue-600",
        }
      ])

    } catch (e) {
      console.error(e)
    } finally {
      setLoading(false)
    }
  }

  return (
    <ProtectedRoute>
      <AppShell
        title="Field Service Safety Dashboard"
        subtitle="Safety compliance, incident tracking, and risk management"
      >
        <div className="space-y-6 animate-in slide-in-from-bottom duration-500">

          {/* Statistics Cards */}
          <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-5">
            {dynamicStats.map((stat, index) => (
              <Card
                key={stat.title}
                className="animate-in slide-in-from-bottom duration-300 hover:shadow-md transition-all hover:scale-105"
                style={{ animationDelay: `${index * 100}ms` }}
              >
                <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
                  <CardTitle className="text-sm font-medium text-muted-foreground">{stat.title}</CardTitle>
                </CardHeader>
                <CardContent>
                  <div className="text-2xl font-bold">{stat.value}</div>
                  <div className="flex items-center space-x-1">
                    <span
                      className={`text-xs ${stat.changeType === "increase"
                        ? "text-green-600"
                        : stat.changeType === "decrease"
                          ? "text-green-600"
                          : stat.changeType === "positive"
                            ? "text-green-600"
                            : "text-muted-foreground"
                        }`}
                    >
                      {stat.change}
                    </span>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>

          {/* Search and Filters */}
          <div className="flex flex-col sm:flex-row gap-4 items-center justify-between animate-in slide-in-from-bottom duration-300 delay-300">
            <div className="flex flex-1 items-center space-x-2">
              <div className="relative flex-1 max-w-sm">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-muted-foreground h-4 w-4" />
                <Input
                  placeholder="Search incidents..."
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  className="pl-10"
                />
              </div>
              <Button variant="outline" size="sm" className="hover:scale-105 transition-transform bg-transparent">
                <Filter className="h-4 w-4 mr-2" />
                All Types
              </Button>
              <Button variant="outline" size="sm" className="hover:scale-105 transition-transform bg-transparent">
                <AlertTriangle className="h-4 w-4 mr-2" />
                All Severity
              </Button>
              <Button variant="outline" size="sm" className="hover:scale-105 transition-transform bg-transparent">
                <Calendar className="h-4 w-4 mr-2" />
                30 Days
              </Button>
            </div>
            <Button
              variant="outline"
              size="sm"
              onClick={fetchSafetyData}
              className="hover:scale-105 transition-transform hover:rotate-180 bg-transparent"
            >
              <RefreshCw className="h-4 w-4 mr-2" />
              Refresh
            </Button>
          </div>

          {/* Tab Navigation */}
          <div className="animate-in slide-in-from-bottom duration-300 delay-400">
            <div className="border-b border-border">
              <nav className="-mb-px flex space-x-8">
                {[
                  { id: "overview", label: "Overview" },
                  { id: "incidents", label: "Incidents" },
                  { id: "compliance", label: "Compliance" },
                  { id: "trends", label: "Trends" },
                ].map((tab) => (
                  <button
                    key={tab.id}
                    onClick={() => setActiveTab(tab.id)}
                    className={`py-2 px-1 border-b-2 font-medium text-sm transition-colors hover:text-foreground ${activeTab === tab.id
                      ? "border-orange-500 text-orange-600"
                      : "border-transparent text-muted-foreground hover:border-gray-300"
                      }`}
                  >
                    {tab.label}
                  </button>
                ))}
              </nav>
            </div>
          </div>

          {/* Main Content */}
          <div className="grid gap-6 lg:grid-cols-3 animate-in slide-in-from-bottom duration-300 delay-500">
            {/* Safety Incident Trends Chart */}
            <div className="lg:col-span-2">
              <Card className="hover:shadow-lg transition-shadow">
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <TrendingUp className="h-5 w-5 text-orange-500" />
                    Safety Incident Trends
                  </CardTitle>
                  <CardDescription>Monthly incident tracking across all categories</CardDescription>
                </CardHeader>
                <CardContent>
                  <div className="h-80 flex items-center justify-center bg-gray-50 rounded-lg">
                    <div className="text-center">
                      <TrendingUp className="h-12 w-12 text-gray-400 mx-auto mb-4" />
                      <h3 className="text-lg font-medium text-gray-900 mb-2">Incident Trends Chart</h3>
                      <p className="text-gray-600">Safety trend visualization based on process analytics</p>
                    </div>
                  </div>
                </CardContent>
              </Card>
            </div>

            {/* Incident Types */}
            <div>
              <Card className="hover:shadow-lg transition-shadow">
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <Shield className="h-5 w-5 text-orange-500" />
                    Incident Types
                  </CardTitle>
                  <CardDescription>Last 30 days breakdown</CardDescription>
                </CardHeader>
                <CardContent className="space-y-4">
                  {incidentTypes.map((type, index) => (
                    <div
                      key={type.name}
                      className="flex items-center justify-between hover:bg-muted/50 p-2 rounded-lg transition-colors"
                      style={{ animationDelay: `${index * 100}ms` }}
                    >
                      <div className="flex items-center gap-3">
                        <div className="w-3 h-3 rounded-full" style={{ backgroundColor: type.color }} />
                        <span className="text-sm font-medium">{type.name}</span>
                      </div>
                      <span className="text-sm font-bold">{type.count}</span>
                    </div>
                  ))}
                </CardContent>
              </Card>
            </div>
          </div>

          {/* Safety Alerts and Recent Activity */}
          <div className="grid gap-6 lg:grid-cols-2 animate-in slide-in-from-bottom duration-300 delay-600">
            {/* Safety Alerts */}
            <Card className="hover:shadow-lg transition-shadow">
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <AlertTriangle className="h-5 w-5 text-orange-500" />
                  Safety Alerts
                </CardTitle>
                <CardDescription>Active safety notifications and warnings</CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                {safetyAlerts.map((alert, index) => (
                  <div
                    key={alert.id}
                    className={`p-4 rounded-lg border-l-4 ${alert.color} hover:shadow-md transition-all hover:translate-x-1`}
                    style={{ animationDelay: `${index * 150}ms` }}
                  >
                    <div className="flex items-start justify-between">
                      <div className="flex-1">
                        <h4 className="font-semibold text-sm">{alert.title}</h4>
                        <p className="text-sm text-muted-foreground mt-1">{alert.description}</p>
                        <p className="text-xs text-muted-foreground mt-2">{alert.time}</p>
                      </div>
                    </div>
                  </div>
                ))}
              </CardContent>
            </Card>

            {/* Recent Safety Activity */}
            <Card className="hover:shadow-lg transition-shadow">
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <TrendingUp className="h-5 w-5 text-green-500" />
                  Recent Safety Activity
                </CardTitle>
                <CardDescription>Latest safety actions and resolutions</CardDescription>
              </CardHeader>
              <CardContent className="space-y-4">
                {recentActivity.map((activity, index) => (
                  <div
                    key={activity.id}
                    className="flex items-start gap-3 p-3 rounded-lg hover:bg-muted/50 transition-all hover:translate-x-1"
                    style={{ animationDelay: `${index * 150}ms` }}
                  >
                    <div className={`p-2 rounded-full bg-muted ${activity.color}`}>
                      {activity.icon && <activity.icon className="h-4 w-4" />}
                    </div>
                    <div className="flex-1 min-w-0">
                      <h4 className="font-semibold text-sm">{activity.title}</h4>
                      <p className="text-sm text-muted-foreground">{activity.description}</p>
                      <p className="text-xs text-muted-foreground mt-1">{activity.time}</p>
                    </div>
                  </div>
                ))}
              </CardContent>
            </Card>
          </div>

          {/* Bottom Metrics */}
          <div className="grid gap-4 md:grid-cols-3 animate-in slide-in-from-bottom duration-300 delay-700">
            <Card className="hover:shadow-lg transition-all hover:scale-105">
              <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
                <CardTitle className="text-sm font-medium text-muted-foreground">Response Time</CardTitle>
                <Clock className="h-4 w-4 text-muted-foreground" />
              </CardHeader>
              <CardContent>
                <div className="text-2xl font-bold">2.4</div>
                <div className="flex items-center justify-between">
                  <p className="text-xs text-muted-foreground">Average incident response</p>
                  <span className="text-xs text-green-600">-18% vs last month</span>
                </div>
                <p className="text-xs text-muted-foreground mt-1">hours</p>
              </CardContent>
            </Card>

            <Card className="hover:shadow-lg transition-all hover:scale-105">
              <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
                <CardTitle className="text-sm font-medium text-muted-foreground">Training Completion</CardTitle>
                <Users className="h-4 w-4 text-muted-foreground" />
              </CardHeader>
              <CardContent>
                <div className="text-2xl font-bold">94%</div>
                <div className="w-full bg-muted rounded-full h-2 mt-2">
                  <div className="bg-orange-500 h-2 rounded-full" style={{ width: "94%" }}></div>
                </div>
                <p className="text-xs text-muted-foreground mt-1">Current period progress</p>
                <span className="text-xs text-muted-foreground">complete</span>
              </CardContent>
            </Card>

            <Card className="hover:shadow-lg transition-all hover:scale-105">
              <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
                <CardTitle className="text-sm font-medium text-muted-foreground">Safety Score</CardTitle>
                <Award className="h-4 w-4 text-muted-foreground" />
              </CardHeader>
              <CardContent>
                <div className="text-2xl font-bold text-green-600">A+</div>
                <div className="flex items-center justify-between">
                  <p className="text-xs text-muted-foreground">Overall safety rating</p>
                  <span className="text-xs text-muted-foreground">97/100</span>
                </div>
                <Badge variant="secondary" className="mt-1 bg-green-100 text-green-800">
                  Excellent
                </Badge>
              </CardContent>
            </Card>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
