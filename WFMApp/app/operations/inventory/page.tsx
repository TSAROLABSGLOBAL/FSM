"use client"

import { useEffect, useState } from "react"
import AppShell from "@/components/app-shell"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Progress } from "@/components/ui/progress"
import { Package, Warehouse, TrendingDown, AlertCircle, CheckCircle, Filter, Plus, BarChart3, RefreshCw } from "lucide-react"
import { ProtectedRoute } from "@/components/protected-route"
import {
  inventoryService,
  type InventoryReservationRow,
} from "@/lib/inventory-service"

const inventoryItems = [
  {
    id: "ITM001",
    name: "Fiber Optic Cables",
    category: "Cables",
    currentStock: 245,
    minStock: 50,
    maxStock: 500,
    unitCost: 25.50,
    supplier: "TechCorp Inc.",
    lastRestocked: "2024-02-01",
    location: "Warehouse A - Section 1",
    status: "good"
  },
  {
    id: "ITM002",
    name: "Network Switches",
    category: "Hardware",
    currentStock: 12,
    minStock: 15,
    maxStock: 75,
    unitCost: 450.00,
    supplier: "NetworkPro",
    lastRestocked: "2024-01-15",
    location: "Warehouse B - Section 3",
    status: "low"
  },
  {
    id: "ITM003",
    name: "Installation Tools Set",
    category: "Tools",
    currentStock: 8,
    minStock: 10,
    maxStock: 30,
    unitCost: 125.75,
    supplier: "ToolMaster",
    lastRestocked: "2024-01-20",
    location: "Warehouse A - Section 2",
    status: "critical"
  },
  {
    id: "ITM004",
    name: "Safety Equipment Kit",
    category: "Safety",
    currentStock: 67,
    minStock: 25,
    maxStock: 100,
    unitCost: 89.99,
    supplier: "SafetyFirst",
    lastRestocked: "2024-02-05",
    location: "Warehouse C - Section 1",
    status: "good"
  },
  {
    id: "ITM005",
    name: "Wireless Routers",
    category: "Hardware",
    currentStock: 3,
    minStock: 20,
    maxStock: 80,
    unitCost: 299.99,
    supplier: "WirelessTech",
    lastRestocked: "2024-01-10",
    location: "Warehouse B - Section 1",
    status: "critical"
  },
  {
    id: "ITM006",
    name: "Cable Connectors",
    category: "Components",
    currentStock: 450,
    minStock: 100,
    maxStock: 1000,
    unitCost: 5.25,
    supplier: "ConnectParts",
    lastRestocked: "2024-02-08",
    location: "Warehouse A - Section 3",
    status: "good"
  }
]

const getStatusColor = (status: string) => {
  switch (status) {
    case "good": return "text-green-600 bg-green-100"
    case "low": return "text-yellow-600 bg-yellow-100"
    case "critical": return "text-red-600 bg-red-100"
    default: return "text-gray-600 bg-gray-100"
  }
}

const getStatusIcon = (status: string) => {
  switch (status) {
    case "good": return <CheckCircle className="w-4 h-4" />
    case "low": return <TrendingDown className="w-4 h-4" />
    case "critical": return <AlertCircle className="w-4 h-4" />
    default: return <Package className="w-4 h-4" />
  }
}

const getStockPercentage = (current: number, max: number) => {
  return Math.round((current / max) * 100)
}

