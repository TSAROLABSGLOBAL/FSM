'use client'

import React, { createContext, useContext, useState, useEffect, useRef } from 'react'
import { useRouter } from 'next/navigation'
import { useMsal } from '@azure/msal-react'
import { loginRequest } from '@/lib/msalConfig'
import { authService, type User } from '../lib/auth-service'
import { resolvePostLoginRedirect } from '@/lib/designer-mode'

interface AuthContextType {
  user: User | null
  login: (
    username: string,
    password: string,
    redirectTo?: string,
  ) => Promise<{ ok: boolean; error?: string }>
  logout: () => void
  isLoading: boolean
}

const AuthContext = createContext<AuthContextType | undefined>(undefined)

function msalAccountToUser(account: {
  homeAccountId: string
  username?: string
  name?: string
}): User {
  const email = account.username || ''
  const name = account.name || ''
  const parts = name.trim().split(/\s+/)
  const first = parts[0] || email.split('@')[0] || 'User'
  const last = parts.slice(1).join(' ') || ''
  return {
    id: account.homeAccountId,
    username: name || first,
    email: email || `${first}@user`,
    first_name: first,
    last_name: last,
    roles: ['User'],
  }
}

function trySetUserFromAccounts(
  instance: ReturnType<typeof useMsal>['instance'],
  setUser: (u: User) => void,
): boolean {
  const accounts = instance.getAllAccounts()
  if (accounts.length > 0 && accounts[0]) {
    setUser(msalAccountToUser(accounts[0]))
    return true
  }
  return false
}

function shouldResetLocalAuthForDesignerEntry(): boolean {
  if (typeof window === 'undefined') return false
  const designerOnly = process.env.NEXT_PUBLIC_BPMN_DESIGNER_ONLY === 'true'
  if (!designerOnly) return false
  return window.location.pathname.startsWith('/modelling')
}

async function ensureMsalTokenStored(
  instance: ReturnType<typeof useMsal>['instance'],
): Promise<void> {
  if (authService.getToken()) return
  const accounts = instance.getAllAccounts()
  if (accounts.length === 0) return
  try {
    const response = await instance.acquireTokenSilent({
      ...loginRequest,
      account: accounts[0],
    })
    if (response.idToken) {
      authService.setToken(response.idToken)
      const secure = typeof window !== 'undefined' && window.location.protocol === 'https:' ? '; Secure' : ''
      document.cookie = `msal_id_token=${response.idToken}; path=/; max-age=3600; SameSite=Lax${secure}`
    }
  } catch (e) {
    console.warn('AuthContext: acquireTokenSilent failed, SSO API calls may return 401:', e)
  }
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const router = useRouter()
  const { instance } = useMsal()
  const didInit = useRef(false)

  useEffect(() => {
    if (didInit.current) return
    didInit.current = true

    const checkAuth = async () => {
      // Designer-only hardening: entering /modelling should not reuse stale local form-login tokens.
      if (shouldResetLocalAuthForDesignerEntry()) {
        authService.removeToken()
        setUser(null)
      }

      // 1. Check MSAL accounts (instant, no network call)
      if (trySetUserFromAccounts(instance, setUser)) {
        await ensureMsalTokenStored(instance)
        setIsLoading(false)
        return
      }

      // 2. Stored token from form login — verify with backend
      const token = authService.getToken()
      if (token) {
        try {
          const { valid, user: verifiedUser } = await authService.verifyToken()
          if (valid && verifiedUser) {
            setUser(verifiedUser)
            setIsLoading(false)
            return
          }
        } catch {
          // backend unreachable
        }
        authService.removeToken()
      }

      // 3. MSAL may still be restoring from sessionStorage in cloud (slower)
      // Wait and check again (matches deep-research page.tsx pattern)
      await new Promise((r) => setTimeout(r, 500))
      if (trySetUserFromAccounts(instance, setUser)) {
        await ensureMsalTokenStored(instance)
        setIsLoading(false)
        return
      }

      setIsLoading(false)
    }

    checkAuth()
  }, [instance])

  const login = async (
    username: string,
    password: string,
    redirectTo?: string,
  ): Promise<{ ok: boolean; error?: string }> => {
    setIsLoading(true)
    try {
      // Ensure every login attempt starts from a clean local auth state.
      authService.removeToken()
      setUser(null)
      const response = await authService.login({ username, password })
      setUser(response.user)
      router.replace(resolvePostLoginRedirect(redirectTo ?? null))
      return { ok: true }
    } catch (err) {
      // Prevent stale session from previous successful login.
      authService.removeToken()
      setUser(null)
      const message =
        err instanceof Error ? err.message : 'Invalid username or password'
      return { ok: false, error: message }
    } finally {
      setIsLoading(false)
    }
  }

  const logout = () => {
    authService.logout()
    setUser(null)
    const accounts = instance.getAllAccounts()
    if (accounts.length > 0) {
      const postLogoutUri =
        typeof window !== 'undefined'
          ? window.location.origin + '/login'
          : 'http://localhost:3000/login'
      instance.logoutRedirect({ postLogoutRedirectUri: postLogoutUri }).catch(() => {
        router.push('/login')
      })
    } else {
      router.push('/login')
    }
  }

  return (
    <AuthContext.Provider value={{ user, login, logout, isLoading }}>
      {children}
    </AuthContext.Provider>
  )
}

export function useAuth() {
  const context = useContext(AuthContext)
  if (context === undefined) {
    throw new Error('useAuth must be used within an AuthProvider')
  }
  return context
}
