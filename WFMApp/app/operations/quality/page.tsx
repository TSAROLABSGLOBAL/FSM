"use client"

import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Progress } from "@/components/ui/progress"
import { Zap, Star, ThumbsUp, ThumbsDown, AlertCircle, CheckCircle, Clock, TrendingUp, Search, Filter, Plus, BarChart3 } from "lucide-react"
import { ProtectedRoute } from "@/components/protected-route"

const qualityMetrics = [
  {
    id: "QM001",
    metric: "Customer Satisfaction",
    current: 4.6,
    target: 4.5,
    trend: "up",
    change: "+0.3",
    period: "This Month"
  },
  {
    id: "QM002",
    metric: "First Time Fix Rate",
    current: 87,
    target: 85,
    trend: "up",
    change: "+5%",
    period: "This Quarter"
  },
  {
    id: "QM003",
    metric: "Response Time",
    current: 23,
    target: 30,
    trend: "down",
    change: "-7 min",
    period: "Average"
  },
  {
    id: "QM004",
    metric: "Resolution Time",
    current: 4.2,
    target: 6.0,
    trend: "down",
    change: "-1.8 hrs",
    period: "Average"
  }
]

const recentFeedback = [
  {
    id: "FB001",
    customer: "Metro Communications",
    technician: "John Smith",
    rating: 5,
    serviceType: "Emergency Repair",
    date: "2024-02-12",
    comment: "Excellent service! John was professional and fixed the issue quickly.",
    sentiment: "positive"
  },
  {
    id: "FB002",
    customer: "TechStart Inc.",
    technician: "Sarah Johnson",
    rating: 4,
    serviceType: "Installation",
    date: "2024-02-11",
    comment: "Good installation service, but took longer than expected.",
    sentiment: "neutral"
  },
  {
    id: "FB003",
    customer: "Global Finance Corp",
    technician: "Mike Wilson",
    rating: 2,
    serviceType: "Network Troubleshooting",
    date: "2024-02-10",
    comment: "Issue not fully resolved, had to call back for additional service.",
    sentiment: "negative"
  },
  {
    id: "FB004",
    customer: "City Hospital",
    technician: "Lisa Brown",
    rating: 5,
    serviceType: "Critical Maintenance",
    date: "2024-02-09",
    comment: "Outstanding work under pressure! System restored quickly.",
    sentiment: "positive"
  }
]

const serviceIssues = [
  {
    id: "ISS001",
    type: "Delayed Response",
    severity: "medium",
    customer: "Residential Complex A",
    reportedDate: "2024-02-12",
    status: "investigating",
    assignedTo: "Quality Team",
    description: "Customer reported technician arrived 2 hours late"
  },
  {
    id: "ISS002",
    type: "Incomplete Service",
    severity: "high",
    customer: "Downtown Office Building",
    reportedDate: "2024-02-11",
    status: "resolved",
    assignedTo: "Service Manager",
    description: "Installation was not completed, missing equipment"
  },
  {
    id: "ISS003",
    type: "Communication Gap",
    severity: "low",
    customer: "Local School District",
    reportedDate: "2024-02-10",
    status: "closed",
    assignedTo: "Training Team",
    description: "Technician did not explain the service procedure clearly"
  }
]

const getRatingColor = (rating: number) => {
  if (rating >= 4.5) return "text-green-600"
  if (rating >= 3.5) return "text-yellow-600"
  return "text-red-600"
}

const getSentimentColor = (sentiment: string) => {
  switch (sentiment) {
    case "positive": return "text-green-600 bg-green-100"
    case "neutral": return "text-yellow-600 bg-yellow-100"
    case "negative": return "text-red-600 bg-red-100"
    default: return "text-gray-600 bg-gray-100"
  }
}

const getSentimentIcon = (sentiment: string) => {
  switch (sentiment) {
    case "positive": return <ThumbsUp className="w-4 h-4" />
    case "negative": return <ThumbsDown className="w-4 h-4" />
    default: return <CheckCircle className="w-4 h-4" />
  }
}

const getSeverityColor = (severity: string) => {
  switch (severity) {
    case "high": return "bg-red-500 text-white"
    case "medium": return "bg-yellow-500 text-black"
    case "low": return "bg-green-500 text-white"
    default: return "bg-gray-500 text-white"
  }
}

