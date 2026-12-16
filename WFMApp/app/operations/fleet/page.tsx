"use client"

import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Progress } from "@/components/ui/progress"
import { Truck, Fuel, MapPin, Wrench, Clock, AlertTriangle, CheckCircle, Search, Filter, Plus, Calendar } from "lucide-react"
import { ProtectedRoute } from "@/components/protected-route"

const vehicles = [
  {
    id: "VH001",
    type: "Service Van",
    model: "Ford Transit 2023",
    driver: "John Smith",
    status: "active",
    location: "Downtown District",
    fuelLevel: 85,
    mileage: 45230,
    lastService: "2024-01-15",
    nextService: "2024-04-15",
    currentJob: "Installation #4521",
    efficiency: 92
  },
  {
    id: "VH002",
    type: "Utility Truck",
    model: "Chevrolet Silverado 2022",
    driver: "Sarah Johnson",
    status: "maintenance",
    location: "Service Center",
    fuelLevel: 45,
    mileage: 67890,
    lastService: "2024-02-01",
    nextService: "2024-05-01",
    currentJob: null,
    efficiency: 88
  },
  {
    id: "VH003",
    type: "Emergency Vehicle",
    model: "Ram ProMaster 2023",
    driver: "Mike Wilson",
    status: "emergency",
    location: "Industrial Zone",
    fuelLevel: 70,
    mileage: 32100,
    lastService: "2024-01-20",
    nextService: "2024-04-20",
    currentJob: "Emergency Repair #9876",
    efficiency: 95
  },
  {
    id: "VH004",
    type: "Service Van",
    model: "Mercedes Sprinter 2023",
    driver: "Lisa Brown",
    status: "returning",
    location: "En Route to Base",
    fuelLevel: 30,
    mileage: 28450,
    lastService: "2024-02-10",
    nextService: "2024-05-10",
    currentJob: "Completed Maintenance #3344",
    efficiency: 89
  }
]

const getStatusColor = (status: string) => {
  switch (status) {
    case "active": return "bg-green-500"
    case "maintenance": return "bg-yellow-500"
    case "emergency": return "bg-red-500"
    case "returning": return "bg-blue-500"
    default: return "bg-gray-500"
  }
}

const getStatusIcon = (status: string) => {
  switch (status) {
    case "active": return <CheckCircle className="w-4 h-4" />
    case "maintenance": return <Wrench className="w-4 h-4" />
    case "emergency": return <AlertTriangle className="w-4 h-4" />
    case "returning": return <Clock className="w-4 h-4" />
    default: return <Truck className="w-4 h-4" />
  }
}

const getFuelColor = (level: number) => {
  if (level > 50) return "bg-green-500"
  if (level > 25) return "bg-yellow-500"
  return "bg-red-500"
}

