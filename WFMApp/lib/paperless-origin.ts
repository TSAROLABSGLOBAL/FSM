/**
 * Public Origin/Referer for Django/Paperless CSRF when the Next server calls
 * `PAPERLESS_SERVICE_INTERNAL_URL` (e.g. host.docker.internal:8020). Those must align with
 * PAPERLESS_URL / PAPERLESS_CSRF_TRUSTED_ORIGINS (often http://localhost:8020).
 */

export function getPaperlessPublicOrigin(): string {
  const explicit = process.env.PAPERLESS_API_ORIGIN?.replace(/\/$/, '');
  if (explicit) return explicit;
  const internal = process.env.PAPERLESS_SERVICE_INTERNAL_URL || '';
  try {
    const u = new URL(internal);
    if (u.hostname === 'host.docker.internal' || u.hostname === '127.0.0.1') {
      return `http://localhost:${u.port || '8020'}`;
    }
    return `${u.protocol}//${u.host}`;
  } catch {
    return 'http://localhost:8020';
  }
}

/** Referer for a full upstream URL (path + search), using the public origin. */
export function paperlessPublicRefererForTarget(target: string): string {
  const origin = getPaperlessPublicOrigin();
  try {
    const u = new URL(target);
    return `${origin}${u.pathname}${u.search}`;
  } catch {
    return `${origin}/`;
  }
}

/** CSRF headers for REST proxy (Referer is site root, matching prior behavior). */
export function paperlessCsrfHeadersForRest(): { Origin: string; Referer: string } {
  const o = getPaperlessPublicOrigin();
  return { Origin: o, Referer: `${o}/` };
}
