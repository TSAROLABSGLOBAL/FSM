import { NextResponse } from "next/server"
import type { NextRequest } from "next/server"

const showModellingMenu = process.env.NEXT_PUBLIC_SHOW_MODELLING_MENU === "true"
const designerOnly = process.env.NEXT_PUBLIC_BPMN_DESIGNER_ONLY === "true"

/**
 * Admin (SHOW false): /modelling redirects away.
 * Designer (SHOW + DESIGNER_ONLY): only /login, /modelling, /api, /_next, static assets; everything else → /modelling.
 * Designer (SHOW, not DESIGNER_ONLY): full app (legacy).
 */
export function middleware(request: NextRequest) {
  const path = request.nextUrl.pathname

  if (path.startsWith("/_next") || path.startsWith("/api") || path.startsWith("/.well-known")) {
    return NextResponse.next()
  }
  if (/\.(?:svg|png|jpg|jpeg|gif|webp|ico|woff2?|ttf|eot)$/i.test(path)) {
    return NextResponse.next()
  }

  if (designerOnly && showModellingMenu) {
    if (path === "/login" || path.startsWith("/login/") || path.startsWith("/modelling")) {
      return NextResponse.next()
    }
    if (path === "/") {
      return NextResponse.redirect(new URL("/modelling", request.url))
    }
    return NextResponse.redirect(new URL("/modelling", request.url))
  }

  if (showModellingMenu) {
    return NextResponse.next()
  }

  if (!path.startsWith("/modelling")) {
    return NextResponse.next()
  }

  const target = process.env.NEXT_PUBLIC_BPMN_DESIGNER_URL?.trim()
  if (target) {
    try {
      const designerOrigin = new URL(target).origin
      const redirectUrl = new URL(request.nextUrl.pathname + request.nextUrl.search, designerOrigin)
      return NextResponse.redirect(redirectUrl)
    } catch {
      return new NextResponse(null, { status: 404 })
    }
  }

  return new NextResponse(null, { status: 404 })
}

export const config = {
  matcher: ["/((?!_next/static|_next/image|favicon.ico).*)"],
}
