import { NextRequest, NextResponse } from 'next/server';

const TIMEOUT_MS = 15_000;

function getPaperlessBase(): string {
  return (process.env.PAPERLESS_SERVICE_INTERNAL_URL || '').replace(/\/$/, '');
}

/**
 * GET: Diagnostic only. Returns whether server-side env is set for auto-connect.
 * No secrets are returned. Use this to troubleshoot "Documents list empty" in cloud.
 */
export async function GET() {
  const base = getPaperlessBase();
  const adminUser = process.env.PAPERLESS_ADMIN_USER || '';
  const adminPassword = process.env.PAPERLESS_ADMIN_PASSWORD || '';

  const diag: Record<string, boolean | string> = {
    PAPERLESS_SERVICE_INTERNAL_URL_set: !!base,
    PAPERLESS_ADMIN_USER_set: !!adminUser,
    PAPERLESS_ADMIN_PASSWORD_set: !!adminPassword,
    hint: '',
  };

  if (!base) {
    diag.hint = 'Set PAPERLESS_SERVICE_INTERNAL_URL on the wfmApp container (e.g. http://paperless-app:8000).';
    return NextResponse.json(diag);
  }
  if (!adminUser || !adminPassword) {
    diag.hint = 'Set PAPERLESS_ADMIN_USER and PAPERLESS_ADMIN_PASSWORD on the wfmApp container for auto-connect. Or use Connect and sign in manually.';
    return NextResponse.json(diag);
  }

  // Optional: quick reachability check (don't expose internal URL in response)
  try {
    const res = await fetch(`${base}/api/`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      signal: AbortSignal.timeout(5000),
    });
    diag.paperless_reachable =
      res.ok || res.status === 401 || (res.status >= 300 && res.status < 400);
  } catch (e) {
    diag.paperless_reachable = false;
    diag.reach_error = e instanceof Error ? e.message : String(e);
  }
  diag.hint = 'Env looks set. If list still empty, check Network tab for /api/paperless-ui/token (POST) and /api/paperless/rest/api/documents/ (GET).';

  return NextResponse.json(diag);
}

/**
 * Server-side Paperless API token endpoint.
 *
 * In the cloud, NEXT_PUBLIC_PAPERLESS_USER / PASSWORD aren't baked into the
 * client bundle (they're not Docker build args). So the Documents page can't
 * auto-connect to the Paperless API.
 *
 * This route solves it: the server uses runtime env vars to obtain a Paperless
 * API token and returns it to the client. No credentials are exposed in the
 * client bundle.
 *
 * POST with optional { username, password } body.
 * - If provided, uses those credentials.
 * - If omitted, falls back to PAPERLESS_ADMIN_USER / PAPERLESS_ADMIN_PASSWORD env.
 */
export async function POST(request: NextRequest) {
  const base = getPaperlessBase();
  if (!base) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set' },
      { status: 502 },
    );
  }

  let username = '';
  let password = '';

  try {
    const body = await request.json();
    username = body.username || '';
    password = body.password || '';
  } catch {
    // no body — use env fallback
  }

  if (!username || !password) {
    username = process.env.PAPERLESS_ADMIN_USER || '';
    password = process.env.PAPERLESS_ADMIN_PASSWORD || '';
  }

  if (!username || !password) {
    return NextResponse.json(
      { error: 'No credentials provided and PAPERLESS_ADMIN_USER / PAPERLESS_ADMIN_PASSWORD not set' },
      { status: 400 },
    );
  }

  try {
    const res = await fetch(`${base}/api/token/`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'User-Agent': 'wfm-unified/1.0',
      },
      body: JSON.stringify({ username, password }),
      signal: AbortSignal.timeout(TIMEOUT_MS),
    });

    if (!res.ok) {
      const text = await res.text().catch(() => '');
      return NextResponse.json(
        { error: 'Paperless authentication failed', details: text },
        { status: res.status },
      );
    }

    const data = await res.json();
    return NextResponse.json({ token: data.token });
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    return NextResponse.json(
      { error: 'Could not reach Paperless', details: msg },
      { status: 502 },
    );
  }
}
