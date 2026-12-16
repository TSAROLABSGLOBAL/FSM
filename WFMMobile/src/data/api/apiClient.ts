// Data Layer: Axios API Client
// Connects to all backend microservices with JWT auth injection.
// Falls back gracefully when services are unreachable.

import axios, { AxiosInstance, AxiosError, InternalAxiosRequestConfig } from 'axios';
import { Platform } from 'react-native';

// ─── Mock / Real Mode Toggle ─────────────────────────────────────────────────
// When true, every service layer skips real API calls and uses mock data only.
// Controlled by EXPO_PUBLIC_USE_MOCK in .env — restart Expo after changing.
export function isMockMode(): boolean {
    return process.env.EXPO_PUBLIC_USE_MOCK === 'true';
}

/** Accepted by WFMBackend JwtAuthenticationFilter when real login is unavailable (dev / mock fallback). */
export const BACKEND_DEV_MOCK_JWT = 'mock-jwt-token-for-development';

// ─── Config ──────────────────────────────────────────────────────────────────
// Gateway mode: set EXPO_PUBLIC_API_GATEWAY_URL to a single URL (e.g. an ngrok
// tunnel to the Caddy reverse proxy on port 9000). All service requests are
// routed through path-prefix handles: /config-svc, /order-svc, etc.
// When unset, individual per-service URLs (or the host + port fallback) are used.
/**
 * On Android emulator, localhost / 127.0.0.1 refer to the emulator, not the dev PC.
 * Map them to 10.0.2.2 (host loopback). iOS simulator keeps localhost → host.
 * Does not rewrite LAN IPs (physical devices still need e.g. 192.168.x.x).
 */
function rewriteLocalhostForAndroid(url: string): string {
    if (Platform.OS !== 'android') return url;
    if (process.env.EXPO_PUBLIC_USE_ADB_REVERSE === 'true') return url;
    try {
        const parsed = new URL(url);
        const host = parsed.hostname.toLowerCase();
        if (host !== 'localhost' && host !== '127.0.0.1') return url;
        parsed.hostname = '10.0.2.2';
        return parsed.href;
    } catch {
        return url;
    }
}

const GATEWAY_URL_RAW = process.env.EXPO_PUBLIC_API_GATEWAY_URL;
const GATEWAY_URL = GATEWAY_URL_RAW ? rewriteLocalhostForAndroid(GATEWAY_URL_RAW.trim()) : undefined;

