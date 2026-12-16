import { NextRequest, NextResponse } from 'next/server';
import { withCors, preflight } from '@/lib/cors';
import { normalizeLoopbackForServerFetch } from '@/lib/server-backend-fetch';

/** Resolve backend base URL: Docker/internal env first, then NEXT_PUBLIC_*, then localhost (local npm run dev). */
function getInternalBaseUrl(service: string): string | null {
  const defaults: Record<string, string> = {
    order: 'http://localhost:8080',
    process: 'http://localhost:8080',
    vendor: 'http://localhost:8080',
    auth: 'http://localhost:8080',
    scheduler: 'http://localhost:8080',
    scheduling: 'http://localhost:8080',
    task: 'http://localhost:8080',
    intservices: 'http://localhost:8080',
    ai: 'http://localhost:8080',
  };
  const envFirst: Record<string, string | undefined> = {
    order: process.env.ORDER_SERVICE_INTERNAL_URL,
    process: process.env.PROCESS_SERVICE_INTERNAL_URL,
    vendor: process.env.VENDOR_SERVICE_INTERNAL_URL,
    auth: process.env.AUTH_SERVICE_INTERNAL_URL,
    scheduler: process.env.SCHEDULER_SERVICE_INTERNAL_URL,
    scheduling: process.env.SCHEDULING_SERVICE_INTERNAL_URL,
    task: process.env.TASK_SERVICE_INTERNAL_URL,
    paperless: process.env.PAPERLESS_SERVICE_INTERNAL_URL,
    intservices: process.env.INT_SERVICES_INTERNAL_URL,
    ai: process.env.AI_SERVICE_INTERNAL_URL,
  };
  const envPublic: Record<string, string | undefined> = {
    order: process.env.NEXT_PUBLIC_ORDER_SERVICE_URL,
    process: process.env.NEXT_PUBLIC_PROCESS_SERVICE_URL,
    vendor: process.env.NEXT_PUBLIC_VENDOR_SERVICE_URL,
    auth: process.env.NEXT_PUBLIC_AUTH_SERVICE_URL,
    scheduler: process.env.NEXT_PUBLIC_SCHEDULER_SERVICE_URL,
    scheduling: process.env.NEXT_PUBLIC_SCHEDULING_SERVICE_URL,
    task: process.env.NEXT_PUBLIC_TASK_SERVICE_URL,
    ai: process.env.NEXT_PUBLIC_AI_SERVICE_URL,
  };
  const explicit = envFirst[service]?.trim() || envPublic[service]?.trim();
  const fallback = defaults[service];
  const resolved = explicit || fallback || '';
  if (!resolved) return null;
  return normalizeLoopbackForServerFetch(resolved);
}

function getTargetUrl(service: string, pathSegments: string[], searchParams: URLSearchParams): string | null {
  const base = getInternalBaseUrl(service);
  if (!base) return null;
  // Config/auth service (8002) exposes /auth/login, /auth/verify, and /health. Proxy URL is /api/backend/auth/...
  // so path segments are like ["login"] or ["verify"] — map to /auth/* . Root /health stays /health.
  let segments = pathSegments.length > 0 ? [...pathSegments] : [];
  if (service === 'auth' && segments.length > 0) {
    const first = segments[0];
    if (first !== 'auth' && first !== 'health') {
      segments = ['auth', ...segments];
    }
  }
  let path = segments.length > 0 ? segments.join('/') : '';
  // Paperless-ngx (Django) expects trailing slash on /api/token/ and other endpoints
  if (service === 'paperless' && path === 'api/token') path = 'api/token/';
  const query = searchParams.toString();
  const slash = path ? '/' : '';
  return `${base.replace(/\/$/, '')}${slash}${path}${query ? `?${query}` : ''}`;
}

