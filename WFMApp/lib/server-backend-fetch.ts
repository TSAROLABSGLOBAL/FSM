/**
 * Helpers for Next.js route handlers that fetch Python backends from the same machine.
 * Node's fetch to `http://localhost:PORT` can resolve to IPv6 (::1) while Docker publishes
 * ports on IPv4 only — connection fails with a generic "fetch failed". Prefer 127.0.0.1.
 */
export function normalizeLoopbackForServerFetch(raw: string): string {
  const trimmed = raw.trim().replace(/\/$/, '');
  if (!trimmed) return trimmed;
  try {
    const u = new URL(trimmed);
    if (u.hostname === 'localhost') {
      u.hostname = '127.0.0.1';
    }
    return u.toString().replace(/\/$/, '');
  } catch {
    return trimmed;
  }
}

export function resolveBackendBaseUrl(
  internal: string | undefined,
  nextPublic: string | undefined,
  fallback: string
): string {
  const raw = internal?.trim() || nextPublic?.trim() || fallback;
  return normalizeLoopbackForServerFetch(raw);
}

export function formatBackendFetchError(label: string, url: string, e: unknown): string {
  const msg = e instanceof Error ? e.message : String(e);
  let extra = '';
  if (e instanceof Error && e.cause !== undefined) {
    extra = e.cause instanceof Error ? ` (${e.cause.message})` : ` (${String(e.cause)})`;
  }
  return `${label}: ${url} — ${msg}${extra}. Ensure order (8008), process (8010), and vendor (8009) are running; set ORDER_SERVICE_INTERNAL_URL / PROCESS_SERVICE_INTERNAL_URL / VENDOR_SERVICE_INTERNAL_URL in .env.local if you use different hosts or ports.`;
}