export default function FleetManagementPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Fleet Management" subtitle="Monitor vehicle status, fuel levels, and maintenance schedules">
        <div className="animate-fade-in">
          <div className="flex items-center justify-end mb-6 animate-slide-up">
            <div className="flex gap-2">
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.1s" }}>
                <Filter className="w-4 h-4 mr-2" />
                Filter
              </Button>
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
                <Calendar className="w-4 h-4 mr-2" />
                Schedule
              </Button>
              <Button className="animate-fade-in" style={{ animationDelay: "0.3s" }}>
                <Plus className="w-4 h-4 mr-2" />
                Add Vehicle
              </Button>
            </div>
          </div>

          <div className="grid gap-6 animate-fade-in-up" style={{ animationDelay: "0.1s" }}>
            {/* Fleet Overview */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Truck className="w-5 h-5" />
                  Fleet Overview
                </CardTitle>
              </CardHeader>
              <CardContent>
                <div className="flex gap-4 mb-4">
                  <div className="flex-1">
                    <Input placeholder="Search vehicles by ID, driver, or location..." className="w-full" />
                  </div>
                  <Button variant="outline">Search</Button>
                </div>
                <div className="grid grid-cols-5 gap-4 text-center">
                  <div className="animate-float" style={{ animationDelay: "0.5s" }}>
                    <div className="text-2xl font-bold text-green-600">3</div>
                    <div className="text-sm text-muted-foreground">Active</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.7s" }}>
                    <div className="text-2xl font-bold text-yellow-600">1</div>
                    <div className="text-sm text-muted-foreground">Maintenance</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.9s" }}>
                    <div className="text-2xl font-bold text-blue-600">58%</div>
                    <div className="text-sm text-muted-foreground">Avg Fuel</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.1s" }}>
                    <div className="text-2xl font-bold text-purple-600">91%</div>
                    <div className="text-sm text-muted-foreground">Efficiency</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.3s" }}>
                    <div className="text-2xl font-bold text-orange-600">43.4k</div>
                    <div className="text-sm text-muted-foreground">Total Miles</div>
                  </div>
                </div>
              </CardContent>
            </Card>

            {/* Vehicle Grid */}
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
              {vehicles.map((vehicle, index) => (
                <Card key={vehicle.id} className="animate-fade-in-up hover:shadow-lg transition-all duration-300 group" style={{ animationDelay: `${0.3 + index * 0.1}s` }}>
                  <CardHeader className="pb-3">
                    <div className="flex items-center justify-between">
                      <div>
                        <CardTitle className="text-lg font-semibold group-hover:text-primary transition-colors">
                          {vehicle.id} - {vehicle.type}
                        </CardTitle>
                        <CardDescription>{vehicle.model}</CardDescription>
                      </div>
                      <div className="flex items-center gap-2">
                        <div className={`w-3 h-3 rounded-full ${getStatusColor(vehicle.status)} animate-pulse`}></div>
                        {getStatusIcon(vehicle.status)}
                      </div>
                    </div>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    <div className="grid grid-cols-2 gap-4 text-sm">
                      <div className="flex items-center gap-2">
                        <MapPin className="w-4 h-4 text-blue-500" />
                        <span className="truncate">{vehicle.location}</span>
                      </div>
                      <div className="flex items-center gap-2">
                        <span>Driver: {vehicle.driver}</span>
                      </div>
                    </div>

                    {/* Fuel Level */}
                    <div className="space-y-2">
                      <div className="flex items-center justify-between text-sm">
                        <span className="flex items-center gap-1">
                          <Fuel className="w-4 h-4" />
                          Fuel Level
                        </span>
                        <span className="font-medium">{vehicle.fuelLevel}%</span>
                      </div>
                      <Progress
                        value={vehicle.fuelLevel}
                        className="h-2 animate-fade-in"
                        style={{ animationDelay: `${1 + index * 0.1}s` }}
                      />
                    </div>

                    {/* Efficiency */}
                    <div className="space-y-2">
                      <div className="flex items-center justify-between text-sm">
                        <span>Efficiency</span>
                        <span className="font-medium">{vehicle.efficiency}%</span>
                      </div>
                      <Progress
                        value={vehicle.efficiency}
                        className="h-2 animate-fade-in"
                        style={{ animationDelay: `${1.2 + index * 0.1}s` }}
                      />
                    </div>

                    {/* Vehicle Stats */}
                    <div className="grid grid-cols-3 gap-3 pt-3 text-center">
                      <div className="animate-float" style={{ animationDelay: `${1.5 + index * 0.1}s` }}>
                        <div className="text-lg font-bold text-blue-600">{vehicle.mileage.toLocaleString()}</div>
                        <div className="text-xs text-muted-foreground">Miles</div>
                      </div>
                      <div className="animate-float-reverse" style={{ animationDelay: `${1.7 + index * 0.1}s` }}>
                        <div className="text-lg font-bold text-green-600">{vehicle.lastService}</div>
                        <div className="text-xs text-muted-foreground">Last Service</div>
                      </div>
                      <div className="animate-float" style={{ animationDelay: `${1.9 + index * 0.1}s` }}>
                        <div className="text-lg font-bold text-orange-600">{vehicle.nextService}</div>
                        <div className="text-xs text-muted-foreground">Next Service</div>
                      </div>
                    </div>

                    {/* Current Job */}
                    {vehicle.currentJob && (
                      <div className="p-3 bg-muted rounded-md">
                        <div className="text-sm font-medium">Current Job:</div>
                        <div className="text-sm text-muted-foreground">{vehicle.currentJob}</div>
                      </div>
                    )}

                    <Badge
                      variant={vehicle.status === "active" ? "default" : vehicle.status === "emergency" ? "destructive" : "secondary"}
                      className="w-full justify-center capitalize animate-pulse-glow"
                      style={{ animationDelay: `${2 + index * 0.1}s` }}
                    >
                      {vehicle.status}
                    </Badge>

                    <div className="flex gap-2 pt-2">
                      <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                        Track
                      </Button>
                      <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                        Maintenance
                      </Button>
                      <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                        Details
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              ))}
            </div>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
