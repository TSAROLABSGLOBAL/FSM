import { NextRequest, NextResponse } from 'next/server';
import { getPaperlessPublicOrigin, paperlessPublicRefererForTarget } from '@/lib/paperless-origin';

const PROXY_PREFIX = '/api/paperless-ui';
const TIMEOUT_MS = 30_000;
const MAX_REDIRECTS = 10;

function getPaperlessBase(): string {
  return (process.env.PAPERLESS_SERVICE_INTERNAL_URL || '').replace(/\/$/, '');
}

const PAPERLESS_LOGIN_PATH = `${PROXY_PREFIX}/accounts/login/`;

/**
 * Ensure a Django-style trailing slash on view paths so Paperless never needs
 * to issue a 301 APPEND_SLASH redirect. Static file paths (containing a dot
 * in the last segment, e.g. main.abc123.js) are left as-is.
 */
function ensureTrailingSlash(path: string): string {
  if (path === '/') return path;
  if (path.endsWith('/')) return path;
  const lastSegment = path.split('/').pop() || '';
  if (lastSegment.includes('.')) return path;
  return `${path}/`;
}

/** Rewrite HTML so links go through our proxy (browser never hits internal hostname). */
function rewriteHtml(html: string): string {
  let out = html.replace(
    /\b(href|src|action)=(["'])\/(?!\/)/g,
    `$1=$2${PROXY_PREFIX}/`,
  );
  out = out.replace(
    /\baction=(["'])(?:\/|)\1/gi,
    `action=$1${PAPERLESS_LOGIN_PATH}$1`,
  );
  out = out.replace(/<form\s/i, '<form autocomplete="off" ');
  out = out.replace(
    /\stype\s*=\s*["']password["']/gi,
    ' autocomplete="new-password" type="password"',
  );
  if (out.includes('name="password"') && out.includes('</body>')) {
    const script = `<script>
(function(){
  window.addEventListener('message', function(ev){
    if (ev.origin !== window.origin) return;
    var d = ev.data;
    if (d && d.type === 'paperless-fill' && d.username != null && d.password != null) {
      var form = document.querySelector('form[method="post"]');
      if (!form) return;
      var user = form.querySelector('[name="username"], [name="login"]');
      var pass = form.querySelector('[name="password"]');
      if (user && pass) { user.value = d.username; pass.value = d.password; form.submit(); }
    }
  });
})();
</script>`;
    out = out.replace('</body>', script + '</body>');
  }
  return out;
}

function getSetCookies(response: Response): string[] {
  return (
    (response.headers as Headers & { getSetCookie?(): string[] }).getSetCookie?.() ?? []
  );
}

/** Strip Domain from cookies so they apply to our proxy host. */
function stripDomain(raw: string): string {
  return raw
    .replace(/\s*Domain=[^;]+;?/gi, ';')
    .replace(/;;/g, ';')
    .replace(/;\s*$/, '');
}

/**
 * Merge Set-Cookie values into an existing Cookie header.
 * Later values for the same cookie name overwrite earlier ones.
 */
function mergeCookies(existing: string, newSetCookies: string[]): string {
  const map = new Map<string, string>();
  for (const pair of existing.split(/;\s*/)) {
    const eq = pair.indexOf('=');
    if (eq > 0) map.set(pair.slice(0, eq).trim(), pair.slice(eq + 1));
  }
  for (const sc of newSetCookies) {
    const nameValue = sc.split(';')[0].trim();
    const eq = nameValue.indexOf('=');
    if (eq > 0) map.set(nameValue.slice(0, eq).trim(), nameValue.slice(eq + 1));
  }
  return Array.from(map.entries())
    .map(([k, v]) => `${k}=${v}`)
    .join('; ');
}

/**
 * Build the headers to send to Paperless, forwarding all relevant request
 * headers from the browser/SPA while overriding Origin/Referer to match the
 * internal hostname (required for Django CSRF).
 */
function buildProxyHeaders(request: NextRequest, target: string): Record<string, string> {
  // Match PAPERLESS_URL / CSRF_TRUSTED_ORIGINS, not host.docker.internal (see paperless-origin.ts).
  const headers: Record<string, string> = {
    'User-Agent': request.headers.get('user-agent') || 'wfm-unified/1.0',
    Accept: request.headers.get('accept') || '*/*',
    Referer: paperlessPublicRefererForTarget(target),
    Origin: getPaperlessPublicOrigin(),
  };

  // Forward headers the Paperless SPA / DRF may depend on
  const forwardHeaders = [
    'accept-language',
    'authorization',
    'x-csrftoken',
    'x-requested-with',
    'content-type',
  ];
  for (const name of forwardHeaders) {
    const val = request.headers.get(name);
    if (val) headers[name] = val;
  }

  const cookie = request.headers.get('cookie');
  if (cookie) headers['Cookie'] = cookie;

  return headers;
}

/**
 * Fetch with redirect following that accumulates Set-Cookie headers from every
 * hop. This is critical for the login flow: the POST returns 302 with a
 * sessionid cookie, and the follow-up GET needs that cookie to load the
 * dashboard. By following redirects server-side we also avoid the
 * Next.js-308 ↔ Django-302 trailing-slash redirect loop.
 */
async function proxyFetch(
  url: string,
  opts: {
    method: string;
    headers: Record<string, string>;
    body?: string | ArrayBuffer;
    signal: AbortSignal;
  },
): Promise<{
  body: string | ArrayBuffer;
  status: number;
  contentType: string;
  allSetCookies: string[];
}> {
  let currentUrl = url;
  let method = opts.method;
  let body: string | ArrayBuffer | undefined = opts.body;
  let headers = { ...opts.headers };
  const allSetCookies: string[] = [];

  for (let i = 0; i <= MAX_REDIRECTS; i++) {
    const res = await fetch(currentUrl, {
      method,
      headers,
      body: method === 'POST' ? body : undefined,
      credentials: 'omit',
      redirect: 'manual',
      signal: opts.signal,
    });

    const sc = getSetCookies(res);
    allSetCookies.push(...sc);

    const contentType = res.headers.get('content-type') || '';
    const isLikelyBinary =
      contentType.includes('application/octet-stream') ||
      contentType.includes('application/pdf') ||
      contentType.includes('image/');

    if (res.status < 300 || res.status >= 400) {
      const body = isLikelyBinary ? await res.arrayBuffer() : await res.text();
      return { body, status: res.status, contentType, allSetCookies };
    }

    const loc = res.headers.get('location');
    if (!loc) {
      const body = isLikelyBinary ? await res.arrayBuffer() : await res.text();
      return { body, status: res.status, contentType, allSetCookies };
    }

    // Consume body so the connection can be reused
    await res.arrayBuffer().catch(() => {});

    // Resolve redirect target (relative → absolute)
    const origin = new URL(currentUrl).origin;
    currentUrl = loc.startsWith('http')
      ? loc
      : `${origin}${loc.startsWith('/') ? '' : '/'}${loc}`;

    // HTTP 302/303 changes method to GET
    method = 'GET';
    body = undefined;

    // Carry new cookies forward so Paperless sees the session on the next hop
    if (sc.length > 0) {
      headers = { ...headers, Cookie: mergeCookies(headers['Cookie'] || '', sc) };
    }

    // GET requests shouldn't carry Content-Type
    delete headers['Content-Type'];
  }

  throw new Error(`Too many redirects (>${MAX_REDIRECTS})`);
}

export async function GET(
  request: NextRequest,
  context: { params: Promise<{ path?: string[] }> },
) {
  const { path: pathSegments = [] } = await context.params;
  const rawPath = pathSegments.length > 0 ? `/${pathSegments.join('/')}` : '/';
  const path = ensureTrailingSlash(rawPath);
  const search = request.nextUrl.search;
  const base = getPaperlessBase();
  if (!base) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set' },
      { status: 502 },
    );
  }
  const target = `${base}${path}${search}`;
  const headers = buildProxyHeaders(request, target);

  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), TIMEOUT_MS);

  try {
    const result = await proxyFetch(target, {
      method: 'GET',
      headers,
      signal: ac.signal,
    });

    const respHeaders = new Headers();
    if (result.contentType) respHeaders.set('Content-Type', result.contentType);
    for (const sc of result.allSetCookies) respHeaders.append('Set-Cookie', stripDomain(sc));

    let body: string | ArrayBuffer = result.body;
    if (result.contentType.includes('text/html') && typeof result.body === 'string') {
      body = rewriteHtml(result.body);
    }

    return new NextResponse(body, { status: result.status, headers: respHeaders });
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    const isTimeout = err instanceof Error && err.name === 'AbortError';
    return NextResponse.json(
      {
        error: 'Proxy could not reach Paperless',
        details: isTimeout ? `Timeout after ${TIMEOUT_MS / 1000}s` : msg,
      },
      { status: 502 },
    );
  } finally {
    clearTimeout(timer);
  }
}

export async function POST(
  request: NextRequest,
  context: { params: Promise<{ path?: string[] }> },
) {
  let { path: pathSegments = [] } = await context.params;
  const search = request.nextUrl.search;
  const base = getPaperlessBase();
  if (!base) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set' },
      { status: 502 },
    );
  }

  if (pathSegments.length === 0) {
    pathSegments = ['accounts', 'login', ''];
  }
  const rawPath =
    pathSegments.length > 0 ? `/${pathSegments.filter(Boolean).join('/')}` : '/';
  const path = ensureTrailingSlash(rawPath);
  const target = `${base}${path}${search}`;
  const headers = buildProxyHeaders(request, target);

  // Use arrayBuffer() so multipart file uploads (images, PDFs) are forwarded byte-perfect.
  // request.text() corrupts binary data and can make Paperless see "application/octet-stream".
  let body: ArrayBuffer | undefined;
  try {
    body = await request.arrayBuffer();
  } catch {
    body = undefined;
  }

  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), TIMEOUT_MS);

  try {
    const result = await proxyFetch(target, {
      method: 'POST',
      headers,
      body: body && body.byteLength > 0 ? body : undefined,
      signal: ac.signal,
    });

    const respHeaders = new Headers();
    if (result.contentType) respHeaders.set('Content-Type', result.contentType);
    for (const sc of result.allSetCookies) respHeaders.append('Set-Cookie', stripDomain(sc));

    let respBody: string | ArrayBuffer = result.body;
    if (result.contentType.includes('text/html') && typeof result.body === 'string') {
      respBody = rewriteHtml(result.body);
    }

    return new NextResponse(respBody, { status: result.status, headers: respHeaders });
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    const isTimeout = err instanceof Error && err.name === 'AbortError';
    return NextResponse.json(
      {
        error: 'Proxy could not reach Paperless',
        details: isTimeout ? `Timeout after ${TIMEOUT_MS / 1000}s` : msg,
      },
      { status: 502 },
    );
  } finally {
    clearTimeout(timer);
  }
}

