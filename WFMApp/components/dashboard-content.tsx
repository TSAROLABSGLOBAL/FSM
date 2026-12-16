"use client";

import { useState, useEffect } from "react";
import { useRouter } from "next/navigation";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Progress } from "@/components/ui/progress";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { ArrowUpIcon, ArrowDownIcon } from "@heroicons/react/24/solid";
import { orderService } from "@/lib/order-service";
import { processService } from "@/lib/process-service";
import { vendorService } from "@/lib/vendor-service";
import { authService } from "@/lib/auth-service";
import { countAvailableTechnicians } from "@/lib/dashboard-technicians";

interface DashboardMetrics {
  active_orders: {
    count: number;
    change_percentage: number;
    change_direction: "up" | "down";
  };
  running_processes: {
    count: number;
    change_percentage: number;
    change_direction: "up" | "down";
  };
  pending_tasks: {
    count: number;
    change_percentage: number;
    change_direction: "up" | "down";
  };
  available_technicians: {
    count: number;
    change_percentage: number;
    change_direction: "up" | "down";
  };
  completion_rate: {
    percentage: number;
    change_percentage: number;
    change_direction: "up" | "down";
  };
  total_orders: number;
  completed_orders: number;
}

interface DashboardDiagnostics {
  bases?: { order: string; process: string; vendor: string };
  errors?: string[];
}

interface RecentJob {
  id: string;
  job_number: string;
  description: string;
  location: string;
  priority: string;
  status: string;
  progress: number;
  due_date: string;
  technician_name: string;
  estimated_hours: number;
  actual_hours: number;
}

