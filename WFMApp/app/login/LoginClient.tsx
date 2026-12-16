'use client'

import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useRouter } from 'next/navigation'
import { useAuth } from '../../contexts/auth-context'
import { resolvePostLoginRedirect } from '@/lib/designer-mode'
import { authService } from '@/lib/auth-service'
import { useMsal } from '@azure/msal-react'
import { loginRequest } from '@/lib/msalConfig'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { Loader2, Settings, CalendarDays, BarChart3, Eye, EyeOff, HelpCircle, Clock, MapPin, Wifi, Phone, Link, Shield, Monitor, Database, Compass, Zap } from 'lucide-react'

/** Avoid useSearchParams here — on Next 15 it can break /login after HMR (404). */
function readLoginCallbackParam(): string | null {
  if (typeof window === 'undefined') return null
  const sp = new URLSearchParams(window.location.search)
  return sp.get('callbackUrl') || sp.get('returnUrl')
}

export default function LoginClient() {
  const modellingEnabledOnThisInstance = process.env.NEXT_PUBLIC_SHOW_MODELLING_MENU === 'true'
  const [username, setUsername] = useState('admin')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [manualLoginAttempted, setManualLoginAttempted] = useState(false)
  const [showPassword, setShowPassword] = useState(false)
  const [remember, setRemember] = useState(false)
  const [microsoftLoading, setMicrosoftLoading] = useState(false)
  const [checkingAuth, setCheckingAuth] = useState(true)
  const { login, isLoading, user } = useAuth()
  const { instance } = useMsal()
  const router = useRouter()

  // Entering /login should always start from a clean local auth state.
  // This prevents stale local tokens from re-authenticating after failed attempts.
  useEffect(() => {
    authService.removeToken()
    setManualLoginAttempted(false)
  }, [])

  const redirectAfterLogin = useCallback(() => {
    const requested = readLoginCallbackParam()
    const safeRequested = modellingEnabledOnThisInstance ? requested : null
    router.replace(resolvePostLoginRedirect(safeRequested))
  }, [router, modellingEnabledOnThisInstance])

  useEffect(() => {
    const checkAuth = async () => {
      try {
        const redirectResponse = await instance.handleRedirectPromise()
        if (redirectResponse?.account) {
          // AuthContext updates user shortly after MSAL redirect completes.
          setCheckingAuth(false)
          return
        }
      } catch (err) {
        console.warn('Redirect promise check failed:', err)
      }
      setCheckingAuth(false)
    }
    checkAuth()
  }, [instance, redirectAfterLogin])

  useEffect(() => {
    if (checkingAuth || isLoading) return
    if (user && !manualLoginAttempted) {
      redirectAfterLogin()
    }
  }, [checkingAuth, isLoading, user, redirectAfterLogin, manualLoginAttempted])

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError('')
    setManualLoginAttempted(true)

    if (!username || !password) {
      setError('Please enter username and password')
      return
    }

    const result = await login(username, password, readLoginCallbackParam() ?? undefined)
    if (!result.ok) {
      setError(result.error ?? 'Invalid username or password')
    }
  }

  const handleMicrosoftLogin = async () => {
    if (microsoftLoading || isLoading) return
    const clientId = process.env.NEXT_PUBLIC_AZURE_CLIENT_ID
    const tenantId = process.env.NEXT_PUBLIC_AZURE_TENANT_ID
    if (!clientId || !tenantId) {
      setError('Microsoft sign-in is not configured. Set NEXT_PUBLIC_AZURE_CLIENT_ID and NEXT_PUBLIC_AZURE_TENANT_ID.')
      return
    }
    setError('')
    setMicrosoftLoading(true)
    try {
      const accounts = instance.getAllAccounts()
      if (accounts.length > 0) {
        redirectAfterLogin()
        setMicrosoftLoading(false)
        return
      }
      await instance.loginRedirect(loginRequest)
    } catch (err: unknown) {
      const e = err as { errorCode?: string }
      console.error('Login error:', err)
      if (e?.errorCode === 'interaction_in_progress') {
        setMicrosoftLoading(false)
        setError('Sign-in is already in progress. Please wait or refresh the page.')
      } else {
        setError('Failed to sign in. Please try again.')
        setMicrosoftLoading(false)
      }
    }
  }

  // Fixed animation delays to prevent hydration mismatch
  const floatDelayA = useMemo(() => 0.5, [])
  const floatDelayB = useMemo(() => 1.2, [])
  const floatDelayC = useMemo(() => 0.8, [])

  // Parallax drift (very gentle)
  const [px, setPx] = useState(0)
  const [py, setPy] = useState(0)
  const rafRef = useRef<number | null>(null)
  useEffect(() => {
    const reduceMotion = typeof window !== 'undefined' && window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches
    if (reduceMotion) return
    let targetX = 0, targetY = 0
    const onMove = (e: MouseEvent) => {
      const nx = (e.clientX / window.innerWidth - 0.5) * 2 // -1..1
      const ny = (e.clientY / window.innerHeight - 0.5) * 2
      targetX = nx
      targetY = ny
      if (rafRef.current == null) tick()
    }
    const tick = () => {
      // ease towards target
      setPx((prev) => prev + (targetX - prev) * 0.08)
      setPy((prev) => prev + (targetY - prev) * 0.08)
      rafRef.current = requestAnimationFrame(tick)
    }
    window.addEventListener('mousemove', onMove)
    return () => {
      window.removeEventListener('mousemove', onMove)
      if (rafRef.current) cancelAnimationFrame(rafRef.current)
      rafRef.current = null
    }
  }, [])

  // Don't render login form while checking auth (mirrors deep-research, prevents flash)
  if (checkingAuth) {
    return (
      <div className="relative min-h-screen overflow-hidden bg-background text-foreground flex items-center justify-center">
        <div className="text-center">
          <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-primary mx-auto" />
          <p className="mt-4 text-muted-foreground">Checking authentication...</p>
        </div>
      </div>
    )
  }

  return (
    <div className="relative min-h-screen overflow-hidden bg-background text-foreground">
      <div className="pointer-events-none absolute inset-0">
        {/* Blob A (top-left) */}
        <div
          className="absolute -top-40 -left-40 h-[520px] w-[520px] rounded-full blur-3xl opacity-50 will-change-transform"
          style={{
            transform: `translate3d(${px * 8}px, ${py * 6}px, 0)`
          }}
        >
          <div
            className="h-full w-full rounded-full animate-rotate-a"
            style={{
              background:
                'conic-gradient(at top left, #fef3c7, #f5f0e8, #ffedd5, #faf8f5)'
            }}
          />
        </div>

        {/* Blob B (bottom-right) */}
        <div
          className="absolute -bottom-32 -right-32 h-[560px] w-[560px] rounded-full blur-3xl opacity-50 will-change-transform"
          style={{
            transform: `translate3d(${px * -10}px, ${py * -8}px, 0)`
          }}
        >
          <div
            className="h-full w-full rounded-full animate-rotate-b"
            style={{
              background:
                'conic-gradient(at bottom right, #faf8f5, #f5f0e8, #fef3c7, #ffedd5)'
            }}
          />
        </div>

        {/* Glow overlay */}
        <div
          className="absolute inset-0 will-change-transform"
          style={{ transform: `translate3d(${px * 4}px, ${py * 3}px, 0)` }}
        >
          <div
            className="absolute inset-0 animate-pulse-glow"
            style={{
              background:
                'radial-gradient(circle at 20% 30%, rgba(180,83,9,0.14), transparent 45%), radial-gradient(circle at 80% 70%, rgba(254,243,199,0.55), transparent 40%)'
            }}
          />
        </div>
      </div>

      <div className="absolute inset-0 overflow-hidden pointer-events-none">
        {/* Clock icon - top center */}
        <div className="absolute top-16 left-1/2 transform -translate-x-1/2 text-primary/30 animate-float">
          <Clock className="w-12 h-12" />
        </div>

        {/* Location pin - top right */}
        <div
          className="absolute top-20 right-32 text-primary/25 animate-float-reverse"
          style={{ animationDelay: "1s" }}
        >
          <MapPin className="w-10 h-10" />
        </div>

        {/* Signal waves - left side */}
        <div
          className="absolute top-1/3 left-16 text-primary/20 animate-pulse-glow"
          style={{ animationDelay: "1.5s" }}
        >
          <Wifi className="w-9 h-9" />
        </div>

        {/* Gear - left side middle */}
        <div className="absolute top-1/2 left-1/4 text-primary/25 animate-float" style={{ animationDelay: "2s" }}>
          <Settings className="w-11 h-11" />
        </div>

        {/* Phone icon - right side */}
        <div
          className="absolute top-1/2 right-20 text-primary/30 animate-float-reverse"
          style={{ animationDelay: "3s" }}
        >
          <Phone className="w-10 h-10" />
        </div>

        {/* Chain/link icon - bottom left */}
        <div className="absolute bottom-32 left-20 text-primary/20 animate-float" style={{ animationDelay: "4s" }}>
          <Link className="w-9 h-9" />
        </div>

        {/* Shield icon - right side middle */}
        <div className="absolute top-2/3 right-16 text-primary/25 animate-float" style={{ animationDelay: "5s" }}>
          <Shield className="w-10 h-10" />
        </div>

        {/* Bar chart - bottom right */}
        <div
          className="absolute bottom-20 right-24 text-primary/20 animate-pulse-glow"
          style={{ animationDelay: "6s" }}
        >
          <BarChart3 className="w-9 h-9" />
        </div>

        {/* Lightning bolt - top left */}
        <div
          className="absolute top-1/4 left-12 text-primary/15 animate-float-reverse"
          style={{ animationDelay: "7s" }}
        >
          <Zap className="w-8 h-8" />
        </div>

        {/* Monitor/screen - bottom center */}
        <div className="absolute bottom-24 left-1/3 text-primary/20 animate-float" style={{ animationDelay: "8s" }}>
          <Monitor className="w-9 h-9" />
        </div>

        {/* Satellite dish - top right corner */}
        <div
          className="absolute top-12 right-12 text-primary/15 animate-pulse-glow"
          style={{ animationDelay: "9s" }}
        >
          <Compass className="w-8 h-8" />
        </div>

        {/* Database icon - left bottom */}
        <div
          className="absolute bottom-1/3 left-8 text-primary/20 animate-float-reverse"
          style={{ animationDelay: "10s" }}
        >
          <Database className="w-9 h-9" />
        </div>

        {/* Calendar - middle right */}
        <div className="absolute top-1/3 right-8 text-primary/25 animate-float" style={{ animationDelay: "11s" }}>
          <CalendarDays className="w-10 h-10" />
        </div>
      </div>

      <div className="relative z-10 flex min-h-screen items-center justify-center px-4 py-10">
        <div className="w-full max-w-xl">
          <div className="group relative mx-auto overflow-hidden rounded-3xl border border-border bg-card shadow-[0_20px_50px_-12px_rgba(41,37,36,0.12)] transition-transform duration-500 hover:translate-y-[-2px]">
            <div className="absolute inset-x-0 -top-24 h-32 bg-[radial-gradient(80%_120px_at_50%_100%,rgba(180,83,9,0.12),transparent)]" />

            <div className="relative px-8 pt-10 pb-6 text-center">
              <div className="mx-auto mb-6 flex h-14 w-14 items-center justify-center rounded-2xl bg-primary text-primary-foreground shadow-[0_10px_24px_-6px_rgba(180,83,9,0.45)] ring-1 ring-primary/20">
                <Settings className="h-7 w-7" />
              </div>
              <h1 className="text-2xl font-semibold tracking-[-0.02em] text-foreground">Field Service Management</h1>
              <p className="mt-1 text-sm text-muted-foreground">Admin Dashboard Login</p>
            </div>

            <form onSubmit={handleSubmit} className="space-y-4 px-8 pb-6">
            <div className="space-y-2">
              <label htmlFor="email" className="text-foreground text-sm font-medium">
                Email Address
              </label>
              <Input
                id="email"
                type="text"
                placeholder="admin@company.com"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                className="h-12 rounded-xl border border-input bg-secondary/80 text-foreground placeholder:text-muted-foreground focus-visible:ring-ring"
                disabled={isLoading}
                required
              />
            </div>

            <div className="space-y-2">
              <label htmlFor="password" className="text-foreground text-sm font-medium">
                Password
              </label>
              <div className="relative">
                <Input
                  id="password"
                  type={showPassword ? 'text' : 'password'}
                  placeholder="••••••••"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="h-12 rounded-xl border border-input bg-secondary/80 pr-12 text-foreground placeholder:text-muted-foreground focus-visible:ring-ring"
                  disabled={isLoading}
                  required
                />
                <button type="button" aria-label="Toggle password visibility" onClick={() => setShowPassword((s) => !s)} className="absolute inset-y-0 right-0 inline-flex items-center pr-3 text-muted-foreground hover:text-foreground">
                  {showPassword ? <EyeOff className="h-5 w-5" /> : <Eye className="h-5 w-5" />}
                </button>
              </div>
            </div>

            <div className="flex items-center justify-between text-sm">
              <label className="inline-flex items-center gap-2 select-none">
                <input type="checkbox" className="size-4 rounded border-input bg-card text-primary focus:ring-ring" checked={remember} onChange={(e) => setRemember(e.target.checked)} />
                <span className="text-muted-foreground">Remember me</span>
              </label>
              <button
                type="button"
                className="text-primary hover:text-primary/80 text-sm font-medium transition-colors"
              >
                Forgot password?
              </button>
            </div>

            {error && (
              <Alert variant="destructive" className="border-destructive/30 bg-destructive/10">
                <AlertDescription>{error}</AlertDescription>
              </Alert>
            )}

              <Button
                type="submit"
                disabled={isLoading}
                className="group/button relative mt-2 w-full rounded-2xl bg-primary py-3 text-base font-medium text-primary-foreground shadow-[0_12px_28px_-8px_rgba(180,83,9,0.4)] transition-all duration-200 hover:bg-primary/90 hover:shadow-[0_16px_36px_-8px_rgba(180,83,9,0.45)] disabled:opacity-50"
              >
                {isLoading ? (
                  <>
                    <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                    Signing in...
                  </>
                ) : (
                  'Sign In'
                )}
                <span className="pointer-events-none absolute inset-0 rounded-2xl ring-1 ring-primary/10" />
              </Button>

              <div className="my-4 flex items-center gap-3">
                <div className="h-px flex-1 bg-border" />
                <span className="text-xs text-muted-foreground">or</span>
                <div className="h-px flex-1 bg-border" />
              </div>

              <Button
                type="button"
                variant="outline"
                onClick={handleMicrosoftLogin}
                disabled={isLoading || microsoftLoading || !!user}
                className="w-full rounded-2xl border-2 border-border bg-card py-3 text-base font-medium text-foreground shadow-sm hover:bg-secondary hover:border-primary/30"
              >
                {microsoftLoading ? (
                  <Loader2 className="mr-2 h-4 w-4 animate-spin" />
                ) : (
                  <svg className="mr-2 h-5 w-5" viewBox="0 0 24 24" fill="currentColor">
                    <path d="M11.4 11.4H1V1h10.4v10.4zm11.2 0H12.2V1H22.6v10.4zm-11.2 11.2H1V12.6h10.4v10zm11.2 0H12.2V12.6H22.6v10z" />
                  </svg>
                )}
                {microsoftLoading ? 'Signing in...' : 'Continue with Microsoft'}
              </Button>

              <div className="mt-2 text-right text-sm">
                <a href="#" className="text-muted-foreground underline-offset-4 hover:text-primary hover:underline">Forgot password?</a>
              </div>
            </form>

            <div className="grid grid-cols-3 gap-3 px-8 pb-8 pt-3 text-center text-xs text-muted-foreground">
              <div className="rounded-xl border border-border bg-secondary/60 py-3">
                <div className="mx-auto mb-1 flex h-7 w-7 items-center justify-center rounded-lg bg-primary/10 text-primary"><UsersIcon /></div>
                <div>Team</div>
              </div>
              <div className="rounded-xl border border-border bg-secondary/60 py-3">
                <div className="mx-auto mb-1 flex h-7 w-7 items-center justify-center rounded-lg bg-primary/10 text-primary"><BarChart3 className="h-4 w-4" /></div>
                <div>Analytics</div>
              </div>
              <div className="rounded-xl border border-border bg-secondary/60 py-3">
                <div className="mx-auto mb-1 flex h-7 w-7 items-center justify-center rounded-lg bg-primary/10 text-primary"><CalendarDays className="h-4 w-4" /></div>
                <div>Schedule</div>
              </div>
            </div>
          </div>

          <p className="mt-6 text-center text-xs text-muted-foreground">© 2024 Field Service Management. All rights reserved.</p>
        </div>

        {/* Bottom Feature Icons */}
        <div className="absolute bottom-8 left-1/2 transform -translate-x-1/2 flex space-x-8 animate-fade-in-up" style={{ animationDelay: "1.2s" }}>
          <div className="text-muted-foreground hover:text-primary transition-all hover:scale-110 hover:-translate-y-0.5">
            <Database className="w-6 h-6" />
          </div>
          <div className="text-muted-foreground hover:text-primary transition-all hover:scale-110 hover:-translate-y-0.5">
            <Shield className="w-6 h-6" />
          </div>
          <div className="text-muted-foreground hover:text-primary transition-all hover:scale-110 hover:-translate-y-0.5">
            <Monitor className="w-6 h-6" />
          </div>
        </div>

        <button className="group fixed bottom-4 right-4 inline-flex h-10 items-center justify-center gap-2 rounded-full border border-border bg-card px-4 text-sm text-foreground shadow-sm transition hover:bg-secondary">
          <HelpCircle className="h-4 w-4" />
          Help
        </button>
      </div>

      <style jsx global>{`
        /* Login motion (Field theme colors from globals.css / field-theme.css) */
        @keyframes float {
          0%, 100% { transform: translateY(0px); }
          50% { transform: translateY(-8px); }
        }
        .animate-float { animation: float 6s ease-in-out infinite; }
        .animate-float-slow { animation: float 8.5s ease-in-out infinite; }

  @keyframes rotate360a {
          0% { transform: rotate(0deg) scale(1); }
          50% { transform: rotate(180deg) scale(1.02); }
          100% { transform: rotate(360deg) scale(1); }
        }
  @keyframes rotate360b {
          0% { transform: rotate(360deg) scale(1); }
          50% { transform: rotate(180deg) scale(1.025); }
          100% { transform: rotate(0deg) scale(1); }
        }
  /* Speed up rotation (roughly 2.5x faster) */
  .animate-rotate-a { animation: rotate360a 18s linear infinite; }
  .animate-rotate-b { animation: rotate360b 24s linear infinite; }

        @keyframes pulseGlow {
          0%, 100% { opacity: 0.35; }
          50% { opacity: 0.85; }
        }
        /* Speed up glow pulse to ~6s */
        .animate-pulse-glow { animation-name: pulseGlow; animation-duration: 6s; animation-timing-function: ease-in-out; animation-iteration-count: infinite; }

        @media (prefers-reduced-motion: reduce) {
          .animate-float, .animate-float-slow, .animate-rotate-a, .animate-rotate-b, .animate-pulse-glow { animation: none !important; }
        }
      `}</style>
    </div>
  )
}

function UsersIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" className="h-4 w-4">
      <path d="M16 11c1.657 0 3-1.79 3-4s-1.343-4-3-4-3 1.79-3 4 1.343 4 3 4Zm-8 0c1.657 0 3-1.79 3-4S9.657 3 8 3 5 4.79 5 7s1.343 4 3 4Zm0 2c-2.33 0-7 1.17-7 3.5V19a2 2 0 0 0 2 2h10.05a5.99 5.99 0 0 1-.05-.75c0-1.81.79-3.43 2.04-4.55C13.59 14.51 10.66 13 8 13Zm8 1c-3.314 0-6 1.79-6 4v.25c0 .414.336.75.75.75h10.5c.414 0 .75-.336.75-.75V18c0-2.21-2.686-4-6-4Z" />
    </svg>
  )
}
