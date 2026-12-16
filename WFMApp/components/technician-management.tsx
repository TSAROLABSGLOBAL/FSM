"use client"

import { useState, useEffect } from "react"
import { Card, CardContent } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from "@/components/ui/dialog"
import {
  Users,
  User,
  Phone,
  Mail,
  Clock,
  MessageCircle,
  MapPin,
  Filter,
  Wrench,
  UserCheck,
  UserX,
  Briefcase,
  Star,
  RefreshCw,
  Award,
  Grid,
  List
} from "lucide-react"
import { useAuth } from "../contexts/auth-context"
import { vendorService } from "@/lib/vendor-service"

interface Technician {
  id: string
  name: string
  specialization: string
  phone: string
  email: string
  shift: string
  languages: string[]
  location: string
  status: "Available" | "On Duty" | "On Leave" | string
  avatar: string
  skills: string[]
  experience_years: number
}

export default function TechnicianManagement() {
  const { user } = useAuth()
  const [skillFilter, setSkillFilter] = useState("Select Skill")
  const [proximityFilter, setProximityFilter] = useState("Select Proximity")
  const [shiftFilter, setShiftFilter] = useState("Select Shift")

  const [technicians, setTechnicians] = useState<Technician[]>([])
  const [loading, setLoading] = useState(true)
  const [selectedTech, setSelectedTech] = useState<Technician | null>(null)
  const [isProfileOpen, setIsProfileOpen] = useState(false)
  const [viewMode, setViewMode] = useState<"grid" | "table">("grid")

  useEffect(() => {
    fetchTechnicians()
  }, [])

  const fetchTechnicians = async () => {
    try {
      setLoading(true)
      const data = await vendorService.getAllTechnicians()
      const mappedTechs: Technician[] = data.map((t: any) => ({
        id: t.id || t._id,
        name: t.name || 'Unknown',
        specialization: t.skills?.[0] || 'General Maintenance',
        phone: t.phone || 'N/A',
        email: t.email || 'N/A',
        shift: t.shift || (t.availability?.type === 'part-time' ? 'Night Shift' : 'Day Shift'),
        languages: t.languages || ['English'],
        location: t.location?.lat
          ? `${t.location.lat}, ${t.location.lng ?? t.location.lon ?? ""}`
          : (t.address || "Unknown, USA"),
        status: ['Available', 'On Duty', 'On Leave'].includes(t.status) ? t.status : 'Available',
        avatar: (t.name || 'UN').substring(0, 2).toUpperCase(),
        skills: t.skills || [],
        experience_years: t.experience_years || Math.floor(Math.random() * 10) + 1
      }))
      setTechnicians(mappedTechs)
    } catch (error) {
      console.error("Failed to fetch technicians:", error)
    } finally {
      setLoading(false)
    }
  }

  const getStatusColor = (status: string) => {
    switch (status) {
      case "Available":
        return "bg-green-100 text-green-800 border-green-200"
      case "On Duty":
        return "bg-orange-100 text-orange-800 border-orange-200"
      case "On Leave":
        return "bg-gray-100 text-gray-700 border-gray-200"
      default:
        return "bg-gray-100 text-gray-800 border-gray-200"
    }
  }

  const getStatusCounts = () => {
    const available = technicians.filter((t) => t.status === "Available" || t.status === "available").length
    const onDuty = technicians.filter((t) => t.status === "On Duty" || t.status === "on_duty").length
    const onLeave = technicians.filter((t) => t.status === "On Leave" || t.status === "on_leave").length
    return { available, onDuty, onLeave }
  }

  const statusCounts = getStatusCounts()

  const filteredTechnicians = technicians.filter((tech) => {
    if (skillFilter !== "Select Skill" && !tech.specialization.toLowerCase().includes(skillFilter.toLowerCase())) {
      return false
    }
    if (
      proximityFilter !== "Select Proximity" &&
      !tech.location.toLowerCase().includes(proximityFilter.toLowerCase())
    ) {
      return false
    }
    if (shiftFilter !== "Select Shift" && tech.shift !== shiftFilter) {
      return false
    }
    return true
  })

  // Derive unique skills, locations, shifts from dynamic data for filters
  const uniqueSkills = Array.from(new Set(technicians.map(t => t.specialization))).filter(Boolean)
  const uniqueLocations = Array.from(new Set(technicians.map(t => t.location?.split(',')[0].trim()))).filter(Boolean)
  const uniqueShifts = Array.from(new Set(technicians.map(t => t.shift))).filter(Boolean)

  const handleViewProfile = (tech: Technician) => {
    setSelectedTech(tech)
    setIsProfileOpen(true)
  }

  return (
    <div>
      <div className="p-0 md:p-2 lg:p-4 animate-fade-in">
        <div className="mb-8 flex justify-between items-center">
          <div>
            <h2 className="text-xl font-semibold text-gray-900 mb-2">Technician Management</h2>
            <p className="text-gray-600">Manage and Assign Field Technicians</p>
          </div>
          <div className="flex items-center gap-2 text-primary">
            <Button onClick={fetchTechnicians} variant="outline" className="gap-2">
              <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} /> Refresh
            </Button>
            <div className="flex border rounded-md ml-4">
              <Button
                variant={viewMode === "grid" ? "secondary" : "ghost"}
                size="sm"
                className="rounded-none rounded-l-md px-3"
                onClick={() => setViewMode("grid")}
              >
                <Grid className="w-4 h-4" />
              </Button>
              <Button
                variant={viewMode === "table" ? "secondary" : "ghost"}
                size="sm"
                className="rounded-none rounded-r-md px-3 border-l"
                onClick={() => setViewMode("table")}
              >
                <List className="w-4 h-4" />
              </Button>
            </div>
          </div>
        </div>

        {/* Status Cards */}
        <div className="grid grid-cols-1 md:grid-cols-3 gap-6 mb-8">
          <Card className="border border-gray-200 hover:shadow-lg transition-all duration-300">
            <CardContent className="p-6">
              <div className="flex items-center gap-4">
                <div className="w-12 h-12 bg-green-100 rounded-full flex items-center justify-center">
                  <UserCheck className="w-6 h-6 text-green-600" />
                </div>
                <div>
                  <p className="text-2xl font-bold text-gray-900">{statusCounts.available}</p>
                  <p className="text-sm text-gray-600">Available</p>
                </div>
              </div>
            </CardContent>
          </Card>

          <Card className="border border-gray-200 hover:shadow-lg transition-all duration-300">
            <CardContent className="p-6">
              <div className="flex items-center gap-4">
                <div className="w-12 h-12 bg-orange-100 rounded-full flex items-center justify-center">
                  <Users className="w-6 h-6 text-orange-600" />
                </div>
                <div>
                  <p className="text-2xl font-bold text-gray-900">{statusCounts.onDuty}</p>
                  <p className="text-sm text-gray-600">On Duty</p>
                </div>
              </div>
            </CardContent>
          </Card>

          <Card className="border border-gray-200 hover:shadow-lg transition-all duration-300">
            <CardContent className="p-6">
              <div className="flex items-center gap-4">
                <div className="w-12 h-12 bg-gray-100 rounded-full flex items-center justify-center">
                  <UserX className="w-6 h-6 text-gray-600" />
                </div>
                <div>
                  <p className="text-2xl font-bold text-gray-900">{statusCounts.onLeave}</p>
                  <p className="text-sm text-gray-600">On Leave</p>
                </div>
              </div>
            </CardContent>
          </Card>
        </div>

        {/* Filter Section */}
        <div className="mb-8">
          <div className="flex flex-col md:flex-row md:items-center gap-6">
            <div className="flex items-center gap-2 text-primary">
              <Filter className="w-5 h-5" />
              <span className="font-medium">Filter By</span>
            </div>

            <div className="flex flex-wrap gap-4">
              <Select value={skillFilter} onValueChange={setSkillFilter}>
                <SelectTrigger className="w-48 bg-white border-gray-300">
                  <Wrench className="w-4 h-4 mr-2 text-gray-400" />
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="Select Skill">All Skills</SelectItem>
                  {uniqueSkills.map(skill => (
                    <SelectItem key={skill} value={skill}>{skill}</SelectItem>
                  ))}
                </SelectContent>
              </Select>

              <Select value={proximityFilter} onValueChange={setProximityFilter}>
                <SelectTrigger className="w-48 bg-white border-gray-300">
                  <MapPin className="w-4 h-4 mr-2 text-gray-400" />
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="Select Proximity">All Locations</SelectItem>
                  {uniqueLocations.map(loc => (
                    <SelectItem key={loc} value={loc}>{loc}</SelectItem>
                  ))}
                </SelectContent>
              </Select>

              <Select value={shiftFilter} onValueChange={setShiftFilter}>
                <SelectTrigger className="w-48 bg-white border-gray-300">
                  <Clock className="w-4 h-4 mr-2 text-gray-400" />
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="Select Shift">All Shifts</SelectItem>
                  {uniqueShifts.map(shift => (
                    <SelectItem key={shift} value={shift}>{shift}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
        </div>

        {/* Technicians Grid */}
        {loading ? (
          <div className="flex justify-center p-12">
            <RefreshCw className="h-8 w-8 animate-spin text-primary" />
          </div>
        ) : viewMode === "table" ? (
          <div className="bg-white rounded-md border shadow-sm animate-fade-in overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-muted/50 text-muted-foreground uppercase text-xs font-semibold border-b">
                  <tr>
                    <th className="px-6 py-4">Technician</th>
                    <th className="px-6 py-4">Specialization</th>
                    <th className="px-6 py-4">Contact</th>
                    <th className="px-6 py-4">Status</th>
                    <th className="px-6 py-4">Shift</th>
                    <th className="px-6 py-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y">
                  {filteredTechnicians.map((tech) => (
                    <tr key={tech.id} className="hover:bg-muted/30 transition-colors">
                      <td className="px-6 py-4">
                        <div className="flex items-center gap-3">
                          <div className="w-8 h-8 rounded-full bg-primary/10 flex items-center justify-center text-primary font-semibold text-xs shrink-0">
                            {tech.avatar}
                          </div>
                          <div className="font-medium text-gray-900 truncate max-w-[150px]">{tech.name}</div>
                        </div>
                      </td>
                      <td className="px-6 py-4 text-gray-600 truncate max-w-[150px]">
                        {tech.specialization}
                      </td>
                      <td className="px-6 py-4">
                        <div className="text-gray-600 flex flex-col gap-1">
                          <div className="flex items-center gap-2"><Phone className="w-3 h-3" /> <span className="truncate max-w-[120px]">{tech.phone}</span></div>
                          <div className="flex items-center gap-2"><MapPin className="w-3 h-3" /> <span className="truncate max-w-[120px]">{tech.location}</span></div>
                        </div>
                      </td>
                      <td className="px-6 py-4">
                        <Badge className={`text-xs font-medium border capitalize ${getStatusColor(tech.status)}`}>{tech.status}</Badge>
                      </td>
                      <td className="px-6 py-4 text-gray-600">
                        {tech.shift}
                      </td>
                      <td className="px-6 py-4 text-right">
                        <Button variant="ghost" size="sm" onClick={() => handleViewProfile(tech)}>
                          View Profile
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {filteredTechnicians.length === 0 && (
                <div className="text-center py-12 text-muted-foreground">No technicians found.</div>
              )}
            </div>
          </div>
        ) : (
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-2 gap-6">
            {filteredTechnicians.map((tech, index) => (
              <Card
                key={tech.id}
                className="border border-gray-200 hover:shadow-lg transition-all duration-300 hover:-translate-y-1 animate-slide-up"
                style={{ animationDelay: `${index * 0.05}s` }}
              >
                <CardContent className="p-6">
                  <div className="flex items-start justify-between mb-4">
                    <div className="flex items-center gap-4">
                      <div className="w-12 h-12 bg-primary/10 rounded-full flex items-center justify-center">
                        <span className="font-bold text-primary">{tech.avatar}</span>
                      </div>
                      <div>
                        <h3 className="font-semibold text-gray-900">{tech.name}</h3>
                        <p className="text-sm text-gray-600">{tech.specialization}</p>
                      </div>
                    </div>
                    <Badge className={`text-xs font-medium border capitalize ${getStatusColor(tech.status)}`}>{tech.status}</Badge>
                  </div>

                  <div className="space-y-3 mb-6">
                    <div className="flex items-center gap-3 text-sm text-gray-600">
                      <Phone className="w-4 h-4" />
                      <span>{tech.phone}</span>
                    </div>
                    <div className="flex items-center gap-3 text-sm text-gray-600">
                      <Mail className="w-4 h-4" />
                      <span>{tech.email}</span>
                    </div>
                    <div className="flex items-center gap-3 text-sm text-gray-600">
                      <Clock className="w-4 h-4" />
                      <span>{tech.shift}</span>
                    </div>
                    <div className="flex items-center gap-3 text-sm text-gray-600">
                      <MessageCircle className="w-4 h-4" />
                      <span>{tech.languages.join(", ")}</span>
                    </div>
                    <div className="flex items-center gap-3 text-sm text-gray-600">
                      <MapPin className="w-4 h-4" />
                      <span className="truncate">{tech.location}</span>
                    </div>
                  </div>

                  <Button
                    className="w-full bg-primary hover:bg-primary/90 text-white"
                    onClick={() => handleViewProfile(tech)}
                  >
                    View Profile
                  </Button>
                </CardContent>
              </Card>
            ))}
          </div>
        )}

        {filteredTechnicians.length === 0 && !loading && (
          <div className="text-center py-12">
            <p className="text-muted-foreground">No technicians found matching your criteria.</p>
          </div>
        )}
      </div>

      {/* Technician Profile Dialog */}
      <Dialog open={isProfileOpen} onOpenChange={setIsProfileOpen}>
        <DialogContent className="max-w-4xl h-[85vh] flex flex-col">
          <DialogHeader>
            <DialogTitle className="text-2xl flex items-center gap-3">
              <div className="w-10 h-10 bg-primary/10 rounded-full flex flex-shrink-0 items-center justify-center">
                <span className="font-bold text-primary text-sm">{selectedTech?.avatar}</span>
              </div>
              <div>
                {selectedTech?.name}
                <Badge variant="outline" className="ml-3 font-normal align-middle">{selectedTech?.status}</Badge>
              </div>
            </DialogTitle>
            <DialogDescription>
              Detailed profile and availability information
            </DialogDescription>
          </DialogHeader>

          {selectedTech && (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-8 mt-4 overflow-y-auto pr-2 pb-6">
              <div className="space-y-6">
                <div>
                  <h4 className="flex items-center font-medium text-sm text-muted-foreground mb-3 uppercase tracking-wider">
                    <User className="w-4 h-4 mr-2" /> Contact details
                  </h4>
                  <div className="bg-muted/30 p-4 rounded-lg space-y-3">
                    <div className="flex items-center gap-3 text-sm">
                      <Phone className="w-4 h-4 text-muted-foreground" />
                      <span className="font-medium">{selectedTech.phone}</span>
                    </div>
                    <div className="flex items-center gap-3 text-sm">
                      <Mail className="w-4 h-4 text-muted-foreground" />
                      <span className="font-medium">{selectedTech.email}</span>
                    </div>
                    <div className="flex items-start gap-3 text-sm">
                      <MapPin className="w-4 h-4 mt-0.5 text-muted-foreground" />
                      <span className="font-medium">{selectedTech.location}</span>
                    </div>
                  </div>
                </div>

                <div>
                  <h4 className="flex items-center font-medium text-sm text-muted-foreground mb-3 uppercase tracking-wider">
                    <Briefcase className="w-4 h-4 mr-2" /> Role & Experience
                  </h4>
                  <div className="bg-muted/30 p-4 rounded-lg space-y-3">
                    <div className="flex justify-between text-sm">
                      <span className="text-muted-foreground">Specialization</span>
                      <span className="font-bold">{selectedTech.specialization}</span>
                    </div>
                    <div className="flex justify-between text-sm">
                      <span className="text-muted-foreground">Experience</span>
                      <span className="font-medium">{selectedTech.experience_years} years</span>
                    </div>
                    <div className="flex justify-between text-sm">
                      <span className="text-muted-foreground">Shift</span>
                      <span className="font-medium">{selectedTech.shift}</span>
                    </div>
                  </div>
                </div>
              </div>

              <div className="space-y-6">
                <div>
                  <h4 className="flex items-center font-medium text-sm text-muted-foreground mb-3 uppercase tracking-wider">
                    <Award className="w-4 h-4 mr-2" /> Skills & Languages
                  </h4>
                  <div className="bg-muted/30 p-4 rounded-lg space-y-4">
                    <div>
                      <p className="text-xs text-muted-foreground mb-2">Technical Skills</p>
                      <div className="flex flex-wrap gap-2">
                        {selectedTech.skills.length > 0 ? selectedTech.skills.map((skill, idx) => (
                          <Badge key={idx} variant="secondary">{skill}</Badge>
                        )) : <span className="text-sm italic">No specific skills listed</span>}
                      </div>
                    </div>
                    <div>
                      <p className="text-xs text-muted-foreground mb-2">Spoken Languages</p>
                      <div className="flex flex-wrap gap-2">
                        {selectedTech.languages.map((lang, idx) => (
                          <Badge key={idx} variant="outline" className="bg-white">{lang}</Badge>
                        ))}
                      </div>
                    </div>
                  </div>
                </div>

                {/* Map Implementation */}
                <div>
                  <h4 className="flex items-center font-medium text-sm text-muted-foreground mb-3 uppercase tracking-wider">
                    <MapPin className="w-4 h-4 mr-2" /> Service Area
                  </h4>
                  <div className="h-48 w-full bg-muted/50 border rounded-lg overflow-hidden relative">
                    {selectedTech.location && selectedTech.location.includes(',') ? (
                      <iframe
                        width="100%"
                        height="100%"
                        style={{ border: 0 }}
                        loading="lazy"
                        allowFullScreen
                        src={`https://www.openstreetmap.org/export/embed.html?bbox=${parseFloat(selectedTech.location.split(',')[1]) - 0.05},${parseFloat(selectedTech.location.split(',')[0]) - 0.05},${parseFloat(selectedTech.location.split(',')[1]) + 0.05},${parseFloat(selectedTech.location.split(',')[0]) + 0.05}&layer=mapnik&marker=${selectedTech.location.split(',')[0]},${selectedTech.location.split(',')[1]}`}
                      />
                    ) : (
                      <div className="flex h-full items-center justify-center text-muted-foreground">
                        <div className="text-center">
                          <MapPin className="h-8 w-8 mx-auto mb-2 opacity-50" />
                          <span className="text-sm">Location coordinates unavailable</span>
                        </div>
                      </div>
                    )}
                  </div>
                </div>
              </div>
            </div>
          )}
        </DialogContent>
      </Dialog>
    </div>
  )
}