const getStatusColor = (status: string) => {
  switch (status) {
    case "resolved": return "text-green-600 bg-green-100"
    case "investigating": return "text-blue-600 bg-blue-100"
    case "closed": return "text-gray-600 bg-gray-100"
    default: return "text-orange-600 bg-orange-100"
  }
}

const renderStars = (rating: number) => {
  return Array.from({ length: 5 }, (_, i) => (
    <Star
      key={i}
      className={`w-4 h-4 ${i < rating ? "fill-yellow-400 text-yellow-400" : "text-gray-300"}`}
    />
  ))
}

export default function ServiceQualityPage() {
  const avgSatisfaction = 4.3
  const totalFeedback = recentFeedback.length
  const positiveReviews = recentFeedback.filter(fb => fb.sentiment === "positive").length
  const activeIssues = serviceIssues.filter(issue => issue.status !== "closed").length

  return (
    <ProtectedRoute>
      <AppShell title="Service Quality" subtitle="Monitor customer satisfaction and service performance metrics">
        <div className="animate-fade-in">
          <div className="flex items-center justify-end mb-6 animate-slide-up">
            <div className="flex gap-2">
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.1s" }}>
                <Filter className="w-4 h-4 mr-2" />
                Filter
              </Button>
              <Button variant="outline" className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
                <BarChart3 className="w-4 h-4 mr-2" />
                Analytics
              </Button>
              <Button className="animate-fade-in" style={{ animationDelay: "0.3s" }}>
                <Plus className="w-4 h-4 mr-2" />
                Quality Review
              </Button>
            </div>
          </div>

          <div className="grid gap-6 animate-fade-in-up" style={{ animationDelay: "0.1s" }}>
            {/* Quality Overview */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Zap className="w-5 h-5" />
                  Quality Overview
                </CardTitle>
              </CardHeader>
              <CardContent>
                <div className="grid grid-cols-4 gap-4 text-center">
                  <div className="animate-float" style={{ animationDelay: "0.5s" }}>
                    <div className={`text-2xl font-bold ${getRatingColor(avgSatisfaction)}`}>{avgSatisfaction}</div>
                    <div className="text-sm text-muted-foreground">Avg Satisfaction</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.7s" }}>
                    <div className="text-2xl font-bold text-green-600">{positiveReviews}</div>
                    <div className="text-sm text-muted-foreground">Positive Reviews</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.9s" }}>
                    <div className="text-2xl font-bold text-blue-600">{totalFeedback}</div>
                    <div className="text-sm text-muted-foreground">Total Feedback</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.1s" }}>
                    <div className="text-2xl font-bold text-orange-600">{activeIssues}</div>
                    <div className="text-sm text-muted-foreground">Active Issues</div>
                  </div>
                </div>
              </CardContent>
            </Card>

            {/* Quality Metrics */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.3s" }}>
              <CardHeader>
                <CardTitle>Key Performance Indicators</CardTitle>
                <CardDescription>Track critical service quality metrics and targets</CardDescription>
              </CardHeader>
              <CardContent>
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
                  {qualityMetrics.map((metric, index) => (
                    <Card key={metric.id} className="animate-fade-in-up hover:shadow-md transition-all duration-300" style={{ animationDelay: `${0.4 + index * 0.1}s` }}>
                      <CardContent className="p-4">
                        <div className="flex items-center justify-between mb-2">
                          <h4 className="font-semibold text-sm">{metric.metric}</h4>
                          <div className={`flex items-center gap-1 ${metric.trend === "up" ? "text-green-600" : "text-red-600"}`}>
                            <TrendingUp className={`w-4 h-4 ${metric.trend === "down" ? "rotate-180" : ""}`} />
                            <span className="text-xs font-medium">{metric.change}</span>
                          </div>
                        </div>

                        <div className="space-y-2">
                          <div className="flex items-end gap-2">
                            <span className="text-2xl font-bold animate-float" style={{ animationDelay: `${1 + index * 0.1}s` }}>
                              {metric.current}
                            </span>
                            <span className="text-sm text-muted-foreground">
                              {metric.metric.includes("Time") ? "min" : metric.metric.includes("Rate") ? "%" : ""}
                            </span>
                          </div>

                          <div className="space-y-1">
                            <div className="flex justify-between text-xs">
                              <span>Target: {metric.target}</span>
                              <span>{metric.period}</span>
                            </div>
                            <Progress
                              value={metric.metric.includes("Time") ?
                                Math.max(0, 100 - (metric.current / metric.target * 100)) :
                                (metric.current / metric.target * 100)}
                              className="h-2"
                            />
                          </div>
                        </div>
                      </CardContent>
                    </Card>
                  ))}
                </div>
              </CardContent>
            </Card>

            <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
              {/* Recent Customer Feedback */}
              <div className="xl:col-span-2">
                <Card className="animate-fade-in" style={{ animationDelay: "0.5s" }}>
                  <CardHeader>
                    <CardTitle>Recent Customer Feedback</CardTitle>
                    <CardDescription>Latest service reviews and ratings</CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {recentFeedback.map((feedback, index) => (
                      <Card key={feedback.id} className="animate-fade-in-up hover:shadow-md transition-all duration-300" style={{ animationDelay: `${0.6 + index * 0.1}s` }}>
                        <CardContent className="p-4">
                          <div className="flex items-start justify-between mb-3">
                            <div>
                              <h4 className="font-semibold">{feedback.customer}</h4>
                              <p className="text-sm text-muted-foreground">Technician: {feedback.technician}</p>
                              <p className="text-sm text-muted-foreground">{feedback.serviceType} • {feedback.date}</p>
                            </div>
                            <div className="flex items-center gap-2">
                              {getSentimentIcon(feedback.sentiment)}
                              <Badge className={`text-xs ${getSentimentColor(feedback.sentiment)}`}>
                                {feedback.sentiment}
                              </Badge>
                            </div>
                          </div>

                          <div className="flex items-center gap-2 mb-3">
                            {renderStars(feedback.rating)}
                            <span className="text-sm font-medium">({feedback.rating}/5)</span>
                          </div>

                          <p className="text-sm text-muted-foreground bg-muted p-3 rounded-md">
                            "{feedback.comment}"
                          </p>

                          <div className="flex gap-2 mt-3">
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              Follow Up
                            </Button>
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              Share
                            </Button>
                            <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                              Details
                            </Button>
                          </div>
                        </CardContent>
                      </Card>
                    ))}
                  </CardContent>
                </Card>
              </div>

              {/* Service Issues */}
              <div>
                <Card className="animate-fade-in" style={{ animationDelay: "0.7s" }}>
                  <CardHeader>
                    <CardTitle>Service Issues</CardTitle>
                    <CardDescription>Quality issues requiring attention</CardDescription>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {serviceIssues.map((issue, index) => (
                      <Card key={issue.id} className="animate-fade-in-up hover:shadow-md transition-all duration-300" style={{ animationDelay: `${0.8 + index * 0.1}s` }}>
                        <CardContent className="p-4">
                          <div className="flex items-start justify-between mb-3">
                            <div>
                              <div className="flex items-center gap-2 mb-1">
                                <Badge className={`text-xs ${getSeverityColor(issue.severity)} animate-pulse-glow`}>
                                  {issue.severity.toUpperCase()}
                                </Badge>
                                <span className="text-sm font-medium">{issue.id}</span>
                              </div>
                              <h4 className="font-semibold">{issue.type}</h4>
                              <p className="text-sm text-muted-foreground">{issue.customer}</p>
                            </div>
                            <Badge className={`text-xs ${getStatusColor(issue.status)}`}>
                              {issue.status}
                            </Badge>
                          </div>

                          <div className="space-y-2 text-sm">
                            <div>
                              <span className="text-muted-foreground">Reported:</span>
                              <div className="font-medium">{issue.reportedDate}</div>
                            </div>
                            <div>
                              <span className="text-muted-foreground">Assigned to:</span>
                              <div className="font-medium">{issue.assignedTo}</div>
                            </div>
                            <div>
                              <span className="text-muted-foreground">Description:</span>
                              <div className="text-muted-foreground text-xs">{issue.description}</div>
                            </div>
                          </div>

                          <div className="flex gap-2 mt-4">
                            <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                              Update
                            </Button>
                            <Button size="sm" className="flex-1 hover:scale-105 transition-transform">
                              Resolve
                            </Button>
                          </div>
                        </CardContent>
                      </Card>
                    ))}

                    <Card className="border-dashed border-2 animate-fade-in" style={{ animationDelay: "1.2s" }}>
                      <CardContent className="p-4 text-center">
                        <AlertCircle className="w-8 h-8 mx-auto mb-2 text-muted-foreground" />
                        <p className="text-sm text-muted-foreground mb-2">Report quality issue</p>
                        <Button variant="outline" size="sm">
                          Create Issue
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
