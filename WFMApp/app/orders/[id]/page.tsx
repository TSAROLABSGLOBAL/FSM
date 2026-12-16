"use client"

import { useEffect, useState } from "react"
import { useParams, useRouter } from "next/navigation"
import AppShell from "@/components/app-shell"
import { ProtectedRoute } from "@/components/protected-route"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { ArrowLeft, CheckCircle2, AlertCircle, Clock, Server, FileJson, User, Calendar, Activity, Database, CheckSquare, Layers } from "lucide-react"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { orderService, type Order } from "@/lib/order-service"
import { ScrollArea } from "@/components/ui/scroll-area"
import { RefreshCw } from "lucide-react"
import TaskDetailsModal from "@/components/task-details-modal"

export default function OrderDetailsPage() {
    const { id } = useParams()
    const router = useRouter()
    const [order, setOrder] = useState<Order | null>(null)
    const [loading, setLoading] = useState(true)
    const [selectedTask, setSelectedTask] = useState<any | null>(null)

    useEffect(() => {
        if (id) {
            fetchOrderDetails()
        }
    }, [id])

    const fetchOrderDetails = async () => {
        try {
            setLoading(true)
            const data = await orderService.getOrderDetails(id as string)
            setOrder(data)
        } catch (error) {
            console.error("Failed to fetch order details:", error)
        } finally {
            setLoading(false)
        }
    }

    const getStatusBadgeVariant = (status: string) => {
        switch (status?.toLowerCase()) {
            case "completed": return "default"
            case "in_progress": return "secondary"
            case "pending": return "outline"
            case "failed": return "destructive"
            default: return "outline"
        }
    }

    const getPriorityBadgeVariant = (priority: string) => {
        switch (priority?.toLowerCase()) {
            case "urgent": return "destructive"
            case "high": return "secondary"
            case "medium": return "outline"
            case "low": return "outline"
            default: return "outline"
        }
    }

    const getStatusIcon = (status: string) => {
        switch (status?.toLowerCase()) {
            case "completed": return <CheckCircle2 className="h-4 w-4 text-green-600" />
            case "in_progress": return <Clock className="h-4 w-4 text-blue-600" />
            case "pending": return <AlertCircle className="h-4 w-4 text-yellow-600" />
            case "failed": return <AlertCircle className="h-4 w-4 text-red-600" />
            default: return <Activity className="h-4 w-4 text-gray-600" />
        }
    }

    if (loading) {
        return (
            <ProtectedRoute>
                <AppShell title="Order Details" subtitle="Loading order information...">
                    <div className="flex items-center justify-center p-12">
                        <RefreshCw className="h-10 w-10 animate-spin text-primary" />
                    </div>
                </AppShell>
            </ProtectedRoute>
        )
    }

    if (!order) {
        return (
            <ProtectedRoute>
                <AppShell title="Order Details" subtitle="Order not found">
                    <div className="flex flex-col items-center justify-center p-12 space-y-4">
                        <AlertCircle className="h-12 w-12 text-destructive" />
                        <h2 className="text-xl font-semibold">Could not find order</h2>
                        <Button onClick={() => router.back()}>Go Back</Button>
                    </div>
                </AppShell>
            </ProtectedRoute>
        )
    }

    const payloadStr = order.raw_payload || (order.payload ? JSON.stringify(order.payload, null, 2) : "No incoming payload")
    const responseStr = order.response_data ? JSON.stringify(order.response_data, null, 2) : "No outgoing payload yet"

    return (
        <ProtectedRoute>
            <AppShell title={`Order Details: ${order.external_id || order.id}`} subtitle="Extensive tracking, payload, and process details">
                <div className="max-w-7xl mx-auto space-y-6 animate-fade-in pb-12">

                    <div className="flex items-center justify-between mb-4">
                        <Button variant="ghost" onClick={() => router.back()} className="gap-2">
                            <ArrowLeft className="h-4 w-4" /> Back
                        </Button>
                        <Button onClick={fetchOrderDetails} variant="outline" size="sm" className="gap-2">
                            <RefreshCw className="h-4 w-4" /> Refresh
                        </Button>
                    </div>

                    {/* Overview summary */}
                    <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
                        <Card>
                            <CardContent className="p-4 flex items-center gap-4">
                                <div className="p-3 bg-primary/10 rounded-lg">
                                    <Activity className="h-6 w-6 text-primary" />
                                </div>
                                <div>
                                    <p className="text-sm text-muted-foreground">Status</p>
                                    <p className="font-semibold flex items-center gap-2">
                                        {getStatusIcon(order.status)} <span className="capitalize">{order.status}</span>
                                    </p>
                                </div>
                            </CardContent>
                        </Card>
                        <Card>
                            <CardContent className="p-4 flex items-center gap-4">
                                <div className="p-3 bg-primary/10 rounded-lg">
                                    <Database className="h-6 w-6 text-primary" />
                                </div>
                                <div>
                                    <p className="text-sm text-muted-foreground">Source</p>
                                    <p className="font-semibold uppercase">{order.source}</p>
                                </div>
                            </CardContent>
                        </Card>
                        <Card>
                            <CardContent className="p-4 flex items-center gap-4">
                                <div className="p-3 bg-primary/10 rounded-lg">
                                    <AlertCircle className="h-6 w-6 text-primary" />
                                </div>
                                <div>
                                    <p className="text-sm text-muted-foreground">Priority</p>
                                    <p className="font-semibold capitalize">{order.priority}</p>
                                </div>
                            </CardContent>
                        </Card>
                        <Card>
                            <CardContent className="p-4 flex items-center gap-4">
                                <div className="p-3 bg-primary/10 rounded-lg">
                                    <CheckSquare className="h-6 w-6 text-primary" />
                                </div>
                                <div>
                                    <p className="text-sm text-muted-foreground">Tasks</p>
                                    <p className="font-semibold">{order.completed_tasks} / {order.total_tasks} Completed</p>
                                </div>
                            </CardContent>
                        </Card>
                    </div>

                    <Tabs defaultValue="processes" className="w-full">
                        <TabsList className="w-full justify-start border-b rounded-none h-auto p-0 bg-transparent">
                            <TabsTrigger value="processes" className="data-[state=active]:border-b-2 data-[state=active]:border-primary data-[state=active]:bg-transparent rounded-none px-6 py-3">Processes & Tasks</TabsTrigger>
                            <TabsTrigger value="payloads" className="data-[state=active]:border-b-2 data-[state=active]:border-primary data-[state=active]:bg-transparent rounded-none px-6 py-3">Payload Details</TabsTrigger>
                            <TabsTrigger value="info" className="data-[state=active]:border-b-2 data-[state=active]:border-primary data-[state=active]:bg-transparent rounded-none px-6 py-3">General Info</TabsTrigger>
                        </TabsList>

                        <TabsContent value="processes" className="mt-6 space-y-6">
                            {(!order.process_instances || order.process_instances.length === 0) ? (
                                <div className="flex flex-col items-center justify-center p-12 border rounded-lg border-dashed text-muted-foreground">
                                    <Layers className="h-10 w-10 mb-2 opacity-50" />
                                    <p>No processes instantiated for this order yet.</p>
                                </div>
                            ) : (
                                order.process_instances.map((process, idx) => (
                                    <Card key={process.id} className="overflow-hidden border-border/50 shadow-sm animate-slide-up" style={{ animationDelay: `${idx * 0.1}s` }}>
                                        <CardHeader className="bg-muted/30 pb-4">
                                            <div className="flex justify-between items-start">
                                                <div>
                                                    <CardTitle className="text-lg flex items-center gap-2">
                                                        <Server className="h-5 w-5 text-primary" />
                                                        {process.process_definition_key}
                                                    </CardTitle>
                                                    <CardDescription className="mt-1">Process ID: {process.id}</CardDescription>
                                                </div>
                                                <Badge variant={getStatusBadgeVariant(process.status)}>{process.status || "Unknown"}</Badge>
                                            </div>
                                        </CardHeader>
                                        <CardContent className="p-0">
                                            {(!process.tasks || process.tasks.length === 0) ? (
                                                <div className="p-6 text-center text-sm text-muted-foreground">
                                                    No tasks have been scheduled in this process.
                                                </div>
                                            ) : (
                                                <div className="divide-y relative">
                                                    {process.tasks.map((task: any, tIdx: number) => (
                                                        <div key={task.id || tIdx} onClick={() => setSelectedTask(task)} className="p-4 hover:bg-muted/50 cursor-pointer transition-colors flex flex-col md:flex-row md:items-center justify-between gap-4">
                                                            <div className="flex items-start gap-4 flex-1">
                                                                <div className="mt-1">
                                                                    {getStatusIcon(task.status)}
                                                                </div>
                                                                <div className="space-y-1">
                                                                    <h4 className="font-semibold text-sm">{task.name || "Task"}</h4>
                                                                    <div className="text-xs text-muted-foreground flex gap-4">
                                                                        {task.created_at && (
                                                                            <span className="flex items-center gap-1"><Calendar className="h-3 w-3" /> Created: {new Date(task.created_at).toLocaleString()}</span>
                                                                        )}
                                                                    </div>
                                                                </div>
                                                            </div>
                                                            <div className="flex items-center gap-4 text-sm md:w-1/3 justify-end">
                                                                <div className="flex flex-col text-right">
                                                                    <span className="text-xs text-muted-foreground mb-1">Responsibility</span>
                                                                    {task.assigned_technician_id || task.assigned_lead_id ? (
                                                                        <div className="flex items-center gap-2 justify-end">
                                                                            <User className="h-4 w-4 text-muted-foreground" />
                                                                            <span className="font-medium text-xs">
                                                                                {task.assigned_technician_id ? `Tech: ${task.assigned_technician_name ?? task.assigned_technician_id}` : ''}
                                                                                {task.assigned_technician_id && task.assigned_lead_id ? ' | ' : ''}
                                                                                {task.assigned_lead_id ? `Lead: ${task.assigned_lead_name ?? task.assigned_lead_id}` : ''}
                                                                            </span>
                                                                        </div>
                                                                    ) : (
                                                                        <span className="text-xs italic text-muted-foreground">Unassigned System Task</span>
                                                                    )}
                                                                </div>
                                                                <Badge variant={getStatusBadgeVariant(task.status)} className="capitalize shrink-0">{task.status === 'assigned' ? 'Assigned' : task.status === 'in_progress' ? 'In progress' : task.status.replace('_', ' ')}</Badge>
                                                            </div>
                                                        </div>
                                                    ))}
                                                </div>
                                            )}
                                        </CardContent>
                                    </Card>
                                ))
                            )}
                        </TabsContent>

                        <TabsContent value="payloads" className="mt-6">
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                                <Card className="flex flex-col h-[600px]">
                                    <CardHeader>
                                        <CardTitle className="text-lg flex items-center gap-2">
                                            <FileJson className="h-5 w-5 text-primary" /> Incoming Payload
                                        </CardTitle>
                                        <CardDescription>Raw {order.payload_type || 'JSON'} data received</CardDescription>
                                    </CardHeader>
                                    <CardContent className="flex-1 overflow-hidden p-0 m-4 rounded border bg-muted/20">
                                        <ScrollArea className="h-full w-full">
                                            <pre className="p-4 text-xs font-mono language-json whitespace-pre-wrap word-break-all">
                                                {payloadStr}
                                            </pre>
                                        </ScrollArea>
                                    </CardContent>
                                </Card>

                                <Card className="flex flex-col h-[600px]">
                                    <CardHeader>
                                        <CardTitle className="text-lg flex items-center gap-2">
                                            <FileJson className="h-5 w-5 text-primary" /> Outgoing Payload
                                        </CardTitle>
                                        <CardDescription>Generated response or outgoing data</CardDescription>
                                    </CardHeader>
                                    <CardContent className="flex-1 overflow-hidden p-0 m-4 rounded border bg-muted/20">
                                        <ScrollArea className="h-full w-full">
                                            <pre className="p-4 text-xs font-mono language-json whitespace-pre-wrap word-break-all">
                                                {responseStr}
                                            </pre>
                                        </ScrollArea>
                                    </CardContent>
                                </Card>
                            </div>
                        </TabsContent>

                        <TabsContent value="info" className="mt-6">
                            <Card>
                                <CardHeader>
                                    <CardTitle>Extended Order Information</CardTitle>
                                </CardHeader>
                                <CardContent className="space-y-4">
                                    <div className="grid grid-cols-2 p-3 bg-muted/20 rounded-lg">
                                        <span className="text-sm text-muted-foreground">Internal Order ID</span>
                                        <span className="font-medium text-sm text-right">{order.id}</span>
                                    </div>
                                    <div className="grid grid-cols-2 p-3 bg-muted/20 rounded-lg">
                                        <span className="text-sm text-muted-foreground">External Identifier</span>
                                        <span className="font-medium text-sm text-right">{order.external_id}</span>
                                    </div>
                                    <div className="grid grid-cols-2 p-3 bg-muted/20 rounded-lg">
                                        <span className="text-sm text-muted-foreground">Created At</span>
                                        <span className="font-medium text-sm text-right">
                                            {order.created_at ? new Date(order.created_at).toLocaleString() : 'N/A'}
                                        </span>
                                    </div>
                                    <div className="grid grid-cols-2 p-3 bg-muted/20 rounded-lg">
                                        <span className="text-sm text-muted-foreground">Customer ID</span>
                                        <span className="font-medium text-sm text-right">{order.customer_id || 'N/A'}</span>
                                    </div>
                                    <div className="grid grid-cols-2 p-3 bg-muted/20 rounded-lg">
                                        <span className="text-sm text-muted-foreground">Description</span>
                                        <span className="font-medium text-sm text-right">{order.description || 'N/A'}</span>
                                    </div>
                                </CardContent>
                            </Card>
                        </TabsContent>

                    </Tabs>

                </div>
            </AppShell>
            {selectedTask && (
                <TaskDetailsModal
                    isOpen={!!selectedTask}
                    onClose={() => setSelectedTask(null)}
                    task={selectedTask}
                />
            )}
        </ProtectedRoute>
    )
}
