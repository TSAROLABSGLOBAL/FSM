import { ProtectedRoute } from '../../components/protected-route'
import AppShell from "@/components/app-shell"
export default function WorkOrdersPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Work Orders Management" subtitle="Manage field service assignments and tasks">
        <div className="max-w-7xl mx-auto space-y-8 mt-6">
          <div className="animate-fade-in-delay-200">
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6 mb-8">
              <div className="bg-card p-6 rounded-lg border">
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-muted-foreground text-sm">Total Orders</p>
                    <p className="text-2xl font-bold">124</p>
                  </div>
                  <div className="w-12 h-12 bg-primary/10 rounded-lg flex items-center justify-center">
                    <span className="text-primary">📋</span>
                  </div>
                </div>
              </div>

              <div className="bg-card p-6 rounded-lg border">
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-muted-foreground text-sm">In Progress</p>
                    <p className="text-2xl font-bold">18</p>
                  </div>
                  <div className="w-12 h-12 bg-yellow-500/10 rounded-lg flex items-center justify-center">
                    <span className="text-yellow-500">⚡</span>
                  </div>
                </div>
              </div>

              <div className="bg-card p-6 rounded-lg border">
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-muted-foreground text-sm">Completed</p>
                    <p className="text-2xl font-bold">89</p>
                  </div>
                  <div className="w-12 h-12 bg-green-500/10 rounded-lg flex items-center justify-center">
                    <span className="text-green-500">✅</span>
                  </div>
                </div>
              </div>

              <div className="bg-card p-6 rounded-lg border">
                <div className="flex items-center justify-between">
                  <div>
                    <p className="text-muted-foreground text-sm">Pending</p>
                    <p className="text-2xl font-bold">17</p>
                  </div>
                  <div className="w-12 h-12 bg-orange-500/10 rounded-lg flex items-center justify-center">
                    <span className="text-orange-500">⏱️</span>
                  </div>
                </div>
              </div>
            </div>

            <div className="bg-card p-6 rounded-lg border animate-fade-in-delay-300">
              <h3 className="text-lg font-semibold mb-4">Recent Work Orders</h3>
              <p className="text-muted-foreground">Work orders management interface will be implemented here.</p>
            </div>
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
