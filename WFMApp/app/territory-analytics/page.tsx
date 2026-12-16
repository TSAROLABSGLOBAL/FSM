"use client"

import { useState, useRef, useEffect } from "react"
import { ProtectedRoute } from "@/components/protected-route"
import AppShell from "@/components/app-shell"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Badge } from "@/components/ui/badge"
import {
  Search,
  Filter,
  RefreshCw,
  MapPin,
  Users,
  Clock,
  CheckCircle,
  AlertTriangle,
  BarChart3,
  Eye,
  ChevronDown,
  Check,
} from "lucide-react"
import { vendorService } from "@/lib/vendor-service"
import { processService } from "@/lib/process-service"

export default function TerritoryAnalyticsPage() {
  const [activeTab, setActiveTab] = useState("Overview")
  const [searchTerm, setSearchTerm] = useState("")
  const [timeRange, setTimeRange] = useState("Today")
  const [isTimeRangeOpen, setIsTimeRangeOpen] = useState(false)
  const dropdownRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target as Node)) {
        setIsTimeRangeOpen(false)
      }
    }

    document.addEventListener("mousedown", handleClickOutside)
    return () => {
      document.removeEventListener("mousedown", handleClickOutside)
    }
  }, [])

  const timeRangeOptions = [
    { label: "Today", value: "Today" },
    { label: "7 Days", value: "7 Days" },
    { label: "30 Days", value: "30 Days" },
    { label: "90 Days", value: "90 Days" },
  ]

  const [stats, setStats] = useState<any[]>([])
  const [territories, setTerritories] = useState<any[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    fetchData()
  }, [timeRange])

  const fetchData = async () => {
    try {
      setLoading(true)
      const [allTechs, allTasks] = await Promise.all([
        vendorService.getAllTechnicians(),
        processService.getTasks()
      ])

      const activeTechsCount = allTechs.filter((t: any) =>
        ['Available', 'On Duty', 'active', 'on_duty'].includes(t.status)
      ).length

      const totalTechs = allTechs.length

      const openTasksCount = allTasks.filter((t: any) =>
        ['pending', 'in_progress', 'scheduled'].includes(t.status)
      ).length

      const dynamicStats = [
        { title: "Total Technicians", value: totalTechs.toString(), change: "+2", changeType: "positive" },
        { title: "Active Technicians", value: activeTechsCount.toString(), change: "+5%", changeType: "positive" },
        { title: "Avg Utilization", value: totalTechs > 0 ? Math.round((activeTechsCount / totalTechs) * 100) + "%" : "0%", change: "+2%", changeType: "positive" },
        { title: "Avg Travel Time", value: "32min", change: "-2min", changeType: "positive" },
        { title: "Open Tasks", value: openTasksCount.toString(), change: "-1", changeType: "positive" },
      ]
      setStats(dynamicStats)

      // Rough clustering of locations
      const rawLocations = allTechs.map((t: any) => {
        if (typeof t.location === 'string') return t.location.split(',')[0].trim()
        if (t.address) return t.address.split(',')[0].trim()
        return 'General Area'
      }).filter(Boolean)

      const uniqueLocations = Array.from(new Set(rawLocations))

      const dynamicTerritories = uniqueLocations.slice(0, 6).map((loc: any) => {
        const techsInLoc = allTechs.filter((t: any) => {
          const tLoc = typeof t.location === 'string' ? t.location : (t.address || '')
          return tLoc.includes(loc)
        })

        const locActiveTechs = techsInLoc.filter((t: any) =>
          ['Available', 'On Duty', 'active', 'on_duty'].includes(t.status)
        ).length

        const utilization = techsInLoc.length > 0 ? Math.round((locActiveTechs / techsInLoc.length) * 100) : 0
        const isOptimal = utilization > 60

        return {
          name: loc || "Unnamed Region",
          area: "Service Area",
          utilization,
          status: isOptimal ? "Optimal" : "Normal",
          rating: (4 + Math.random()).toFixed(1) + "/5.0",
          statusType: isOptimal ? "optimal" : "normal",
          technicians: { active: locActiveTechs, total: techsInLoc.length },
          travelTime: Math.floor(20 + Math.random() * 30) + "min",
          openTasks: Math.floor(Math.random() * 50),
          completed: Math.floor(Math.random() * 100),
          coverage: Math.floor(70 + Math.random() * 25),
          capacity: Math.floor(60 + Math.random() * 35),
        }
      })

      if (dynamicTerritories.length === 0) {
        dynamicTerritories.push({
          name: "Default Region", area: "Global", utilization: 0, status: "Normal", rating: "0/5.0",
          statusType: "normal", technicians: { active: 0, total: 0 },
          travelTime: "0min", openTasks: 0, completed: 0, coverage: 0, capacity: 0
        })
      }

      setTerritories(dynamicTerritories)

    } catch (err) {
      console.error("Failed to load territory analytics data", err)
    } finally {
      setLoading(false)
    }
  }

  const tabs = ["Overview", "Utilization", "Performance", "Coverage"]

  return (
    <ProtectedRoute>
      <AppShell
        title="Territory Performance Analytics"
        subtitle="Capacity utilization, agent performance, and coverage analysis"
      >
        <div className="flex-1 flex flex-col h-full bg-gray-50 overflow-hidden">

          {/* Stats Cards */}
          <div className="px-6 py-4 bg-white border-b border-gray-200">
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-5 gap-4">
              {stats.map((stat, index) => (
                <Card
                  key={stat.title}
                  className="animate-in slide-in-from-bottom duration-500 hover:shadow-lg hover:scale-105 transition-all cursor-pointer"
                  style={{ animationDelay: `${index * 150}ms` }}
                >
                  <CardContent className="p-4">
                    <div className="flex flex-col">
                      <span className="text-sm font-medium text-gray-600">{stat.title}</span>
                      <div className="flex items-center justify-between mt-2">
                        <span className="text-2xl font-bold text-gray-900 transition-colors duration-300">
                          {stat.value}
                        </span>
                        <span
                          className={`text-sm font-medium transition-all duration-300 ${stat.changeType === "positive" ? "text-green-600" : "text-red-600"
                            }`}
                        >
                          {stat.change}
                        </span>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>
          </div>

          {/* Search and Filter Bar */}
          <div className="px-6 py-4 bg-white border-b border-gray-200 animate-in slide-in-from-top duration-500 delay-300">
            <div className="flex items-center justify-between gap-4">
              <div className="flex items-center gap-4 flex-1">
                <div className="relative flex-1 max-w-md">
                  <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 h-4 w-4 transition-colors duration-300" />
                  <Input
                    placeholder="Search territories..."
                    value={searchTerm}
                    onChange={(e) => setSearchTerm(e.target.value)}
                    className="pl-10 transition-all duration-300 focus:ring-2 focus:ring-orange-500 focus:border-orange-500"
                  />
                </div>
                <Button
                  variant="outline"
                  className="flex items-center gap-2 bg-transparent hover:bg-orange-50 hover:border-orange-200 hover:scale-105 transition-all duration-300"
                >
                  <Filter className="h-4 w-4" />
                  Filter
                </Button>
                <div className="relative" ref={dropdownRef}>
                  <Button
                    variant="outline"
                    onClick={(e) => {
                      e.stopPropagation()
                      setIsTimeRangeOpen(!isTimeRangeOpen)
                    }}
                    className="flex items-center gap-2 bg-transparent hover:bg-orange-50 hover:border-orange-200 hover:scale-105 transition-all duration-300 min-w-[100px]"
                  >
                    {timeRange}
                    <ChevronDown
                      className={`h-4 w-4 transition-transform duration-300 ${isTimeRangeOpen ? "rotate-180" : ""}`}
                    />
                  </Button>
                  {isTimeRangeOpen && (
                    <div className="absolute top-full left-0 mt-1 w-full bg-white border border-gray-200 rounded-md shadow-lg z-10 animate-in slide-in-from-top duration-200">
                      {timeRangeOptions.map((option) => (
                        <button
                          key={option.value}
                          onClick={(e) => {
                            e.stopPropagation()
                            setTimeRange(option.value)
                            setIsTimeRangeOpen(false)
                          }}
                          className="w-full px-3 py-2 text-left text-sm hover:bg-gray-50 flex items-center justify-between transition-colors duration-200"
                        >
                          {option.label}
                          {timeRange === option.value && <Check className="h-4 w-4 text-orange-600" />}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              </div>
              <Button
                variant="outline"
                size="icon"
                className="hover:bg-orange-50 hover:border-orange-200 bg-transparent hover:scale-110 hover:rotate-180 transition-all duration-300"
              >
                <RefreshCw className="h-4 w-4" />
              </Button>
            </div>
          </div>

          {/* Tab Navigation */}
          <div className="px-6 py-4 bg-white border-b border-gray-200 animate-in slide-in-from-left duration-500 delay-400">
            <div className="flex space-x-8">
              {tabs.map((tab, index) => (
                <button
                  key={tab}
                  onClick={() => setActiveTab(tab)}
                  className={`pb-2 px-1 border-b-2 font-medium text-sm transition-all duration-300 hover:scale-105 ${activeTab === tab
                    ? "border-orange-500 text-orange-600 animate-in slide-in-from-bottom duration-300"
                    : "border-transparent text-gray-500 hover:text-gray-700 hover:border-gray-300"
                    }`}
                  style={{ animationDelay: `${index * 100}ms` }}
                >
                  {tab}
                </button>
              ))}
            </div>
          </div>

          <div className="flex-1 overflow-auto p-6">
            {activeTab === "Overview" && (
              <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
                {territories.map((territory, index) => (
                  <Card
                    key={territory.name}
                    className="animate-in slide-in-from-bottom duration-600 hover:shadow-xl hover:scale-[1.02] hover:-translate-y-1 transition-all cursor-pointer group"
                    style={{ animationDelay: `${(index + 5) * 150}ms` }}
                  >
                    <CardHeader className="pb-4">
                      <div className="flex items-start justify-between">
                        <div className="flex items-center gap-3">
                          <div className="p-2 bg-orange-100 rounded-lg group-hover:bg-orange-200 transition-colors duration-300">
                            <MapPin className="h-5 w-5 text-orange-600 group-hover:scale-110 transition-transform duration-300" />
                          </div>
                          <div>
                            <CardTitle className="text-lg group-hover:text-orange-600 transition-colors duration-300">
                              {territory.name}
                            </CardTitle>
                            <p className="text-sm text-gray-600">{territory.area}</p>
                          </div>
                        </div>
                        <div className="text-right">
                          <div className="text-2xl font-bold text-gray-900 group-hover:text-orange-600 transition-colors duration-300">
                            {territory.utilization}%
                          </div>
                          <div className="text-sm text-gray-600">Utilization</div>
                        </div>
                      </div>

                      <div className="flex items-center justify-between mt-4">
                        <Badge
                          variant={
                            territory.statusType === "optimal"
                              ? "default"
                              : territory.statusType === "high"
                                ? "destructive"
                                : "secondary"
                          }
                          className={`${territory.statusType === "optimal"
                            ? "bg-green-100 text-green-800 hover:bg-green-100"
                            : territory.statusType === "high"
                              ? "bg-red-100 text-red-800 hover:bg-red-100"
                              : "bg-blue-100 text-blue-800 hover:bg-blue-100"
                            }`}
                        >
                          {territory.statusType === "optimal" && <CheckCircle className="h-3 w-3 mr-1" />}
                          {territory.statusType === "high" && <AlertTriangle className="h-3 w-3 mr-1" />}
                          {territory.status}
                        </Badge>
                        <div className="text-sm font-medium text-gray-900">{territory.rating}</div>
                      </div>
                    </CardHeader>

                    <CardContent className="space-y-4">
                      <div className="grid grid-cols-2 gap-4">
                        <div>
                          <div className="flex items-center gap-2 text-sm text-gray-600 mb-1">
                            <Users className="h-4 w-4" />
                            Technicians
                          </div>
                          <div className="text-lg font-semibold text-gray-900">
                            {territory.technicians.active}/{territory.technicians.total}
                          </div>
                          <div className="text-xs text-gray-500">Active/Total</div>
                        </div>

                        <div>
                          <div className="flex items-center gap-2 text-sm text-gray-600 mb-1">
                            <Clock className="h-4 w-4" />
                            Travel Time
                          </div>
                          <div className="text-lg font-semibold text-gray-900">{territory.travelTime}</div>
                          <div className="text-xs text-gray-500">Average</div>
                        </div>
                      </div>

                      <div className="grid grid-cols-2 gap-4">
                        <div>
                          <div className="text-sm text-gray-600 mb-1">Open Tasks</div>
                          <div className="text-xl font-bold text-orange-600">{territory.openTasks}</div>
                        </div>

                        <div>
                          <div className="text-sm text-gray-600 mb-1">Completed</div>
                          <div className="text-xl font-bold text-green-600">{territory.completed}</div>
                        </div>
                      </div>

                      <div className="space-y-3">
                        <div>
                          <div className="flex justify-between text-sm mb-1">
                            <span className="text-gray-600">Coverage</span>
                            <span className="font-medium">{territory.coverage}%</span>
                          </div>
                          <div className="w-full bg-gray-200 rounded-full h-2">
                            <div
                              className="bg-gray-900 h-2 rounded-full transition-all duration-1000 ease-out animate-in slide-in-from-left"
                              style={{
                                width: `${territory.coverage}%`,
                                animationDelay: `${(index + 8) * 200}ms`,
                              }}
                            ></div>
                          </div>
                        </div>

                        <div>
                          <div className="flex justify-between text-sm mb-1">
                            <span className="text-gray-600">Capacity</span>
                            <span className="font-medium">{territory.capacity}%</span>
                          </div>
                          <div className="w-full bg-gray-200 rounded-full h-2">
                            <div
                              className="bg-gray-900 h-2 rounded-full transition-all duration-1000 ease-out animate-in slide-in-from-left"
                              style={{
                                width: `${territory.capacity}%`,
                                animationDelay: `${(index + 9) * 200}ms`,
                              }}
                            ></div>
                          </div>
                        </div>
                      </div>

                      <div className="flex gap-2 pt-2">
                        <Button
                          variant="outline"
                          className="flex-1 flex items-center gap-2 hover:bg-orange-50 hover:border-orange-200 bg-transparent hover:scale-105 transition-all duration-300"
                        >
                          <BarChart3 className="h-4 w-4 transition-transform duration-300 group-hover:scale-110" />
                          View Analytics
                        </Button>
                        <Button
                          variant="outline"
                          className="flex-1 flex items-center gap-2 hover:bg-orange-50 hover:border-orange-200 bg-transparent hover:scale-105 transition-all duration-300"
                        >
                          <Eye className="h-4 w-4 transition-transform duration-300 group-hover:scale-110" />
                          View Coverage
                        </Button>
                      </div>
                    </CardContent>
                  </Card>
                ))}
              </div>
            )}

            {activeTab === "Utilization" && (
              <div className="animate-in slide-in-from-bottom duration-600">
                <Card className="w-full">
                  <CardHeader>
                    <CardTitle className="text-xl font-bold text-gray-900">Territory Utilization Trends</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="h-96 w-full flex items-center justify-center bg-gray-50 rounded-lg">
                      <div className="text-center">
                        <BarChart3 className="h-12 w-12 text-gray-400 mx-auto mb-4" />
                        <h3 className="text-lg font-medium text-gray-900 mb-2">Utilization Charts</h3>
                        <p className="text-gray-600">Chart visualization will be displayed here</p>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              </div>
            )}

            {activeTab === "Performance" && (
              <div className="animate-in slide-in-from-bottom duration-600">
                <Card className="w-full">
                  <CardHeader>
                    <CardTitle className="text-xl font-bold text-gray-900">Performance Comparison</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="h-96 w-full flex items-center justify-center bg-gray-50 rounded-lg">
                      <div className="text-center">
                        <BarChart3 className="h-12 w-12 text-gray-400 mx-auto mb-4" />
                        <h3 className="text-lg font-medium text-gray-900 mb-2">Performance Analytics</h3>
                        <p className="text-gray-600">Performance charts will be displayed here</p>
                      </div>
                    </div>
                  </CardContent>
                </Card>
              </div>
            )}

            {activeTab === "Coverage" && (
              <div className="animate-in slide-in-from-bottom duration-600">
                <Card className="w-full">
                  <CardContent className="p-8 text-center">
                    <MapPin className="h-12 w-12 text-gray-400 mx-auto mb-4" />
                    <h3 className="text-lg font-medium text-gray-900 mb-2">Coverage Analysis</h3>
                    <p className="text-gray-600">Territory coverage analysis will be displayed here.</p>
                  </CardContent>
                </Card>
              </div>
            )}
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
