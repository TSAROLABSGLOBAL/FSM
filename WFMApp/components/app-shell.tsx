"use client"

import React, { useState } from "react"
import Link from "next/link"
import { usePathname, useRouter } from "next/navigation"
import {
  SidebarProvider,
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarInset,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarMenuSub,
  SidebarMenuSubButton,
  SidebarMenuSubItem,
  SidebarRail,
  SidebarSeparator,
  useSidebar,
} from "@/components/ui/sidebar"
import { Bell, CalendarDays, CheckSquare, LayoutDashboard, Settings, Users, Building2, BarChart3, Workflow, Package, Menu, ChevronRight, FolderOpen, LogOut, CalendarClock, MapPin } from "lucide-react"
import { cn } from "@/lib/utils"
import { useAuth } from "@/contexts/auth-context"
import { isBpmnDesignerOnly } from "@/lib/designer-mode"

type NavSubItem = {
  label: string
  href: string
  icon: React.ComponentType<{ className?: string }>
  hide?: boolean
}

type NavItem = {
  label: string
  href: string
  icon: React.ComponentType<{ className?: string }>
  subItems?: NavSubItem[]
  hide?: boolean
}

// Base main menu; Modelling nav + /modelling routes use NEXT_PUBLIC_SHOW_MODELLING_MENU === "true" (middleware).
const mainMenuItemsBase: NavItem[] = [
  { label: "Dashboard", href: "/dashboard", icon: LayoutDashboard },
  { label: "Work Orders", href: "/orders", icon: Package },
  { label: "Tasks", href: "/tasks", icon: CheckSquare },
  { label: "Calendar", href: "/calendar", icon: CalendarDays },
  { label: "Modelling", href: "/modelling", icon: Workflow },
]

const managementItems: NavItem[] = [
  { label: "Scheduling", href: "/scheduling", icon: CalendarClock },
  { label: "Technicians", href: "/technicians", icon: Users },
  { label: "Vendors", href: "/vendors", icon: Building2 },
  { label: "Documents", href: "/documents", icon: FolderOpen },
  { label: "Reports", href: "/reports", icon: BarChart3 },
]

const operationsItems: NavItem[] = [
  { label: "Dispatch Console", href: "/operations/dispatch", icon: Menu },
  { label: "Activity Map", href: "/dispatch-map", icon: MapPin },
  { label: "Territory Analytics", href: "/territory-analytics", icon: BarChart3 },
  { label: "Safety Dashboard", href: "/safety-dashboard", icon: CheckSquare },
]

// Custom hamburger menu component that's always visible
const HamburgerMenu = () => {
  const { toggleSidebar } = useSidebar()

  return (
    <button
      onClick={toggleSidebar}
      className="p-2 rounded-md hover:bg-muted transition-all duration-200 hover:scale-105 focus:outline-none focus:ring-2 focus:ring-ring/30"
      title="Toggle Sidebar"
    >
      <Menu className="w-5 h-5 text-muted-foreground transition-transform duration-200 hover:rotate-90" />
    </button>
  )
}

interface AppShellProps {
  children: React.ReactNode
  title: string
  subtitle?: string
  fullWidth?: boolean
}

