"use client"

import { cn } from "@/lib/utils"
import {
  LayoutDashboard,
  Wrench,
  Calendar,
  Building2,
  FileText,
  Settings,
  ChevronRight,
  MapPin,
  BarChart3,
  Shield,
  Layers,
  FolderOpen,
  ClipboardCheck,
} from "lucide-react"
import { usePathname } from "next/navigation"
import Link from "next/link"

const mainMenuItems = [
  { icon: LayoutDashboard, label: "Dashboard", href: "/dashboard" },
  { icon: Wrench, label: "Work Orders", href: "/work-orders" },
  { icon: Calendar, label: "Calendar", href: "/calendar" },
]

const managementItems = [
  { icon: Building2, label: "Vendors", href: "/vendors" },
  { icon: Layers, label: "Orders", href: "/orders" },
  { icon: FileText, label: "Tasks", href: "/tasks" },
  { icon: FolderOpen, label: "Documents", href: "/documents" },
  { icon: FileText, label: "Reports", href: "/reports" },
]

const operationsItems = [
  { icon: ClipboardCheck, label: "Manual Audit", href: "/manual-audit" },
  { icon: MapPin, label: "Activity Map", href: "/dispatch-map" },
  { icon: BarChart3, label: "Territory Analytics", href: "/territory-analytics" },
  { icon: Shield, label: "Safety Dashboard", href: "/safety-dashboard" },
]

export function DashboardSidebar() {
  const pathname = usePathname()

  return (
    <div className="w-64 bg-sidebar border-r border-sidebar-border h-full flex flex-col">
      {/* Logo Section */}
      <div className="p-6 border-b border-sidebar-border">
        <Link href="/dashboard" className="flex items-center gap-3">
          <div className="w-10 h-10 bg-primary rounded-lg flex items-center justify-center">
            <span className="text-primary-foreground font-bold text-sm">T</span>
          </div>
          <div>
            <h1 className="font-semibold text-sidebar-foreground text-sm">Telecom Workforce Management</h1>
            <p className="text-muted-foreground text-xs">Admin Control Center</p>
          </div>
        </Link>
      </div>

      {/* Navigation */}
      <div className="flex-1 p-4 overflow-y-auto">
        {/* Main Menu */}
        <div className="mb-8">
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">MAIN MENU</h2>
          <nav className="space-y-1">
            {mainMenuItems.map((item) => {
              const isActive = pathname === item.href
              return (
                <Link
                  key={item.label}
                  href={item.href}
                  className={cn(
                    "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-colors group",
                    isActive
                      ? "bg-primary text-primary-foreground"
                      : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
                  )}
                >
                  <item.icon className="w-5 h-5" />
                  <span className="flex-1">{item.label}</span>
                  {isActive && <ChevronRight className="w-4 h-4" />}
                </Link>
              )
            })}
          </nav>
        </div>

        {/* Management */}
        <div className="mb-8">
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">MANAGEMENT</h2>
          <nav className="space-y-1">
            {managementItems.map((item) => {
              const isActive = pathname === item.href
              return (
                <Link
                  key={item.label}
                  href={item.href}
                  className={cn(
                    "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-colors",
                    isActive
                      ? "bg-primary text-primary-foreground"
                      : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
                  )}
                >
                  <item.icon className="w-5 h-5" />
                  <span className="flex-1">{item.label}</span>
                  {isActive && <ChevronRight className="w-4 h-4" />}
                </Link>
              )
            })}
          </nav>
        </div>

        {/* Operations */}
        <div className="mb-8">
          <h2 className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">OPERATIONS</h2>
          <nav className="space-y-1">
            {operationsItems.map((item) => {
              const isActive = pathname === item.href
              return (
                <Link
                  key={item.label}
                  href={item.href}
                  className={cn(
                    "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-colors",
                    isActive
                      ? "bg-primary text-primary-foreground"
                      : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
                  )}
                >
                  <item.icon className="w-5 h-5" />
                  <span className="flex-1">{item.label}</span>
                  {isActive && <ChevronRight className="w-4 h-4" />}
                </Link>
              )
            })}
          </nav>
        </div>
      </div>

      {/* Settings */}
      <div className="p-4 border-t border-sidebar-border mt-auto">
        <Link
          href="/settings"
          className={cn(
            "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-colors",
            pathname === "/settings"
              ? "bg-primary text-primary-foreground"
              : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
          )}
        >
          <Settings className="w-5 h-5" />
          <span className="flex-1">Profile & Settings</span>
          {pathname === "/settings" && <ChevronRight className="w-4 h-4" />}
        </Link>
      </div>
    </div>
  )
}
