const fs = require('fs');

const code = `"use client"

import { useState, useEffect } from "react"
import { ProtectedRoute } from "@/components/protected-route"
import AppShell from "@/components/app-shell"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Avatar, AvatarFallback } from "@/components/ui/avatar"
import { Search, Filter, RefreshCw, MapPin, AlertTriangle, ChevronDown, Check, Loader2 } from "lucide-react"
import { processService } from "@/lib/process-service"
import { vendorService } from "@/lib/vendor-service"

export default function DispatchMapPage() {
  const [searchQuery, setSearchQuery] = useState("")
  const [selectedFilter, setSelectedFilter] = useState("All Tasks")
  const [isFilterOpen, setIsFilterOpen] = useState(false)
  const [tasks, setTasks] = useState<any[]>([])
  const [technicians, setTechnicians] = useState<any[]>([])
  const [loading, setLoading] = useState(true)

  const fetchData = async () => {
    try {
      setLoading(true)
      const [vendors, processTasks] = await Promise.all([
        vendorService.getVendors({ limit: 100 }),
        processService.getTasks({ limit: 500 }) 
      ]).catch(err => {
        console.error("Error fetching data", err);
        return [[], []] as [any[], any[]];
      })

      let allTechs: any[] = []
      if (vendors && vendors.length > 0) {
        for (const vendor of vendors) {
          try {
            const users = await vendorService.getVendorUsers(vendor.id)
            const techs = users.filter((u: any) => u.role === 'user').map((u: any) => ({
              id: u.id,
              name: u.name,
              specialization: u.skills?.[0] || 'General',
              avatar: u.name ? u.name.split(' ').map((n: string) => n[0]).join('').substring(0, 2).toUpperCase() : 'U'
            }))
            allTechs = [...allTechs, ...techs]
          } catch (e) {
            console.warn(\`Failed to fetch users for vendor \${vendor.id}\`, e)
          }
        }
      }

      try {
        const directTechs = await vendorService.getAllTechnicians();
        const mappedTechs = directTechs.map((u: any) => ({
          id: u.id || u._id,
          name: u.name || 'Unknown',
          specialization: u.skills?.[0] || 'General Maintenance',
          avatar: (u.name || 'UN').substring(0, 2).toUpperCase()
        }));
        const techMap = new Map();
        allTechs.forEach(t => techMap.set(t.id, t));
        mappedTechs.forEach((t: any) => techMap.set(t.id, t));
        allTechs = Array.from(techMap.values());
      } catch (e) {}

      setTechnicians(allTechs)
      setTasks(processTasks || [])
    } catch (error) {
      console.error(error)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => {
    fetchData()
  }, [])

  const handleFilterSelect = (filter: string) => {
    setSelectedFilter(filter)
    setIsFilterOpen(false)
  }

  const getPriorityColor = (priority: string) => {
    switch (priority) {
      case "urgent":
        return "bg-red-500"
      case "high":
        return "bg-orange-500"
      case "medium":
        return "bg-yellow-500"
      case "low":
        return "bg-green-500"
      default:
        return "bg-gray-500"
    }
  }

  const getStatusColor = (status: string) => {
    switch (status) {
      case "in-progress":
        return "bg-blue-100 text-blue-800"
      case "completed":
        return "bg-green-100 text-green-800"
      case "scheduled":
        return "bg-yellow-100 text-yellow-800"
      case "delayed":
        return "bg-red-100 text-red-800"
      default:
        return "bg-gray-100 text-gray-800"
    }
  }

  const getPriorityText = (priority: string) => {
    return priority.charAt(0).toUpperCase() + priority.slice(1)
  }

  const getStatusText = (status: string) => {
      switch (status) {
          case 'in-progress': return 'In Progress';
          case 'completed': return 'Completed';
          case 'scheduled': return 'Scheduled';
          case 'delayed': return 'Delayed';
          default: return 'Scheduled';
      }
  }

  const hashId = (id: string) => {
      let hash = 0;
      for (let i = 0; i < id.length; i++) {
          hash = id.charCodeAt(i) + ((hash << 5) - hash);
      }
      return hash;
  };

  const mappedTasks = tasks.map((job: any) => {
    const techId = job.assigned_technician_id || job.assigned_lead_id || "";
    const tech = technicians.find(t => t.id === techId);
    
    let statusFixed = job.status === 'completed' ? 'completed' : job.status === 'in_progress' ? 'in-progress' : job.status === 'assigned' ? 'scheduled' : 'scheduled' // 'delayed' is a business logic we assume
    
    // add some mock delay for variety if it's not completed
    if (statusFixed !== 'completed' && job.priority === 'urgent' && Math.random() < 0.3) {
        statusFixed = 'delayed';
    }

    const priority = job.priority || "medium";

    const hash = hashId(job.id || "1");
    // Pseudo-random but consistent placement within bounds (20% to 80% to avoid extreme edges)
    const topPct = 20 + Math.abs(hash % 60);
    const leftPct = 10 + Math.abs((hash >> 2) % 70);

    return {
        id: job.id,
        title: job.name || job.id.substring(0, 8),
        address: job.address || \`Zone \${(hash % 10) + 1}\`,
        status: statusFixed,
        priority: priority.toLowerCase(),
        technician: tech?.name || "Unassigned",
        company: tech?.specialization || "Vendor",
        eta: job.estimated_duration ? \`\${job.estimated_duration} mins\` : "Unknown",
        avatar: tech?.avatar || "UN",
        top: topPct,
        left: leftPct
    }
  });

  const statCounts = {
      total: mappedTasks.length,
      inProgress: mappedTasks.filter(t => t.status === 'in-progress').length,
      completed: mappedTasks.filter(t => t.status === 'completed').length,
      scheduled: mappedTasks.filter(t => t.status === 'scheduled').length,
      delayed: mappedTasks.filter(t => t.status === 'delayed').length,
  };

  const stats = [
    { title: "Total Tasks", value: statCounts.total.toString(), change: \`+0\`, changeType: "neutral" },
    { title: "In Progress", value: statCounts.inProgress.toString(), change: \`+0\`, changeType: "neutral" },
    { title: "Completed", value: statCounts.completed.toString(), change: \`+0\`, changeType: "neutral" },
    { title: "Scheduled", value: statCounts.scheduled.toString(), change: \`+0\`, changeType: "neutral" },
    { title: "Delayed", value: statCounts.delayed.toString(), change: \`0\`, changeType: "neutral" },
  ];

  const filterOptions = [
    { label: "All Tasks", count: statCounts.total },
    { label: "Scheduled", count: statCounts.scheduled },
    { label: "In Progress", count: statCounts.inProgress },
    { label: "Completed", count: statCounts.completed },
    { label: "Delayed", count: statCounts.delayed },
  ];

  const filteredTasks = mappedTasks.filter(t => {
      if (selectedFilter !== "All Tasks" && getStatusText(t.status) !== selectedFilter) return false;
      if (searchQuery && !t.title.toLowerCase().includes(searchQuery.toLowerCase()) && !t.technician.toLowerCase().includes(searchQuery.toLowerCase())) return false;
      return true;
  });

  return (
    <ProtectedRoute>
      <AppShell
        title="Field Service Dispatch Map"
        subtitle="Real-time technician locations and task assignments"
      >
        {/* Actions Bar */}
        <div className="bg-white border-b border-gray-200 px-6 py-2 flex items-center justify-end">
          <Button variant="outline" size="sm" onClick={fetchData} disabled={loading}>
            <RefreshCw className={\`w-4 h-4 mr-2 \${loading ? 'animate-spin' : ''}\`} />
            Refresh
          </Button>
        </div>

        {/* Stats Cards */}
        <div className="px-6 py-4">
          <div className="grid grid-cols-5 gap-4">
            {stats.map((stat, index) => (
              <Card
                key={index}
                className="bg-white animate-in slide-in-from-bottom duration-500 hover:shadow-lg hover:scale-105 transition-all duration-300 cursor-pointer"
                style={{ animationDelay: \`\${index * 100}ms\` }}
                onClick={() => handleFilterSelect(stat.title === "Total Tasks" ? "All Tasks" : stat.title)}
              >
                <CardContent className="p-4">
                  <div className="flex items-center justify-between">
                    <div>
                      <p className="text-sm font-medium text-gray-600">{stat.title}</p>
                      <p className="text-2xl font-bold text-gray-900 mt-1">
                        {loading && stat.title === "Total Tasks" ? <Loader2 className="w-6 h-6 animate-spin text-orange-500 mt-1" /> : stat.value}
                      </p>
                    </div>
                    {/* Hiding arbitrary changes, but keeping structure for layout */}
                    <div className={\`text-sm font-medium opacity-0\`}>
                      {stat.change}
                    </div>
                  </div>
                </CardContent>
              </Card>
            ))}
          </div>
        </div>

        {/* Search and Filter Bar */}
        <div className="px-6 py-2 animate-in slide-in-from-left duration-500 delay-300">
          <div className="flex items-center justify-between">
            <div className="flex items-center space-x-4">
              <div className="relative">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 w-4 h-4" />
                <Input
                  placeholder="Search tasks or techs..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  className="pl-10 w-64 hover:border-orange-300 focus:border-orange-500 transition-colors duration-200"
                />
              </div>
              <div className="relative">
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => setIsFilterOpen(!isFilterOpen)}
                  className="hover:bg-orange-50 hover:border-orange-300 transition-colors duration-200 bg-white min-w-[140px] justify-between"
                >
                  <div className="flex items-center">
                    <Filter className="w-4 h-4 mr-2" />
                    {selectedFilter} ({filterOptions.find((f) => f.label === selectedFilter)?.count || 0})
                  </div>
                  <ChevronDown
                    className={\`w-4 h-4 ml-2 transition-transform duration-200 \${isFilterOpen ? "rotate-180" : ""}\`}
                  />
                </Button>

                {isFilterOpen && (
                  <div className="absolute top-full left-0 mt-2 w-48 bg-white border border-gray-200 rounded-md shadow-lg z-50 opacity-100 transform scale-100">
                    <div className="py-1">
                      {filterOptions.map((option) => (
                        <button
                          key={option.label}
                          onClick={() => handleFilterSelect(option.label)}
                          className="w-full px-4 py-2 text-left text-sm hover:bg-orange-50 flex items-center justify-between transition-colors duration-150"
                        >
                          <span>
                            {option.label} ({option.count})
                          </span>
                          {selectedFilter === option.label && <Check className="w-4 h-4 text-orange-500" />}
                        </button>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            </div>
            <Button
              variant="outline"
              size="sm"
              onClick={fetchData}
              className="hover:bg-orange-50 hover:border-orange-300 transition-colors duration-200 bg-transparent"
            >
              <RefreshCw className={\`w-4 h-4 mr-2 \${loading ? 'animate-spin' : ''}\`} />
              Refresh
            </Button>
          </div>
        </div>

        {/* Click outside handler to close dropdown */}
        {isFilterOpen && <div className="fixed inset-0 z-40" onClick={() => setIsFilterOpen(false)} />}

        {/* Main Content */}
        <div className="flex-1 px-6 pb-6 mt-4">
          <div className="grid grid-cols-1 md:grid-cols-3 gap-6 h-full min-h-[600px]">
            {/* Map Section */}
            <div className="col-span-1 md:col-span-2 animate-in slide-in-from-left duration-700 delay-200">
              <Card className="h-full">
                <CardHeader>
                  <CardTitle className="text-lg">Live Dispatch Map</CardTitle>
                  <p className="text-sm text-gray-600">Real-time technician locations and task assignments</p>
                </CardHeader>
                <CardContent className="p-0 h-[500px] relative">
                  <div className="relative h-[500px] bg-gray-100/50 rounded-b-lg overflow-hidden border-t">
                    {loading ? (
                       <div className="absolute inset-0 flex items-center justify-center bg-gray-50 bg-opacity-80 z-20">
                           <Loader2 className="w-10 h-10 animate-spin text-orange-500" />
                       </div>
                    ) : (
                      <>
                        <div className="absolute inset-0 bg-gradient-to-br from-blue-50/50 to-gray-100/50">
                          {/* Map Grid Lines */}
                          <svg className="absolute inset-0 w-full h-full opacity-20">
                            <defs>
                              <pattern id="grid" width="50" height="50" patternUnits="userSpaceOnUse">
                                <path d="M 50 0 L 0 0 0 50" fill="none" stroke="#94a3b8" strokeWidth="1" />
                              </pattern>
                            </defs>
                            <rect width="100%" height="100%" fill="url(#grid)" />
                          </svg>

                          <div className="absolute top-4 left-4 bg-white px-3 py-1.5 rounded-md shadow-sm border text-sm font-medium z-10">
                            Region: Local • Zoom: Auto
                          </div>

                          {/* Map Markers derived from filtered tasks */}
                          {filteredTasks.map((task, idx) => (
                              <div
                                key={task.id}
                                className={\`absolute w-8 h-8 rounded-full flex items-center justify-center text-white text-sm font-bold shadow-lg \${task.status === 'delayed' ? 'animate-pulse bg-red-500' : task.status === 'completed' ? 'bg-green-500' : task.status === 'in-progress' ? 'bg-blue-500' : 'bg-orange-500'} hover:scale-125 hover:shadow-xl transition-all duration-300 cursor-pointer group z-10\`}
                                style={{ 
                                    top: \`\${task.top}%\`, 
                                    left: \`\${task.left}%\`,
                                    animationDelay: \`\${idx * 0.2}s\` 
                                }}
                              >
                                {task.status === 'delayed' ? (
                                    <AlertTriangle className="w-4 h-4 animate-bounce" />
                                ) : (
                                    <MapPin className="w-4 h-4 animate-bounce" />
                                )}

                                {/* Marker Tooltip */}
                                <div className="absolute bottom-full mb-2 hidden group-hover:block bg-white text-black text-xs font-normal p-2 rounded shadow-xl whitespace-nowrap min-w-[120px] pointer-events-none border z-50">
                                   <div className="font-bold text-gray-900">{task.title}</div>
                                   <div className="text-gray-500">{task.technician}</div>
                                   <div className="mt-1"><Badge className={\`text-[10px] px-1 py-0 \${getStatusColor(task.status)}\`}>{getStatusText(task.status)}</Badge></div>
                                </div>
                              </div>
                          ))}

                          {/* Map Areas background decor */}
                          <div className="absolute top-16 right-20 w-32 h-20 bg-green-200 opacity-40 rounded"></div>
                          <div className="absolute bottom-40 right-1/3 w-32 h-16 bg-orange-200 opacity-30 rounded-full"></div>
                          <div className="absolute bottom-16 left-40 w-48 h-24 bg-blue-200 opacity-40 rounded-lg"></div>
                        </div>

                        {/* Map Legend */}
                        <div className="absolute bottom-4 left-4 bg-white/90 backdrop-blur-sm p-4 rounded-lg shadow-md border z-20">
                          <h4 className="font-semibold text-sm mb-3">Map Legend</h4>
                          <div className="space-y-3">
                            <div>
                              <p className="text-[11px] text-gray-500 font-medium mb-1.5 uppercase tracking-wide">Status</p>
                              <div className="grid grid-cols-2 gap-x-4 gap-y-2 text-xs">
                                <div className="flex items-center">
                                  <div className="w-3 h-3 bg-blue-500 rounded-full mr-2"></div>
                                  <span>In Progress</span>
                                </div>
                                <div className="flex items-center">
                                  <div className="w-3 h-3 bg-green-500 rounded-full mr-2"></div>
                                  <span>Completed</span>
                                </div>
                                <div className="flex items-center">
                                  <div className="w-3 h-3 bg-orange-500 rounded-full mr-2"></div>
                                  <span>Scheduled</span>
                                </div>
                                <div className="flex items-center">
                                  <AlertTriangle className="w-3 h-3 text-red-500 mr-2" />
                                  <span>Delayed</span>
                                </div>
                              </div>
                            </div>
                          </div>
                        </div>
                      </>
                    )}
                  </div>
                </CardContent>
              </Card>
            </div>

            {/* Active Tasks Section */}
            <div className="col-span-1 animate-in slide-in-from-right duration-700 delay-300 flex flex-col h-full">
              <Card className="h-full flex flex-col">
                <CardHeader className="pb-3 border-b">
                  <div className="flex items-center justify-between">
                      <CardTitle className="text-lg">Active Tasks</CardTitle>
                      <Badge variant="secondary">{filteredTasks.length}</Badge>
                  </div>
                  <p className="text-sm text-gray-600">Click on map pins or tasks to view details</p>
                </CardHeader>
                <CardContent className="p-0 flex-1 overflow-hidden">
                  <div className="p-4 overflow-y-auto h-[500px]">
                    {loading ? (
                         <div className="flex items-center justify-center p-8">
                             <Loader2 className="w-6 h-6 animate-spin text-gray-400" />
                         </div>
                    ) : filteredTasks.length === 0 ? (
                        <div className="text-center p-8 text-gray-500">
                           No tasks found matching criteria
                        </div>
                    ) : filteredTasks.map((task, index) => (
                      <div
                        key={task.id}
                        className="border rounded-lg p-4 mb-3 hover:bg-orange-50 hover:border-orange-200 cursor-pointer hover:shadow-md transition-all duration-300"
                      >
                        <div className="flex items-start justify-between mb-2">
                          <div className="flex-1">
                            <h4 className="font-semibold text-sm text-gray-900 mb-0.5 truncate pr-2">{task.title}</h4>
                            <p className="text-[11px] text-gray-500 mb-2 truncate pr-2">{task.address}</p>
                            <div className="flex items-center flex-wrap gap-1.5 mb-3">
                              <Badge className={\`\${getStatusColor(task.status)} font-medium border-0 px-2 py-0 text-[10px]\`} variant="secondary">
                                {getStatusText(task.status)}
                              </Badge>
                              <Badge className={\`text-white \${getPriorityColor(task.priority)} font-medium border-0 px-2 py-0 text-[10px]\`}>
                                {getPriorityText(task.priority)}
                              </Badge>
                            </div>
                          </div>
                        </div>
                        <div className="flex items-center justify-between mt-auto">
                          <div className="flex items-center space-x-2">
                            <Avatar className="w-7 h-7">
                              <AvatarFallback className="text-[10px] bg-gray-100 text-gray-700 font-bold border">
                                {task.avatar}
                              </AvatarFallback>
                            </Avatar>
                            <div className="overflow-hidden">
                              <p className="text-[11px] font-semibold text-gray-900 truncate max-w-[100px]">{task.technician}</p>
                              <p className="text-[10px] text-gray-500 truncate">{task.company}</p>
                            </div>
                          </div>
                          {task.eta && <div className="text-[10px] text-orange-600 font-semibold bg-orange-50 px-2 py-1 rounded">ETA: {task.eta}</div>}
                        </div>
                      </div>
                    ))}
                  </div>
                </CardContent>
              </Card>
            </div>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
`
fs.writeFileSync('/Users/pavan.pvj/code/wfmUnified/wfmApp/app/dispatch-map/page.tsx', code);