export function AppShell({ children, title, subtitle, fullWidth }: AppShellProps) {
  const pathname = usePathname()
  const router = useRouter()
  const { logout } = useAuth()

  const mainMenuItems = React.useMemo(() => {
    const showModellingItem =
      process.env.NEXT_PUBLIC_SHOW_MODELLING_MENU === "true" && !isBpmnDesignerOnly()
    return mainMenuItemsBase.map((item) =>
      item.href === "/modelling" ? { ...item, hide: !showModellingItem } : item
    )
  }, [])

  // Keep modelling menu expanded if user is on any modelling page
  const [isModellingExpanded, setIsModellingExpanded] = useState(pathname?.startsWith('/modelling') || false)

  // Update expanded state when pathname changes to modelling routes
  React.useEffect(() => {
    if (pathname?.startsWith('/modelling')) {
      setIsModellingExpanded(true)
    }
  }, [pathname])

  if (isBpmnDesignerOnly()) {
    return (
      <div className="min-h-svh flex flex-col bg-background">
        <header className="bg-card border-b border-border sticky top-0 z-[80] flex h-14 shrink-0 items-center justify-between px-4">
          <div className="flex min-w-0 items-center gap-3">
            <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary">
              <Workflow className="h-4 w-4 text-primary-foreground" />
            </div>
            <div className="min-w-0">
              <h1 className="truncate text-lg font-semibold leading-tight text-foreground">{title}</h1>
              {subtitle ? <p className="truncate text-xs text-muted-foreground">{subtitle}</p> : null}
            </div>
          </div>
          <nav className="flex shrink-0 items-center gap-1">
            <Link
              href="/modelling/new-process"
              className={cn(
                "rounded-lg px-3 py-2 text-sm font-medium",
                pathname?.startsWith("/modelling/new-process")
                  ? "bg-muted text-foreground"
                  : "text-muted-foreground hover:bg-muted hover:text-foreground",
              )}
            >
              Designer
            </Link>
            <Link
              href="/modelling/industry-packs"
              className={cn(
                "rounded-lg px-3 py-2 text-sm font-medium",
                pathname?.startsWith("/modelling/industry-packs")
                  ? "bg-muted text-foreground"
                  : "text-muted-foreground hover:bg-muted hover:text-foreground",
              )}
            >
              Industry Packs
            </Link>
            <Link
              href="/modelling/definitions"
              className={cn(
                "rounded-lg px-3 py-2 text-sm font-medium",
                pathname?.startsWith("/modelling/definitions")
                  ? "bg-muted text-foreground"
                  : "text-muted-foreground hover:bg-muted hover:text-foreground",
              )}
            >
              Process Definitions
            </Link>
            <button
              type="button"
              onClick={() => logout()}
              className="flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-medium text-foreground hover:bg-destructive/10 hover:text-destructive"
            >
              <LogOut className="h-4 w-4" />
              <span className="hidden sm:inline">Log out</span>
            </button>
          </nav>
        </header>
        <div className={cn("min-h-0 flex-1 bg-background animate-fade-in", fullWidth ? "" : "p-4")}>{children}</div>
      </div>
    )
  }

  return (
    <SidebarProvider>
      <Sidebar collapsible="offcanvas" variant="sidebar">
        <SidebarHeader className="border-b border-sidebar-border animate-fade-in">
          <Link href="/dashboard" className="flex items-center gap-3 p-3">
            <div className="size-10 rounded-lg flex items-center justify-center bg-primary">
              <LayoutDashboard className="w-5 h-5 text-primary-foreground" />
            </div>
            <div>
              <h1 className="font-semibold text-sidebar-foreground text-sm">Field Service Management</h1>
              <p className="text-muted-foreground text-xs">Admin Control Center</p>
            </div>
          </Link>
        </SidebarHeader>
        <SidebarContent className="p-4 animate-fade-in-delay-100">
          {/* Main Menu */}
          <SidebarGroup className="mb-8">
            <SidebarGroupLabel className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
              MAIN MENU
            </SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu className="space-y-1">
                {mainMenuItems.filter((item) => !item.hide).map((item) => {
                  const active = pathname?.startsWith(item.href)
                  const Icon = item.icon
                  return (
                    <SidebarMenuItem key={item.href}>
                      <Link href={item.href} prefetch={false} className="block">
                        <SidebarMenuButton
                          isActive={!!active}
                          className={cn(
                            "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-all duration-300 group hover:shadow-sm",
                            active
                              ? "bg-primary text-primary-foreground hover:bg-primary/90"
                              : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:translate-x-1"
                          )}
                        >
                          <Icon className="w-5 h-5 transition-transform duration-300 group-hover:scale-110" />
                          <span className="flex-1">{item.label}</span>
                          {active && <ChevronRight className="w-4 h-4 animate-fade-in" />}
                        </SidebarMenuButton>
                      </Link>
                    </SidebarMenuItem>
                  )
                })}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>

          {/* Management Menu */}
          <SidebarGroup className="mb-8">
            <SidebarGroupLabel className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
              MANAGEMENT
            </SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu className="space-y-1">
                {managementItems.map((item) => {
                  const Icon = item.icon

                  // Handle items with sub-items
                  if (item.subItems) {
                    const isModellingActive = pathname?.startsWith('/modelling')
                    return (
                      <SidebarMenuItem key={item.label}>
                        <SidebarMenuButton
                          isActive={!!isModellingActive}
                          className={cn(
                            "transition-colors cursor-pointer",
                            isModellingActive
                              ? "bg-primary text-primary-foreground"
                              : "text-sidebar-foreground hover:bg-accent hover:text-accent-foreground"
                          )}
                          onClick={() => setIsModellingExpanded(!isModellingExpanded)}
                        >
                          <Icon className="w-4 h-4" />
                          <span>{item.label}</span>
                          <ChevronRight className={cn("ml-auto h-4 w-4 transition-transform", isModellingExpanded && "rotate-90")} />
                        </SidebarMenuButton>
                        {isModellingExpanded && (
                          <SidebarMenuSub>
                            {item.subItems.filter((subItem: NavSubItem) => !subItem.hide).map((subItem: NavSubItem) => {
                              const subActive = pathname === subItem.href
                              const SubIcon = subItem.icon
                              return (
                                <SidebarMenuSubItem key={subItem.href}>
                                  <SidebarMenuSubButton
                                    isActive={!!subActive}
                                    className={cn(
                                      "transition-colors cursor-pointer",
                                      subActive
                                        ? "bg-primary text-primary-foreground"
                                        : "text-muted-foreground hover:bg-accent hover:text-accent-foreground"
                                    )}
                                    onClick={() => router.push(subItem.href)}
                                  >
                                    <SubIcon className="w-4 h-4" />
                                    <span>{subItem.label}</span>
                                  </SidebarMenuSubButton>
                                </SidebarMenuSubItem>
                              )
                            })}
                          </SidebarMenuSub>
                        )}
                      </SidebarMenuItem>
                    )
                  }

                  // Handle regular items
                  const active = item.href && pathname?.startsWith(item.href)
                  return (
                    <SidebarMenuItem key={item.href}>
                      <Link href={item.href} prefetch={false} className="block">
                        <SidebarMenuButton
                          isActive={!!active}
                          className={cn(
                            "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-all duration-300 group hover:shadow-sm",
                            active
                              ? "bg-primary text-primary-foreground hover:bg-primary/90"
                              : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:translate-x-1"
                          )}
                        >
                          <Icon className="w-5 h-5 transition-transform duration-300 group-hover:scale-110" />
                          <span className="flex-1">{item.label}</span>
                          {active && <ChevronRight className="w-4 h-4 animate-fade-in" />}
                        </SidebarMenuButton>
                      </Link>
                    </SidebarMenuItem>
                  )
                })}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>

          {/* Operations Menu */}
          <SidebarGroup className="mb-8">
            <SidebarGroupLabel className="text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-3">
              OPERATIONS
            </SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu className="space-y-1">
                {operationsItems.map((item) => {
                  const active = item.href && pathname?.startsWith(item.href)
                  const Icon = item.icon
                  return (
                    <SidebarMenuItem key={item.href}>
                      <Link href={item.href} prefetch={false} className="block">
                        <SidebarMenuButton
                          isActive={!!active}
                          className={cn(
                            "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-all duration-300 group hover:shadow-sm",
                            active
                              ? "bg-primary text-primary-foreground hover:bg-primary/90"
                              : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:translate-x-1"
                          )}
                        >
                          <Icon className="w-5 h-5 transition-transform duration-300 group-hover:scale-110" />
                          <span className="flex-1">{item.label}</span>
                          {active && <ChevronRight className="w-4 h-4 animate-fade-in" />}
                        </SidebarMenuButton>
                      </Link>
                    </SidebarMenuItem>
                  )
                })}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>

          {/* Settings */}
          <SidebarGroup>
            <SidebarGroupContent>
              <SidebarMenu>
                <SidebarMenuItem>
                  <Link href="/settings" prefetch={false} className="block">
                    <SidebarMenuButton
                      isActive={pathname === "/settings"}
                      className={cn(
                        "flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-all duration-300 group hover:shadow-sm",
                        pathname === "/settings"
                          ? "bg-primary text-primary-foreground hover:bg-primary/90"
                          : "text-sidebar-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground hover:translate-x-1"
                      )}
                    >
                      <Settings className="w-5 h-5 transition-transform duration-300 group-hover:scale-110" />
                      <span className="flex-1">Settings</span>
                      {pathname === "/settings" && <ChevronRight className="w-4 h-4 animate-fade-in" />}
                    </SidebarMenuButton>
                  </Link>
                </SidebarMenuItem>
                <SidebarMenuItem>
                  <SidebarMenuButton
                    onClick={() => logout()}
                    className="flex items-center gap-3 px-3 py-2 rounded-lg text-sm font-medium transition-all duration-300 group text-sidebar-foreground hover:bg-red-500/10 hover:text-red-600"
                  >
                    <LogOut className="w-5 h-5 transition-transform duration-300 group-hover:scale-110" />
                    <span className="flex-1">Log out</span>
                  </SidebarMenuButton>
                </SidebarMenuItem>
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>
        </SidebarContent>
        <SidebarSeparator />
        <SidebarFooter className="text-xs text-muted-foreground p-4 border-t border-sidebar-border animate-fade-in-delay-200">
          © 2025 Field Service Management
        </SidebarFooter>
        <SidebarRail />
      </Sidebar>

      <SidebarInset className="min-w-0 w-0">
        <header className="bg-card border-b border-border sticky top-0 z-[80] animate-slide-up">
          <div className="flex h-14 items-center justify-between px-4">
            <div className="flex items-center gap-2">
              <div>
                <h1 className="text-lg font-semibold text-foreground leading-tight">{title}</h1>
                {subtitle ? <p className="text-xs text-muted-foreground">{subtitle}</p> : null}
              </div>
            </div>
            <div className="flex items-center gap-3 pr-1">
              <Bell className="w-5 h-5 text-muted-foreground hover:text-foreground transition-colors duration-200 cursor-pointer" />
              <HamburgerMenu />
            </div>
          </div>
        </header>
        <div className="p-4 bg-background min-h-[calc(100svh-56px)] animate-fade-in">{children}</div>
      </SidebarInset>
    </SidebarProvider>
  )
}

export default AppShell;