export default function InventoryPage() {
  const totalItems = inventoryItems.length
  const criticalItems = inventoryItems.filter(item => item.status === "critical").length
  const lowStockItems = inventoryItems.filter(item => item.status === "low").length
  const totalValue = inventoryItems.reduce((sum, item) => sum + (item.currentStock * item.unitCost), 0)

  const [reservations, setReservations] = useState<InventoryReservationRow[]>([])
  const [provider, setProvider] = useState<string>("—")
  const [providerEnabled, setProviderEnabled] = useState(false)
  const [liveError, setLiveError] = useState<string | null>(null)
  const [liveLoading, setLiveLoading] = useState(true)
  const [retryingTaskId, setRetryingTaskId] = useState<string | null>(null)

  const loadLive = async () => {
    setLiveLoading(true)
    setLiveError(null)
    try {
      const data = await inventoryService.listRecentReservations(40)
      setReservations(data.reservations ?? [])
      setProvider(data.provider ?? "noop")
      setProviderEnabled(Boolean(data.enabled))
    } catch (err) {
      setLiveError(err instanceof Error ? err.message : "Failed to load reservations")
      setReservations([])
    } finally {
      setLiveLoading(false)
    }
  }

  useEffect(() => {
    void loadLive()
  }, [])

  const retrySync = async (taskId?: string) => {
    if (!taskId) return
    setRetryingTaskId(taskId)
    try {
      await inventoryService.retrySync(taskId)
      await loadLive()
    } catch (err) {
      setLiveError(err instanceof Error ? err.message : "Retry failed")
    } finally {
      setRetryingTaskId(null)
    }
  }

  return (
    <ProtectedRoute>
      <AppShell title="Inventory Management" subtitle="Track stock levels, manage suppliers, and monitor inventory health">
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
                Add Item
              </Button>
            </div>
          </div>

          <div className="grid gap-6 animate-fade-in-up" style={{ animationDelay: "0.1s" }}>
            <Card>
              <CardHeader className="flex flex-row items-start justify-between gap-4">
                <div>
                  <CardTitle className="flex items-center gap-2">
                    <Package className="w-5 h-5" />
                    Live asset reservations
                  </CardTitle>
                  <CardDescription>
                    Provider: <span className="font-medium">{provider}</span>
                    {providerEnabled ? " (enabled)" : " (noop — enable stub/uim for reserve & sync)"}
                  </CardDescription>
                </div>
                <Button variant="outline" size="sm" onClick={() => void loadLive()} disabled={liveLoading}>
                  <RefreshCw className={`w-4 h-4 mr-2 ${liveLoading ? "animate-spin" : ""}`} />
                  Refresh
                </Button>
              </CardHeader>
              <CardContent>
                {liveError && (
                  <p className="text-sm text-red-600 mb-3">{liveError}</p>
                )}
                {liveLoading && reservations.length === 0 ? (
                  <p className="text-sm text-muted-foreground">Loading reservations…</p>
                ) : reservations.length === 0 ? (
                  <p className="text-sm text-muted-foreground">
                    No reservations yet. Reserve from a task when inventory provider is stub or uim.
                  </p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="w-full text-sm">
                      <thead>
                        <tr className="text-left text-muted-foreground border-b">
                          <th className="py-2 pr-3">Task</th>
                          <th className="py-2 pr-3">Resource</th>
                          <th className="py-2 pr-3">Status</th>
                          <th className="py-2 pr-3">Custody</th>
                          <th className="py-2 pr-3">Sync</th>
                          <th className="py-2">Actions</th>
                        </tr>
                      </thead>
                      <tbody>
                        {reservations.map((row) => (
                          <tr key={row.id} className="border-b last:border-0">
                            <td className="py-2 pr-3 font-mono text-xs">{row.task_id ?? "—"}</td>
                            <td className="py-2 pr-3">
                              <div className="font-medium">{row.part_number || row.external_resource_id || "—"}</div>
                              <div className="text-xs text-muted-foreground">{row.serial_number}</div>
                            </td>
                            <td className="py-2 pr-3">
                              <Badge variant="outline" className="capitalize">{row.status ?? "—"}</Badge>
                            </td>
                            <td className="py-2 pr-3 capitalize">{row.custody_status ?? "—"}</td>
                            <td className="py-2 pr-3">
                              <span className={row.sync_status === "failed" ? "text-red-600" : ""}>
                                {row.sync_status ?? "—"}
                              </span>
                              {row.sync_error && (
                                <div className="text-xs text-red-600 max-w-[200px] truncate" title={row.sync_error}>
                                  {row.sync_error}
                                </div>
                              )}
                            </td>
                            <td className="py-2">
                              {row.sync_status === "failed" && row.task_id && (
                                <Button
                                  size="sm"
                                  variant="outline"
                                  disabled={retryingTaskId === row.task_id}
                                  onClick={() => void retrySync(row.task_id)}
                                >
                                  Retry sync
                                </Button>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </CardContent>
            </Card>

            {/* Inventory Overview (demo catalog) */}
            <Card className="animate-fade-in" style={{ animationDelay: "0.2s" }}>
              <CardHeader>
                <CardTitle className="flex items-center gap-2">
                  <Warehouse className="w-5 h-5" />
                  Inventory Overview
                </CardTitle>
              </CardHeader>
              <CardContent>
                <div className="flex gap-4 mb-4">
                  <div className="flex-1">
                    <Input placeholder="Search inventory by name, category, or location..." className="w-full" />
                  </div>
                  <Button variant="outline">Search</Button>
                </div>
                <div className="grid grid-cols-4 gap-4 text-center">
                  <div className="animate-float" style={{ animationDelay: "0.5s" }}>
                    <div className="text-2xl font-bold text-blue-600">{totalItems}</div>
                    <div className="text-sm text-muted-foreground">Total Items</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.7s" }}>
                    <div className="text-2xl font-bold text-red-600">{criticalItems}</div>
                    <div className="text-sm text-muted-foreground">Critical Stock</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "0.9s" }}>
                    <div className="text-2xl font-bold text-yellow-600">{lowStockItems}</div>
                    <div className="text-sm text-muted-foreground">Low Stock</div>
                  </div>
                  <div className="animate-float" style={{ animationDelay: "1.1s" }}>
                    <div className="text-2xl font-bold text-green-600">${totalValue.toLocaleString()}</div>
                    <div className="text-sm text-muted-foreground">Total Value</div>
                  </div>
                </div>
              </CardContent>
            </Card>

            {/* Inventory Items Grid */}
            <div className="grid grid-cols-1 lg:grid-cols-2 xl:grid-cols-3 gap-6">
              {inventoryItems.map((item, index) => (
                <Card key={item.id} className="animate-fade-in-up hover:shadow-lg transition-all duration-300 group" style={{ animationDelay: `${0.3 + index * 0.1}s` }}>
                  <CardHeader className="pb-3">
                    <div className="flex items-center justify-between">
                      <div>
                        <CardTitle className="text-lg font-semibold group-hover:text-primary transition-colors">
                          {item.name}
                        </CardTitle>
                        <CardDescription>ID: {item.id} • {item.category}</CardDescription>
                      </div>
                      <div className="flex items-center gap-2">
                        {getStatusIcon(item.status)}
                      </div>
                    </div>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {/* Stock Level */}
                    <div className="space-y-2">
                      <div className="flex items-center justify-between text-sm">
                        <span>Stock Level</span>
                        <span className="font-medium">{item.currentStock} / {item.maxStock}</span>
                      </div>
                      <Progress
                        value={getStockPercentage(item.currentStock, item.maxStock)}
                        className="h-2 animate-fade-in"
                        style={{ animationDelay: `${1 + index * 0.1}s` }}
                      />
                      <div className="flex justify-between text-xs text-muted-foreground">
                        <span>Min: {item.minStock}</span>
                        <span>Max: {item.maxStock}</span>
                      </div>
                    </div>

                    {/* Item Details */}
                    <div className="grid grid-cols-2 gap-3 text-sm">
                      <div>
                        <span className="text-muted-foreground">Unit Cost:</span>
                        <div className="font-medium">${item.unitCost}</div>
                      </div>
                      <div>
                        <span className="text-muted-foreground">Total Value:</span>
                        <div className="font-medium animate-float" style={{ animationDelay: `${1.2 + index * 0.1}s` }}>
                          ${(item.currentStock * item.unitCost).toLocaleString()}
                        </div>
                      </div>
                    </div>

                    <div className="space-y-2 text-sm">
                      <div>
                        <span className="text-muted-foreground">Supplier:</span>
                        <div className="font-medium">{item.supplier}</div>
                      </div>
                      <div>
                        <span className="text-muted-foreground">Location:</span>
                        <div className="font-medium">{item.location}</div>
                      </div>
                      <div>
                        <span className="text-muted-foreground">Last Restocked:</span>
                        <div className="font-medium">{item.lastRestocked}</div>
                      </div>
                    </div>

                    <Badge
                      className={`w-full justify-center capitalize animate-pulse-glow ${getStatusColor(item.status)}`}
                      style={{ animationDelay: `${1.5 + index * 0.1}s` }}
                    >
                      {item.status} Stock
                    </Badge>

                    <div className="flex gap-2 pt-2">
                      <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                        Restock
                      </Button>
                      <Button size="sm" variant="outline" className="flex-1 hover:scale-105 transition-transform">
                        Move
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
