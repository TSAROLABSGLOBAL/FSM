"use client"

import { Card, CardContent } from "@/components/ui/card"

interface VendorStatsProps {
  totalVendors: number;
  activeTechnicians: number;
  totalTechnicians: number;
  totalLeads: number;
}

export function VendorStats({ totalVendors, activeTechnicians, totalTechnicians, totalLeads }: VendorStatsProps) {
  const stats = [
    {
      title: "Total Vendors",
      value: totalVendors.toString(),
      change: "+2",
      changeType: "positive" as const,
    },
    {
      title: "Active Technicians",
      value: activeTechnicians.toString(),
      change: "+8",
      changeType: "positive" as const,
    },
    {
      title: "Total Technicians",
      value: totalTechnicians.toString(),
      change: "+1",
      changeType: "positive" as const,
    },
    {
      title: "Team Leads",
      value: totalLeads.toString(),
      change: "+12%",
      changeType: "positive" as const,
    },
  ]

  return (
    <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
      {stats.map((stat, index) => (
        <Card
          key={stat.title}
          className="animate-fade-in hover:shadow-lg transition-all duration-300 hover:scale-105"
          style={{ animationDelay: `${index * 100}ms` }}
        >
          <CardContent className="p-6">
            <div className="space-y-2">
              <p className="text-sm font-medium text-muted-foreground">{stat.title}</p>
              <div className="flex items-center justify-between">
                <p className="text-2xl font-bold text-foreground">{stat.value}</p>
                <span
                  className={`text-sm font-medium px-2 py-1 rounded-full ${
                    stat.changeType === "positive" ? "text-green-700 bg-green-100" : "text-red-700 bg-red-100"
                  }`}
                >
                  {stat.change}
                </span>
              </div>
            </div>
          </CardContent>
        </Card>
      ))}
    </div>
  )
}
