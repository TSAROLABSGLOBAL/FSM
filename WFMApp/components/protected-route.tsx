'use client'

import { useEffect } from 'react'
import { useRouter } from 'next/navigation'
import { useAuth } from '../contexts/auth-context'
import { useIsAuthenticated } from '@azure/msal-react'
import { Loader2 } from 'lucide-react'

interface ProtectedRouteProps {
  children: React.ReactNode
  allowedRoles?: string[]
}

export function ProtectedRoute({ children, allowedRoles }: ProtectedRouteProps) {
  const { user, isLoading } = useAuth()
  const isMsalAuthenticated = useIsAuthenticated()
  const router = useRouter()

  useEffect(() => {
    if (isLoading) return
    if (!user && !isMsalAuthenticated) {
      router.push('/login')
    }
  }, [user, isLoading, isMsalAuthenticated, router])

  if (isLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="flex items-center space-x-2">
          <Loader2 className="h-6 w-6 animate-spin" />
          <span>Loading...</span>
        </div>
      </div>
    )
  }

  if (!user && !isMsalAuthenticated) {
    return null
  }

  if (allowedRoles && allowedRoles.length > 0 && user) {
    const hasRole = user.roles.some((r) => allowedRoles.includes(r))
    if (!hasRole) return null
  }

  return <>{children}</>
}