/** Host only (no scheme); default 10.0.2.2 targets host from Android emulator */
function normalizeApiHost(raw: string | undefined): string {
    if (!raw?.trim()) return '10.0.2.2';
    let h = raw.trim().replace(/^https?:\/\//i, '').replace(/\/$/, '');
    h = h.split('/')[0]?.trim() || '10.0.2.2';
    const lower = h.toLowerCase();
    if (Platform.OS === 'android' && (lower === 'localhost' || lower === '127.0.0.1')) {
        return '10.0.2.2';
    }
    return h;
}

const BASE_HOST = normalizeApiHost(process.env.EXPO_PUBLIC_API_HOST);

function serviceBase(explicit: string | undefined, portFallback: string): string {
    const raw = explicit?.trim() || `http://${BASE_HOST}${portFallback}`;
    return rewriteLocalhostForAndroid(raw);
}

/** wfmIntegrated monolith: one Spring Boot app serves auth, orders, process, vendor, tasks on :8080 */
const MONOLITH_URL_RAW = process.env.EXPO_PUBLIC_WFM_BACKEND_URL;
const MONOLITH_URL = MONOLITH_URL_RAW ? rewriteLocalhostForAndroid(MONOLITH_URL_RAW.trim()) : undefined;
const USE_NGROK =
    (GATEWAY_URL ?? '').includes('ngrok') || (MONOLITH_URL ?? '').includes('ngrok');

const AUTH_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/config-svc`
      : serviceBase(process.env.EXPO_PUBLIC_AUTH_URL, ':8080');
const ORDER_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/order-svc`
      : serviceBase(process.env.EXPO_PUBLIC_ORDER_URL, ':8080');
const VENDOR_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/vendor-svc`
      : serviceBase(process.env.EXPO_PUBLIC_VENDOR_URL, ':8080');
const PROCESS_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/process-svc`
      : serviceBase(process.env.EXPO_PUBLIC_PROCESS_URL, ':8080');
const TASK_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/task-svc`
      : serviceBase(process.env.EXPO_PUBLIC_TASK_URL, ':8080');
const SCHEDULER_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/scheduler-svc`
      : serviceBase(process.env.EXPO_PUBLIC_SCHEDULER_URL, ':8080');
const NOTIFICATION_BASE_URL = MONOLITH_URL
    ? MONOLITH_URL
    : GATEWAY_URL
      ? `${GATEWAY_URL}/notification-svc`
      : serviceBase(process.env.EXPO_PUBLIC_NOTIFICATION_URL, ':8080');

const TOKEN_KEY = 'wfm_access_token';

export const apiBaseUrls = {
    auth: AUTH_BASE_URL,
};

// ─── Token Helper ─────────────────────────────────────────────────────────────
// expo-secure-store is native-only; lazily imported to avoid crashing on web.
let _secureStore: typeof import('expo-secure-store') | null = null;
async function getSecureStore() {
    if (Platform.OS === 'web') return null;
    if (!_secureStore) {
        try { _secureStore = await import('expo-secure-store'); } catch { return null; }
    }
    return _secureStore;
}

/** JWT `user_id` / `sub` — matches notification recipient ids from the monolith. */
export async function getAuthenticatedUserId(): Promise<string | null> {
    const token = await tokenStorage.get();
    if (!token) return null;
    try {
        const base64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
        const json = decodeURIComponent(
            atob(base64)
                .split('')
                .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
                .join(''),
        );
        const payload = JSON.parse(json);
        const id = payload.user_id ?? payload.sub;
        return typeof id === 'string' && id.trim() ? id : null;
    } catch {
        return null;
    }
}

export const tokenStorage = {
    async get(): Promise<string | null> {
        if (Platform.OS === 'web') {
            try { return localStorage.getItem(TOKEN_KEY); } catch { return null; }
        }
        const store = await getSecureStore();
        return store ? store.getItemAsync(TOKEN_KEY) : null;
    },
    async set(token: string): Promise<void> {
        if (Platform.OS === 'web') {
            try { localStorage.setItem(TOKEN_KEY, token); } catch { /* noop */ }
            return;
        }
        const store = await getSecureStore();
        if (store) await store.setItemAsync(TOKEN_KEY, token);
    },
    async clear(): Promise<void> {
        if (Platform.OS === 'web') {
            try { localStorage.removeItem(TOKEN_KEY); } catch { /* noop */ }
            return;
        }
        const store = await getSecureStore();
        if (store) await store.deleteItemAsync(TOKEN_KEY);
    },
};

// ─── Create Axios Instances ───────────────────────────────────────────────────
function createClient(baseURL: string, timeout = 15000): AxiosInstance {
    const client = axios.create({
        baseURL,
        timeout,
        headers: { 'Content-Type': 'application/json' },
    });

    client.interceptors.request.use(async (config: InternalAxiosRequestConfig) => {
        if (USE_NGROK) {
            config.headers['ngrok-skip-browser-warning'] = 'true';
        }
        // Let the runtime set multipart boundary (required for React Native uploads).
        if (typeof FormData !== 'undefined' && config.data instanceof FormData) {
            delete config.headers['Content-Type'];
        }
        const token = await tokenStorage.get();
        if (token) {
            config.headers['Authorization'] = `Bearer ${token}`;
        }
        return config;
    });

    client.interceptors.response.use(
        (res) => res,
        (err: AxiosError) => {
            if (err.response?.status === 401) {
                tokenStorage.clear();
            }
            return Promise.reject(err);
        }
    );

    return client;
}

export const authApiClient     = createClient(AUTH_BASE_URL);
export const orderApiClient    = createClient(ORDER_BASE_URL);
export const vendorApiClient   = createClient(VENDOR_BASE_URL);
export const processApiClient  = createClient(PROCESS_BASE_URL);
export const taskApiClient     = createClient(TASK_BASE_URL, 30000);
export const schedulerApiClient = createClient(SCHEDULER_BASE_URL);
export const notificationApiClient = createClient(NOTIFICATION_BASE_URL);

/** Resolved backend base URL (for vision multipart uploads on device). */
export function getTaskApiBaseUrl(): string {
    return String(TASK_BASE_URL ?? '').replace(/\/$/, '');
}

export function usesNgrokTunnel(): boolean {
    return USE_NGROK;
}
