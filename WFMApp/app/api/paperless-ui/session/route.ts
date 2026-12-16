import { NextRequest, NextResponse } from 'next/server';
import { getPaperlessPublicOrigin, paperlessPublicRefererForTarget } from '@/lib/paperless-origin';

const TIMEOUT_MS = 15_000;

function getPaperlessBase(): string {
  const base = process.env.PAPERLESS_SERVICE_INTERNAL_URL || '';
  return base.replace(/\/$/, '');
}

/**
 * Establish a Paperless-ngx web session so the user can open the dashboard without logging in again.
 * POST with { username, password }. On success, sets the session cookie on the response so the
 * browser is logged in when loading /api/paperless-ui/ in the iframe.
 */
export async function POST(request: NextRequest) {
  const base = getPaperlessBase();
  if (!base) {
    return NextResponse.json(
      { error: 'PAPERLESS_SERVICE_INTERNAL_URL is not set' },
      { status: 502 }
    );
  }

  let body: { username?: string; password?: string };
  try {
    body = await request.json();
  } catch {
    return NextResponse.json({ error: 'Invalid JSON body' }, { status: 400 });
  }
  const username = body.username ?? '';
  const password = body.password ?? '';
  if (!username || !password) {
    return NextResponse.json(
      { error: 'username and password are required' },
      { status: 400 }
    );
  }

  const signal = AbortSignal.timeout(TIMEOUT_MS);

  const publicOrigin = getPaperlessPublicOrigin();
  const loginUrl = `${base}/accounts/login/`;

  // 1) GET login page to obtain CSRF cookie and token
  const getRes = await fetch(loginUrl, {
    method: 'GET',
    headers: {
      Accept: 'text/html',
      'User-Agent': 'wfm-unified/1.0',
      Origin: publicOrigin,
      Referer: paperlessPublicRefererForTarget(loginUrl),
    },
    signal,
  });
  if (!getRes.ok) {
    return NextResponse.json(
      { error: 'Could not load Paperless login page' },
      { status: 502 }
    );
  }

  const loginHtml = await getRes.text();
  const csrfMatch = loginHtml.match(
    /name=["']csrfmiddlewaretoken["']\s+value=["']([^"']+)["']/
  );
  const csrfToken = csrfMatch?.[1] ?? '';
  if (!csrfToken) {
    return NextResponse.json(
      { error: 'Could not parse CSRF token from Paperless' },
      { status: 502 }
    );
  }

  const cookies = getRes.headers.getSetCookie?.() ?? [];
  const cookieHeader = cookies.map((c) => c.split(';')[0].trim()).join('; ');

  // 2) Detect the username field name (allauth uses "login", older Django uses "username")
  const usernameField = loginHtml.includes('name="login"') ? 'login' : 'username';

  const formBody = new URLSearchParams({
    csrfmiddlewaretoken: csrfToken,
    [usernameField]: username,
    password,
  }).toString();

  const postRes = await fetch(loginUrl, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/x-www-form-urlencoded',
      Accept: 'text/html',
      Cookie: cookieHeader,
      Referer: paperlessPublicRefererForTarget(loginUrl),
      Origin: publicOrigin,
      'User-Agent': 'wfm-unified/1.0',
    },
    body: formBody,
    redirect: 'manual',
    signal,
  });

  // 3) Success = redirect (302); then forward Set-Cookie so browser gets the session
  if (postRes.status >= 300 && postRes.status < 400) {
    const outHeaders = new Headers();
    const setCookies = postRes.headers.getSetCookie?.() ?? [];
    for (const raw of setCookies) {
      const rewritten = raw
        .replace(/\s*Domain=[^;]+;?/gi, ';')
        .replace(/;;/g, ';')
        .replace(/;\s*$/, '');
      outHeaders.append('Set-Cookie', rewritten);
    }
    return NextResponse.json({ success: true }, { status: 200, headers: outHeaders });
  }

  return NextResponse.json(
    { error: 'Login failed', success: false },
    { status: 401 }
  );
}
