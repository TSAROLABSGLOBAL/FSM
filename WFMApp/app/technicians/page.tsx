import { ProtectedRoute } from "../../components/protected-route"
import AppShell from "@/components/app-shell"
import TechnicianManagement from "@/components/technician-management"

export default function TechniciansPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Technicians Management" subtitle="Manage and assign field technicians">
        <div className="max-w-7xl mx-auto space-y-8">
          {/* Technician Management Component */}
          <div className="animate-fade-in-delay-200">
            <TechnicianManagement />
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
