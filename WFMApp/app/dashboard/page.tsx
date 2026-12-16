'use client'

import { ProtectedRoute } from '../../components/protected-route'
import AppShell from '@/components/app-shell'
import DashboardContent from '@/components/dashboard-content'
import { useAuth } from '@/contexts/auth-context'
import { useMsal } from '@azure/msal-react'

export default function DashboardPage() {
  const { user } = useAuth()
  const { instance } = useMsal()

  const accounts = instance.getAllAccounts()
  const msalAccount = accounts[0]
  const msalName = msalAccount?.name || msalAccount?.username || ''

  const welcomeName =
    user?.first_name ||
    user?.username ||
    msalName ||
    ''

  const title = welcomeName ? `Welcome back, ${welcomeName}` : 'Welcome'

  return (
    <ProtectedRoute>
      <AppShell title={title}>
        <div className="max-w-7xl mx-auto space-y-8">
          <DashboardContent />
        </div>
      </AppShell>
    </ProtectedRoute>
  )
}
