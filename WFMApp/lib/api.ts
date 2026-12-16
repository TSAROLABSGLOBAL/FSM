// When true, browser calls same-origin /api/backend/* and Next.js server proxies to internal backend URLs (enterprise: backends stay VNet-only).
const USE_BACKEND_PROXY = typeof window !== 'undefined' && process.env.NEXT_PUBLIC_USE_BACKEND_PROXY === 'true';

const PROXY_BASE = '/api/backend';

// Auth service paths: in proxy mode use /api/backend/auth/login (proxy maps → /auth/login on config_service).
const AUTH_LOGIN_PATH = USE_BACKEND_PROXY ? '/login' : '/auth/login';
const AUTH_VERIFY_PATH = USE_BACKEND_PROXY ? '/verify' : '/auth/verify';
const AUTH_REFRESH_PATH = USE_BACKEND_PROXY ? '/refresh' : '/auth/refresh';

// API Configuration for Next.js
export const API_CONFIG = {
  // Backend service URLs (proxy mode: same-origin paths; direct mode: full URLs from env or localhost)
  AUTH_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/auth` : (process.env.NEXT_PUBLIC_AUTH_SERVICE_URL || 'http://localhost:8080'),
  API_GATEWAY: USE_BACKEND_PROXY ? `${PROXY_BASE}/auth` : (process.env.NEXT_PUBLIC_API_GATEWAY_URL || 'http://localhost:8080'),
  VENDOR_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/vendor` : (process.env.NEXT_PUBLIC_VENDOR_SERVICE_URL || 'http://localhost:8080'),
  ORDER_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/order` : (process.env.NEXT_PUBLIC_ORDER_SERVICE_URL || 'http://localhost:8080'),
  SCHEDULER_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/scheduler` : (process.env.NEXT_PUBLIC_SCHEDULER_SERVICE_URL || 'http://localhost:8080'),
  TASK_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/task` : (process.env.NEXT_PUBLIC_TASK_SERVICE_URL || 'http://localhost:8080'),
  PROCESS_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/process` : (process.env.NEXT_PUBLIC_PROCESS_SERVICE_URL || 'http://localhost:8080'),
  // Use server-side /api/paperless/rest so POST/PATCH (custom fields, tags, uploads) avoid Django CSRF via /api/backend/paperless.
  PAPERLESS_SERVICE: USE_BACKEND_PROXY ? '/api/paperless/rest' : (process.env.NEXT_PUBLIC_PAPERLESS_SERVICE_URL || 'http://localhost:8020'),
  SCHEDULING_SERVICE: USE_BACKEND_PROXY ? `${PROXY_BASE}/scheduling` : (process.env.NEXT_PUBLIC_SCHEDULING_SERVICE_URL || 'http://localhost:8025'),
  /** Open Paperless UI: when using backend proxy, use in-app route; else direct URL (set NEXT_PUBLIC_PAPERLESS_UI_URL in cloud). */
  PAPERLESS_UI_URL: USE_BACKEND_PROXY ? '/documents/paperless' : (process.env.NEXT_PUBLIC_PAPERLESS_UI_URL || process.env.NEXT_PUBLIC_PAPERLESS_SERVICE_URL || 'http://localhost:8020'),
  /** Base for document links (View in Paperless, etc.). When proxy, use UI proxy path so links work in same origin. */
  PAPERLESS_UI_DOC_BASE: USE_BACKEND_PROXY ? '/api/paperless-ui' : (process.env.NEXT_PUBLIC_PAPERLESS_UI_URL || process.env.NEXT_PUBLIC_PAPERLESS_SERVICE_URL || 'http://localhost:8020'),

  // Service endpoints
  ENDPOINTS: {
    AUTH: {
      LOGIN: AUTH_LOGIN_PATH,
      VERIFY: AUTH_VERIFY_PATH,
      REFRESH: AUTH_REFRESH_PATH,
    },
    USERS: {
      LIST: '/users',
      CREATE: '/users',
      GET: (id: string) => `/users/${id}`,
      UPDATE: (id: string) => `/users/${id}`,
      DELETE: (id: string) => `/users/${id}`,
    },
    ROLES: {
      LIST: '/roles',
      CREATE: '/roles',
      GET: (id: string) => `/roles/${id}`,
      UPDATE: (id: string) => `/roles/${id}`,
      DELETE: (id: string) => `/roles/${id}`,
    },
    TENANTS: {
      LIST: '/tenants',
      CREATE: '/tenants',
      GET: (id: string) => `/tenants/${id}`,
      UPDATE: (id: string) => `/tenants/${id}`,
      DELETE: (id: string) => `/tenants/${id}`,
    },
  },

  // HTTP headers
  HEADERS: {
    CONTENT_TYPE: 'application/json',
    AUTHORIZATION: 'Bearer',
  },

  // Timeouts
  TIMEOUTS: {
    REQUEST: 30000, // 30 seconds
    AUTH_REFRESH: 5000, // 5 seconds
  },
};

// Environment-specific configuration
export const ENV_CONFIG = {
  isDevelopment: process.env.NODE_ENV === 'development',
  isProduction: process.env.NODE_ENV === 'production',
  isTest: process.env.NODE_ENV === 'test',
};
