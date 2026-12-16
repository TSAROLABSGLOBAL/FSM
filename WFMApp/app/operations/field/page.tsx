"use client"

import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { MapPin, Clock, User, Phone, CheckCircle, AlertCircle, XCircle, Search, Filter, Plus } from "lucide-react"
import { ProtectedRoute } from "@/components/protected-route"

const fieldTeams = [
  {
    id: 1,
    name: "Team Alpha",
    lead: "John Smith",
    location: "Downtown District",
    status: "active",
    activeJobs: 3,
    completedToday: 5,
    phone: "+1 (555) 123-4567",
    coordinates: "40.7128, -74.0060"
  },
  {
    id: 2,
    name: "Team Beta",
    lead: "Sarah Johnson",
    location: "Industrial Zone",
    status: "on-break",
    activeJobs: 2,
    completedToday: 8,
    phone: "+1 (555) 234-5678",
    coordinates: "40.7589, -73.9851"
  },
  {
    id: 3,
    name: "Team Gamma",
    lead: "Mike Wilson",
    location: "Residential Area",
    status: "active",
    activeJobs: 4,
    completedToday: 3,
    phone: "+1 (555) 345-6789",
    coordinates: "40.7505, -73.9934"
  },
  {
    id: 4,
    name: "Team Delta",
    lead: "Lisa Brown",
    location: "Commercial District",
    status: "emergency",
    activeJobs: 1,
    completedToday: 2,
    phone: "+1 (555) 456-7890",
    coordinates: "40.7614, -73.9776"
  }
]

const getStatusColor = (status: string) => {
  switch (status) {
    case "active": return "bg-green-500"
    case "on-break": return "bg-yellow-500"
    case "emergency": return "bg-red-500"
    default: return "bg-gray-500"
  }
}

const getStatusIcon = (status: string) => {
  switch (status) {
    case "active": return <CheckCircle className="w-4 h-4" />
    case "on-break": return <Clock className="w-4 h-4" />
    case "emergency": return <AlertCircle className="w-4 h-4" />
    default: return <XCircle className="w-4 h-4" />
  }
}

export default function FieldOperationsPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Field Operations" subtitle="Monitor and manage field teams in real-time">
        <div className="animate-fade-in">
          <div className="flex items-center justify-end mb-6 animate-slide-up">
            <div className="flex gap-2">
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.1s" }}>
                <Filter className="w-4 h-4 mr-2" />
                Filter
              </Button>
              <Button className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
                <Plus className="w-4 h-4 mr-2" />
                Deploy Team
              </Button>
            </div>
          </div>

          <div className="grid gap-6 animate-fade-in-up" style={{ animationDelay: "0.1s" }}>
            {/* Search and Filters */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Search className="w-5 h-5" />
                  Team Search & Overview
                </CardTitle>
              </CardHeader>
              <CardContent>
                <div className="flex gap-4 mb-4">
                  <div className="flex-1">
                    <Input placeholder="Search teams by name, location, or lead..." className="w-full" />
                  </div>
                  <Button variant="outline">Search</Button>
                </div>
                <div className="grid grid-cols-4 gap-4 text-center">
                  <div className="animate-float" style={{ animationDelay: "0.5s" }}>
                    <div className="text-2xl font-bold text-green-600">4</div>
                    <div className="text-sm text-muted-foreground">Active Teams</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.7s" }}>
                    <div className="text-2xl font-bold text-blue-600">10</div>
                    <div className="text-sm text-muted-foreground">Active Jobs</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.9s" }}>
                    <div className="text-2xl font-bold text-purple-600">18</div>
                    <div className="text-sm text-muted-foreground">Completed Today</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.1s" }}>
                    <div className="text-2xl font-bold text-orange-600">92%</div>
                    <div className="text-sm text-muted-foreground">Efficiency Rate</div>
                  </div>
                </div>
              </CardContent>
            </Card>

            {/* Field Teams Grid */}
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-6">
              {fieldTeams.map((team, index) => (
                <Card key={team.id} className="animate-fade-in-up hover:shadow-lg transition-all duration-300 group" style={{ animationDelay: `${0.3 + index * 0.1}s` }}>
                  <CardHeader className="pb-3">
                    <div className="flex items-center justify-between">
                      <CardTitle className="text-lg font-semibold group-hover:text-primary transition-colors">
                        {team.name}
                      </CardTitle>
                      <div className="flex items-center gap-2">
                        <div className={`w-3 h-3 rounded-full ${getStatusColor(team.status)} animate-pulse`}></div>
                        {getStatusIcon(team.status)}
                      </div>
                    </div>
                    <CardDescription className="flex items-center gap-1">
                      <User className="w-4 h-4" />
                      Lead: {team.lead}
                    </CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-3">
                    <div className="flex items-center gap-2 text-sm">
                      <MapPin className="w-4 h-4 text-blue-500" />
                      <span>{team.location}</span>
                    </div>
                    <div className="flex items-center gap-2 text-sm">
                      <Phone className="w-4 h-4 text-green-500" />
                      <span>{team.phone}</span>
                    </div>

                    <div className="grid grid-cols-2 gap-3 pt-3">
                      <div className="text-center">
                        <div className="text-xl font-bold text-blue-600 animate-float" style={{ animationDelay: `${1 + index * 0.1}s` }}>
                          {team.activeJobs}
                        </div>
                        <div className="text-xs text-muted-foreground">Active Jobs</div>
                      </div>
                      <div className="text-center">
                        <div className="text-xl font-bold text-green-600 animate-float-reverse" style={{ animationDelay: `${1.2 + index * 0.1}s` }}>
                          {team.completedToday}
                        </div>
                        <div className="text-xs text-muted-foreground">Completed</div>
                      </div>
                    </div>

                    <Badge
                      variant={team.status === "active" ? "default" : team.status === "emergency" ? "destructive" : "secondary"}
                      className="w-full justify-center capitalize animate-pulse-glow"
                      style={{ animationDelay: `${1.5 + index * 0.1}s` }}
                    >
                      {team.status.replace("-", " ")}
                    </Badge>

                    <div className="flex gap-2 pt-2">
                      <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                        Track
                      </Button>
                      <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                        Contact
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