export async function PUT(
  request: NextRequest,
  context: { params: Promise<{ path?: string[] }> },
) {
  return POST(request, context);
}

export async function PATCH(
  request: NextRequest,
  context: { params: Promise<{ path?: string[] }> },
) {
  return POST(request, context);
}

export async function DELETE(
  request: NextRequest,
  context: { params: Promise<{ path?: string[] }> },
) {
  const { path: pathSegments = [] } = await context.params;
  const rawPath = pathSegments.length > 0 ? `/${pathSegments.join('/')}` : '/';
  const path = ensureTrailingSlash(rawPath);
  const search = request.nextUrl.search;
  const base = getPaperlessBase();
  if (!base) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set' },
      { status: 502 },
    );
  }
  const target = `${base}${path}${search}`;
  const headers = buildProxyHeaders(request, target);

  const ac = new AbortController();
  const timer = setTimeout(() => ac.abort(), TIMEOUT_MS);

  try {
    const result = await proxyFetch(target, {
      method: 'DELETE',
      headers,
      signal: ac.signal,
    });

    const respHeaders = new Headers();
    if (result.contentType) respHeaders.set('Content-Type', result.contentType);
    for (const sc of result.allSetCookies) respHeaders.append('Set-Cookie', stripDomain(sc));

    return new NextResponse(result.body, { status: result.status, headers: respHeaders });
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    const isTimeout = err instanceof Error && err.name === 'AbortError';
    return NextResponse.json(
      {
        error: 'Proxy could not reach Paperless',
        details: isTimeout ? `Timeout after ${TIMEOUT_MS / 1000}s` : msg,
      },
      { status: 502 },
    );
  } finally {
    clearTimeout(timer);
  }
}
