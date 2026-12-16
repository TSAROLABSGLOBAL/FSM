import { ProtectedRoute } from '../../components/protected-route'
import AppShell from '@/components/app-shell'
import TaskManagement from '@/components/task-management'

export default function TasksPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Tasks Management" subtitle="Manage and track all field service jobs">
        <div className="w-full space-y-8">
          {/* Task Management Component */}
          <div className="animate-fade-in-delay-200">
            <TaskManagement />
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