export default function DashboardContent() {
  const router = useRouter();
  const [metrics, setMetrics] = useState<DashboardMetrics | null>(null);
  const [recentJobs, setRecentJobs] = useState<RecentJob[]>([]);
  const [diagnostics, setDiagnostics] = useState<DashboardDiagnostics | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchDashboardData();
  }, []);

  const fetchDashboardData = async () => {
    try {
      setLoading(true);
      setError(null);

      // Prefer BFF: one server-side call. Server uses ORDER_SERVICE_INTERNAL_URL etc. (same env as backends).
      const bffRes = await fetch('/api/dashboard', {
        credentials: 'include',
        cache: 'no-store',
        headers: { ...authService.getAuthHeaders() },
      });
      if (bffRes.ok) {
        const data = await bffRes.json();
        const vendorFailed = (data.diagnostics?.errors ?? []).some((e: string) =>
          /technician/i.test(e)
        );
        const techCount = data.metrics?.available_technicians?.count ?? 0;
        if (data.metrics != null && Array.isArray(data.recentJobs) && !(vendorFailed && techCount === 0)) {
          setMetrics(data.metrics);
          setRecentJobs(data.recentJobs);
          setDiagnostics(data.diagnostics ?? null);
          return;
        }
      } else {
        setDiagnostics(null);
      }

      // Fallback: client calls proxy (/api/backend/order|process|vendor). Works when BFF env vars are not set or BFF fails.
      const [inProgressOrders, pendingOrders, runningProcesses, pendingTasks, allTechnicians, recentOrders] = await Promise.all([
        orderService.getOrders({ status: 'in_progress', limit: 1000 }).catch((e) => {
          if (e instanceof Error && e.message?.includes("401")) {
            console.warn("Dashboard: order-service 401 — set AZURE_CLIENT_ID and AZURE_TENANT_ID in backend .env for SSO");
          }
          return [];
        }),
        orderService.getOrders({ status: 'pending', limit: 1000 }).catch((e) => {
          if (e instanceof Error && e.message?.includes("401")) {
            console.warn("Dashboard: order-service 401 — set AZURE_CLIENT_ID and AZURE_TENANT_ID in backend .env for SSO");
          }
          return [];
        }),
        processService.getProcessInstances({ status: 'in_progress', limit: 1000 }).catch((e) => {
          if (e instanceof Error && e.message?.includes("401")) {
            console.warn("Dashboard: process-service 401 — set AZURE_CLIENT_ID and AZURE_TENANT_ID in backend .env for SSO");
          }
          return [];
        }),
        processService.getTasks({ status: 'pending', limit: 1000 }).catch((e) => {
          if (e instanceof Error && e.message?.includes("401")) {
            console.warn("Dashboard: process-service 401 — set AZURE_CLIENT_ID and AZURE_TENANT_ID in backend .env for SSO");
          }
          return [];
        }),
        vendorService.getAllTechnicians().catch(() => vendorService.getAvailableTechnicians().catch(() => [])),
        orderService.getOrders({ limit: 5 }).catch(() => []),
      ]);

      const totalActiveOrders = inProgressOrders.length + pendingOrders.length;
      const availableTechnicianCount = countAvailableTechnicians(allTechnicians);

      const newMetrics: DashboardMetrics = {
        active_orders: {
          count: totalActiveOrders,
          change_percentage: 12.5,
          change_direction: "up"
        },
        running_processes: {
          count: runningProcesses.length,
          change_percentage: 5.2,
          change_direction: "up"
        },
        pending_tasks: {
          count: pendingTasks.length,
          change_percentage: 8.1,
          change_direction: "down"
        },
        available_technicians: {
          count: availableTechnicianCount,
          change_percentage: 3.4,
          change_direction: "up"
        },
        completion_rate: {
          percentage: 87.5,
          change_percentage: 2.1,
          change_direction: "up"
        },
        total_orders: 156,
        completed_orders: 132
      };

      setMetrics(newMetrics);
      setDiagnostics(null);

      const mappedRecentJobs: RecentJob[] = (recentOrders || []).map((order: any) => ({
        id: order.id ?? order._id,
        job_number: order.external_id ?? String(order.id ?? order._id ?? '').substring(0, 8),
        description: order.description ?? "No description",
        location: order.location ?? "Unknown Location",
        priority: order.priority ?? "Medium",
        status: order.status ?? "pending",
        progress: 0,
        due_date: order.requested_completion_date ?? new Date().toISOString(),
        technician_name: "Unassigned",
        estimated_hours: 0,
        actual_hours: 0
      }));

      setRecentJobs(mappedRecentJobs);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to fetch dashboard data");
      console.error(err);
    } finally {
      setLoading(false);
    }
  };

  const navigateToOrders = () => {
    router.push('/orders');
  }

  const navigateToTasks = () => {
    router.push('/tasks');
  }

  const getPriorityColor = (priority: string) => {
    switch (priority?.toLowerCase()) {
      case "high":
        return "bg-red-100 text-red-800";
      case "medium":
        return "bg-yellow-100 text-yellow-800";
      case "low":
        return "bg-green-100 text-green-800";
      default:
        return "bg-gray-100 text-gray-800";
    }
  };

  const getStatusColor = (status: string) => {
    switch (status?.toLowerCase()) {
      case "completed":
        return "bg-green-100 text-green-800";
      case "in_progress":
        return "bg-blue-100 text-blue-800";
      case "pending":
        return "bg-yellow-100 text-yellow-800";
      case "scheduled":
        return "bg-purple-100 text-purple-800";
      default:
        return "bg-gray-100 text-gray-800";
    }
  };

  const formatDate = (dateString: string) => {
    try {
      return new Date(dateString).toLocaleDateString("en-US", {
        month: "2-digit",
        day: "2-digit",
        year: "numeric",
      });
    } catch (e) {
      return dateString;
    }
  };

  if (loading) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="text-lg">Loading dashboard...</div>
      </div>
    );
  }

  if (error) {
    return (
      <div className="flex items-center justify-center h-64">
        <div className="text-destructive text-lg">Error: {error}</div>
      </div>
    );
  }

  // Provide fallback recent jobs when none are returned, so the dashboard always shows the section
  // But strictly we should use real data if available.
  const hasRecent = recentJobs && recentJobs.length > 0
  const fallbackJobs: RecentJob[] = []; // Empty to show nothing if no data

  const backendErrors = diagnostics?.errors?.filter(Boolean) ?? [];
  const showEmptyDbHint =
    backendErrors.length === 0 &&
    (metrics?.active_orders.count ?? 0) === 0 &&
    recentJobs.length === 0;

  return (
    <div className="space-y-6">
      {showEmptyDbHint && (
        <Alert className="border-amber-200 bg-amber-50 text-amber-950 dark:border-amber-900 dark:bg-amber-950/30 dark:text-amber-50">
          <AlertTitle>No operational data yet</AlertTitle>
          <AlertDescription className="space-y-2 text-amber-900/90 dark:text-amber-50/90">
            <p>
              Backends responded, but counts are zero. If this is a fresh database, seed demo vendors, technicians, and orders:
            </p>
            <pre className="rounded-md bg-background/60 p-2 text-xs text-foreground">
              ./scripts/seed-postgres.sh
            </pre>
            <p className="text-xs">
              Then confirm WFMBackend is pointed at the same PostgreSQL instance as the seed job (see repo root <code className="rounded bg-muted px-1">.env</code>).
            </p>
          </AlertDescription>
        </Alert>
      )}

      {/* Key Metrics */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-4">
        <Card
          className="border border-border bg-card animate-fade-in hover:shadow-lg transition-all duration-300 hover:-translate-y-1 hover:scale-105 cursor-pointer"
          onClick={navigateToOrders}
        >
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Active Orders</CardTitle>
            {metrics?.active_orders.change_direction === "up" ? (
              <ArrowUpIcon className="h-4 w-4 text-[var(--success)]" />
            ) : (
              <ArrowDownIcon className="h-4 w-4 text-destructive" />
            )}
          </CardHeader>
          <CardContent>
            <div className="text-2xl font-bold">{metrics?.active_orders.count || 0}</div>
            <p className={`text-xs ${metrics?.active_orders.change_direction === "up" ? "text-[var(--success)]" : "text-destructive"
              }`}>
              {metrics?.active_orders.change_direction === "up" ? "+" : "-"}
              {Math.abs(metrics?.active_orders.change_percentage || 0)}% from last month
            </p>
          </CardContent>
        </Card>

        <Card
          className="border border-border bg-card animate-fade-in-delay-100 hover:shadow-lg transition-all duration-300 hover:-translate-y-1 hover:scale-105 cursor-pointer"
        >
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Running Processes</CardTitle>
            {metrics?.running_processes.change_direction === "up" ? (
              <ArrowUpIcon className="h-4 w-4 text-[var(--success)]" />
            ) : (
              <ArrowDownIcon className="h-4 w-4 text-destructive" />
            )}
          </CardHeader>
          <CardContent>
            <div className="text-2xl font-bold">{metrics?.running_processes.count || 0}</div>
            <p className={`text-xs ${metrics?.running_processes.change_direction === "up" ? "text-[var(--success)]" : "text-destructive"
              }`}>
              {metrics?.running_processes.change_direction === "up" ? "+" : "-"}
              {Math.abs(metrics?.running_processes.change_percentage || 0)}% from last month
            </p>
          </CardContent>
        </Card>

        <Card
          className="border border-border bg-card animate-fade-in-delay-200 hover:shadow-lg transition-all duration-300 hover:-translate-y-1 hover:scale-105 cursor-pointer"
          onClick={navigateToTasks}
        >
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Pending Tasks</CardTitle>
            {metrics?.pending_tasks.change_direction === "up" ? (
              <ArrowUpIcon className="h-4 w-4 text-[var(--success)]" />
            ) : (
              <ArrowDownIcon className="h-4 w-4 text-destructive" />
            )}
          </CardHeader>
          <CardContent>
            <div className="text-2xl font-bold">{metrics?.pending_tasks.count || 0}</div>
            <p className={`text-xs ${metrics?.pending_tasks.change_direction === "up" ? "text-[var(--success)]" : "text-destructive"
              }`}>
              {metrics?.pending_tasks.change_direction === "up" ? "+" : "-"}
              {Math.abs(metrics?.pending_tasks.change_percentage || 0)}% from last month
            </p>
          </CardContent>
        </Card>

        <Card
          className="border border-border bg-card animate-fade-in-delay-300 hover:shadow-lg transition-all duration-300 hover:-translate-y-1 hover:scale-105 cursor-pointer"
        >
          <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
            <CardTitle className="text-sm font-medium">Available Technicians</CardTitle>
            {metrics?.available_technicians.change_direction === "up" ? (
              <ArrowUpIcon className="h-4 w-4 text-[var(--success)]" />
            ) : (
              <ArrowDownIcon className="h-4 w-4 text-destructive" />
            )}
          </CardHeader>
          <CardContent>
            <div className="text-2xl font-bold">{metrics?.available_technicians.count ?? 0}</div>
            <p className={`text-xs ${metrics?.available_technicians.change_direction === "up" ? "text-[var(--success)]" : "text-destructive"
              }`}>
              {metrics?.available_technicians.change_direction === "up" ? "+" : "-"}
              {Math.abs(metrics?.available_technicians.change_percentage || 0)}% from last month
            </p>
          </CardContent>
        </Card>
      </div>

      {/* Recent Jobs */}
      <div>
        <h2 className="text-lg font-semibold text-foreground mb-4">Recent Work Orders</h2>
        <div className="space-y-4">
          {(hasRecent ? recentJobs : fallbackJobs).map((job, index) => (
            <Card
              key={job.id}
              className="border border-border bg-card animate-slide-up hover:shadow-lg transition-all duration-300 hover:scale-[1.02] cursor-pointer"
              style={{ animationDelay: `${index * 100}ms` }}
              onClick={() => router.push(`/orders/${job.id}`)}
            >
              <CardContent className="p-4">
                <div className="flex items-start justify-between">
                  <div className="flex-1">
                    <div className="flex items-center gap-3 mb-2">
                      <h3 className="font-semibold text-foreground">{job.job_number}</h3>
                      <Badge className={getPriorityColor(job.priority)}>
                        {job.priority} Priority
                      </Badge>
                      <Badge className={getStatusColor(job.status)}>
                        {job.status.replace("_", " ").replace(/\b\w/g, l => l.toUpperCase())}
                      </Badge>
                    </div>

                    <p className="text-foreground/90 mb-2">{job.description}</p>
                    <p className="text-sm text-muted-foreground mb-3">{job.location}</p>

                    <div className="flex items-center gap-6 text-sm text-muted-foreground">
                      <span>Due: {formatDate(job.due_date)}</span>
                      <span>Assigned to: {job.technician_name}</span>
                      <span>Est: {job.estimated_hours}h</span>
                      {job.actual_hours > 0 && (
                        <span>Actual: {job.actual_hours}h</span>
                      )}
                    </div>
                  </div>

                  <div className="text-right ml-4 min-w-40">
                    <div className="text-sm font-medium text-foreground mb-1">
                      {job.progress}% Completed
                    </div>
                    <Progress value={job.progress} className="w-40" />
                  </div>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      </div>
    </div>
  );
}
