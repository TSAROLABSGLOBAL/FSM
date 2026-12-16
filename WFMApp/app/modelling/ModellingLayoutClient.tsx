"use client"

import { useEffect } from "react"
import { usePathname, useRouter } from "next/navigation"
import { useAuth } from "@/contexts/auth-context"
import { isBpmnDesignerOnly } from "@/lib/designer-mode"

/**
 * Designer-only: require login for /modelling.
 * Children must always render so server components (e.g. redirect in page.tsx) stay in the tree;
 * a blocking overlay covers the UI until the user is authenticated.
 */
export default function ModellingLayoutClient({
  children,
}: {
  children: React.ReactNode
}) {
  const { user, isLoading } = useAuth()
  const router = useRouter()
  const pathname = usePathname()
  const designerOnly = isBpmnDesignerOnly()

  useEffect(() => {
    if (!designerOnly) return
    if (isLoading) return
    if (user) return
    const dest = pathname + (typeof window !== "undefined" ? window.location.search : "")
    router.replace(`/login?callbackUrl=${encodeURIComponent(dest || "/modelling")}`)
  }, [designerOnly, user, isLoading, pathname, router])

  if (!designerOnly) {
    return <>{children}</>
  }

  const showAuthOverlay = isLoading || !user

  return (
    <>
      {children}
      {showAuthOverlay ? (
        <div
          className="fixed inset-0 z-[100] flex items-center justify-center bg-gray-50"
          aria-busy="true"
          aria-label="Signing in"
        >
          <p className="text-sm text-muted-foreground">Signing in…</p>
        </div>
      ) : null}
    </>
  )
}
