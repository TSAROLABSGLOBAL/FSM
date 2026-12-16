import { ProtectedRoute } from '@/components/protected-route'
import AppShell from '@/components/app-shell'
import TasksCalendar from '@/components/tasks-calendar'

export default function CalendarPage() {
  return (
    <ProtectedRoute>
      <AppShell title="Calendar" subtitle="View all scheduled tasks and assignments">
        <div className="max-w-7xl mx-auto space-y-8">
          {/* Calendar Component */}
          <div className="animate-fade-in-delay-200">
            <TasksCalendar />
          </div>
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