async function proxyRequest(service: string, pathSegments: string[], request: NextRequest): Promise<NextResponse> {
  const target = getTargetUrl(service, pathSegments, request.nextUrl.searchParams);
  if (!target) {
    return NextResponse.json(
      { error: `Unknown or unconfigured proxy service: ${service}` },
      { status: 400 }
    );
  }

  const headers: Record<string, string> = {
    'User-Agent': 'wfm-unified-backend-proxy/1.0',
  };
  const contentType = request.headers.get('content-type');
  if (contentType) headers['Content-Type'] = contentType;
  const auth = request.headers.get('authorization');
  if (auth) headers['Authorization'] = auth;
  const apiKey = request.headers.get('x-api-key');
  if (apiKey) headers['X-API-Key'] = apiKey;

  const init: RequestInit = {
    method: request.method,
    headers,
    credentials: 'omit',
  };

  if (['POST', 'PUT', 'PATCH'].includes(request.method)) {
    try {
      init.body = await request.text();
    } catch {
      // ignore
    }
  }

  const timeoutMs = 30_000;
  const ac = new AbortController();
  const timeoutId = setTimeout(() => ac.abort(), timeoutMs);
  init.signal = ac.signal;

  let response: Response;
  try {
    response = await fetch(target, init);
  } catch (err) {
    clearTimeout(timeoutId);
    const msg = err instanceof Error ? err.message : String(err);
    const isDns = /ENOTFOUND|getaddrinfo|EAI_AGAIN|nxdomain/i.test(msg);
    const isTimeout = err instanceof Error && err.name === 'AbortError';
    return withCors(
      NextResponse.json(
        {
          error: 'Proxy could not reach backend',
          details: isTimeout
            ? `Backend did not respond within ${timeoutMs / 1000}s. Check Paperless is running and reachable (e.g. use internal FQDN).`
            : isDns
              ? 'DNS failed (host not found). Use internal URL if backends are in same VNet; ensure env var has no trailing space.'
              : msg,
        },
        { status: isTimeout ? 504 : 502 }
      ),
      request
    );
  } finally {
    clearTimeout(timeoutId);
  }

  const respHeaders: Record<string, string> = {};
  const ct = response.headers.get('content-type');
  if (ct) respHeaders['Content-Type'] = ct;
  const disposition = response.headers.get('content-disposition');
  if (disposition) respHeaders['Content-Disposition'] = disposition;
  const body = await response.arrayBuffer();

  return withCors(
    new NextResponse(body, { status: response.status, headers: respHeaders }),
    request
  );
}

export async function GET(
  request: NextRequest,
  { params }: { params: Promise<{ service: string; path: string[] }> }
) {
  const { service, path: pathSegments } = await params;
  const baseUrl = getInternalBaseUrl(service);
  if (!baseUrl) {
    return withCors(
      NextResponse.json(
        {
          error: `Proxy not configured for service: ${service}`,
          hint: `Set ${service.toUpperCase()}_SERVICE_INTERNAL_URL (or NEXT_PUBLIC_* for direct mode) on the wfmapp container.`,
        },
        { status: 400 }
      ),
      request
    );
  }
  try {
    return await proxyRequest(service, pathSegments || [], request);
  } catch (err) {
    return withCors(
      NextResponse.json(
        { error: 'Proxy failed', details: err instanceof Error ? err.message : String(err) },
        { status: 502 }
      ),
      request
    );
  }
}

export async function POST(
  request: NextRequest,
  { params }: { params: Promise<{ service: string; path: string[] }> }
) {
  const { service, path: pathSegments } = await params;
  if (!getInternalBaseUrl(service)) {
    return NextResponse.json({ error: `Unknown service: ${service}` }, { status: 400 });
  }
  try {
    return await proxyRequest(service, pathSegments || [], request);
  } catch (err) {
    return withCors(
      NextResponse.json(
        { error: 'Proxy failed', details: err instanceof Error ? err.message : String(err) },
        { status: 502 }
      ),
      request
    );
  }
}

export async function PUT(
  request: NextRequest,
  context: { params: Promise<{ service: string; path: string[] }> }
) {
  return POST(request, context);
}

export async function PATCH(
  request: NextRequest,
  context: { params: Promise<{ service: string; path: string[] }> }
) {
  return POST(request, context);
}

export async function DELETE(
  request: NextRequest,
  context: { params: Promise<{ service: string; path: string[] }> }
) {
  const { service, path: pathSegments } = await context.params;
  if (!getInternalBaseUrl(service)) {
    return NextResponse.json({ error: `Unknown service: ${service}` }, { status: 400 });
  }
  try {
    return await proxyRequest(service, pathSegments || [], request);
  } catch (err) {
    return withCors(
      NextResponse.json(
        { error: 'Proxy failed', details: err instanceof Error ? err.message : String(err) },
        { status: 502 }
      ),
      request
    );
  }
}

export async function OPTIONS(request: NextRequest) {
  return preflight(request);
}
