/**
 * Diagnostic: GET /api/backend/status
 * Returns 200 with which proxy services are configured (no URLs exposed).
 * Use this to confirm the proxy app is deployed and env vars are set.
 */
import { NextResponse } from 'next/server';

const SERVICE_ENV_KEYS: Record<string, string> = {
  order: 'ORDER_SERVICE_INTERNAL_URL',
  process: 'PROCESS_SERVICE_INTERNAL_URL',
  vendor: 'VENDOR_SERVICE_INTERNAL_URL',
  auth: 'AUTH_SERVICE_INTERNAL_URL',
  scheduler: 'SCHEDULER_SERVICE_INTERNAL_URL',
  scheduling: 'SCHEDULING_SERVICE_INTERNAL_URL',
  task: 'TASK_SERVICE_INTERNAL_URL',
  paperless: 'PAPERLESS_SERVICE_INTERNAL_URL',
  intservices: 'INT_SERVICES_INTERNAL_URL',
};

const SERVICES = Object.keys(SERVICE_ENV_KEYS);

export async function GET() {
  const configured = SERVICES.filter((s) => {
    const key = SERVICE_ENV_KEYS[s];
    const val = key ? process.env[key] : '';
    return typeof val === 'string' && val.trim().length > 0;
  });
  return NextResponse.json({
    ok: true,
    message: 'Proxy route is active',
    configured_services: configured,
    missing_services: SERVICES.filter((s) => !configured.includes(s)),
  });
}
