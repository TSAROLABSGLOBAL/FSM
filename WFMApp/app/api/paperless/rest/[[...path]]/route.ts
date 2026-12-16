import { NextRequest, NextResponse } from 'next/server';
import { paperlessCsrfHeadersForRest } from '@/lib/paperless-origin';

const UPLOAD_TIMEOUT_MS = 300_000;
const DEFAULT_TIMEOUT_MS = 60_000;

/**
 * Server-side Paperless REST proxy. Browser calls same-origin `/api/paperless/rest/api/...`;
 * this handler forwards to `PAPERLESS_SERVICE_INTERNAL_URL` with `Authorization: Token`.
 *
 * Using `/api/backend/paperless/...` caused Django CSRF (403) on POST/PATCH from the browser.
 */
/**
 * Next.js often serves `/api/.../post_document` without a trailing slash. Django/DRF
 * expects `/api/.../post_document/`; missing slash yields 403 (CSRF) even with Token auth.
 * @see https://github.com/paperless-ngx/paperless-ngx/issues/8004
 */
function ensureDjangoApiTrailingSlash(relPath: string): string {
  if (relPath.endsWith('/')) return relPath;
  const last = relPath.split('/').pop() || '';
  if (last.includes('.')) return relPath;
  return `${relPath}/`;
}

function getTargetUrl(request: NextRequest): string | null {
  const base = (process.env.PAPERLESS_SERVICE_INTERNAL_URL || '').replace(/\/$/, '');
  if (!base) return null;

  const url = new URL(request.url);
  const prefix = '/api/paperless/rest';
  const pathname = url.pathname;
  if (!pathname.startsWith(prefix)) return null;

  let rest = pathname.slice(prefix.length);
  if (rest.startsWith('/')) rest = rest.slice(1);
  if (!rest) return null;

  rest = ensureDjangoApiTrailingSlash(rest);

  return `${base}/${rest}${url.search}`;
}

async function proxy(request: NextRequest): Promise<NextResponse> {
  const target = getTargetUrl(request);
  if (!target) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set or path is invalid' },
      { status: 502 }
    );
  }

  const isUpload =
    request.method === 'POST' &&
    (target.includes('/post_document') || request.headers.get('content-type')?.includes('multipart'));

  const timeoutMs = isUpload ? UPLOAD_TIMEOUT_MS : DEFAULT_TIMEOUT_MS;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);

  const headers: Record<string, string> = {
    'User-Agent': 'wfm-unified-paperless-rest/1.0',
    Accept: request.headers.get('accept') || 'application/json',
  };

  const unsafe = ['POST', 'PUT', 'PATCH', 'DELETE'].includes(request.method);
  if (unsafe) {
    const { Origin, Referer } = paperlessCsrfHeadersForRest();
    headers.Origin = Origin;
    headers.Referer = Referer;
  }

  const auth = request.headers.get('authorization');
  if (auth) headers['Authorization'] = auth;

  const contentType = request.headers.get('content-type');
  if (contentType) headers['Content-Type'] = contentType;

  const init: RequestInit = {
    method: request.method,
    headers,
    signal: ctrl.signal,
    credentials: 'omit',
  };

  if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(request.method)) {
    const buf = await request.arrayBuffer();
    if (buf.byteLength > 0) init.body = buf;
  }

  try {
    const res = await fetch(target, init);
    const out = await res.arrayBuffer();
    const outHeaders = new Headers();
    const ct = res.headers.get('content-type');
    if (ct) outHeaders.set('Content-Type', ct);
    const cd = res.headers.get('content-disposition');
    if (cd) outHeaders.set('Content-Disposition', cd);
    return new NextResponse(out, { status: res.status, headers: outHeaders });
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e);
    const aborted = e instanceof Error && e.name === 'AbortError';
    return NextResponse.json(
      {
        error: aborted ? `Paperless request timed out after ${timeoutMs / 1000}s` : 'Paperless proxy failed',
        details: msg,
      },
      { status: aborted ? 504 : 502 }
    );
  } finally {
    clearTimeout(timer);
  }
}

export async function GET(request: NextRequest) {
  return proxy(request);
}

export async function POST(request: NextRequest) {
  return proxy(request);
}

export async function PUT(request: NextRequest) {
  return proxy(request);
}

export async function PATCH(request: NextRequest) {
  return proxy(request);
}

export async function DELETE(request: NextRequest) {
  return proxy(request);
}

export async function OPTIONS() {
  return new NextResponse(null, { status: 204 });
}
