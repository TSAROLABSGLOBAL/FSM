import { API_CONFIG } from './api';
import { DEFAULT_ADMIN_PORTAL_PASSWORD, DEFAULT_MODELLING_PASSWORD } from './default-local-password';

export interface LoginCredentials {
  username: string;
  password: string;
}

export interface User {
  id: string;
  username: string;
  email: string;
  first_name: string;
  last_name: string;
  roles: string[];
}

export interface AuthResponse {
  access_token: string;
  expires_in: number;
  user: User;
}

class AuthService {
  constructor() {
    // Set up request interceptor to include auth token
    if (typeof window !== 'undefined') {
      this.setupInterceptors();
    }
  }

  /** Local dev: mock fallback for testuser; optional admin mock for local designer/admin testing. */
  private isEligibleForDevMockLogin(c: LoginCredentials): boolean {
    if (c.username === 'testuser' && c.password === 'test123') return true
    const allowAdminMock = process.env.NEXT_PUBLIC_ALLOW_ADMIN_DEV_MOCK === 'true'
    if (!allowAdminMock) return false
    if (c.username !== 'admin' && c.username !== 'admin@company.com') return false
    if (c.password === DEFAULT_ADMIN_PORTAL_PASSWORD || c.password === DEFAULT_MODELLING_PASSWORD) return true
    return false
  }

  /** When the monolith is down, allow local UI testing with known dev credentials. */
  private isEligibleForBackendUnreachableMock(c: LoginCredentials): boolean {
    if (process.env.NODE_ENV === 'production') return false
    if (c.username === 'testuser' && c.password === 'test123') return true
    if (c.username !== 'admin' && c.username !== 'admin@company.com') return false
    return (
      c.password === DEFAULT_ADMIN_PORTAL_PASSWORD || c.password === DEFAULT_MODELLING_PASSWORD
    )
  }

  private applyDevMockLogin(credentials: LoginCredentials, reason: string): AuthResponse {
    const mockResponse = this.buildDevMockLoginResponse(credentials)
    this.setToken(mockResponse.access_token)
    console.warn(`AuthService: ${reason}; using local dev mock login`)
    return mockResponse
  }

  private async readLoginErrorMessage(response: Response): Promise<string> {
    try {
      const body = await response.json()
      if (typeof body?.detail === 'string') return body.detail
      if (typeof body?.error === 'string') {
        const details = typeof body?.details === 'string' ? `: ${body.details}` : ''
        return `${body.error}${details}`
      }
    } catch {
      /* ignore */
    }
    if (response.status === 502 || response.status === 504) {
      return (
        'Cannot reach WFM backend (localhost:8080). Start it from the repo root: ./scripts/dev-up.sh'
      )
    }
    if (response.status === 404) {
      return 'Login endpoint not found. Check NEXT_PUBLIC_USE_BACKEND_PROXY and AUTH_SERVICE_INTERNAL_URL.'
    }
    return `Login failed (HTTP ${response.status}). Please try again later.`
  }

  private buildDevMockLoginResponse(credentials: LoginCredentials): AuthResponse {
    const mockToken = 'mock-jwt-token-for-development-' + credentials.username
    return {
      access_token: mockToken,
      expires_in: 3600,
      user: {
        id: 'mock-user-id',
        username: credentials.username,
        email: credentials.username + '@company.com',
        first_name: 'Test',
        last_name: 'User',
        roles: ['Admin', 'SuperAdmin'],
      },
    }
  }

  private setupInterceptors() {
    // For Next.js, we'll handle auth headers in individual requests
    // since we don't have axios interceptors in the same way
  }

  async login(credentials: LoginCredentials): Promise<AuthResponse> {
    try {
      console.log('AuthService: Attempting login with:', credentials);

      // Never allow weak local admin passwords, even in development.
      if (
        (credentials.username === 'admin' || credentials.username === 'admin@company.com') &&
        (credentials.password === 'admin' || credentials.password === 'admin123')
      ) {
        throw new Error('Invalid username, password, or tenant ID')
      }
      
      const controller = new AbortController();
      const timeoutId = setTimeout(() => controller.abort(), 15000);

      const response = await fetch(`${API_CONFIG.AUTH_SERVICE}${API_CONFIG.ENDPOINTS.AUTH.LOGIN}`, {
        method: 'POST',
        headers: {
          'Content-Type': API_CONFIG.HEADERS.CONTENT_TYPE,
        },
        body: JSON.stringify(credentials),
        signal: controller.signal,
      });

      clearTimeout(timeoutId);

      if (!response.ok) {
        if (response.status === 401) {
          if (this.isEligibleForDevMockLogin(credentials)) {
            const mockResponse = this.buildDevMockLoginResponse(credentials)
            this.setToken(mockResponse.access_token)
            console.log('AuthService: Backend returned 401; using local dev mock login')
            return mockResponse
          }
          let message = 'Invalid username, password, or tenant ID'
          try {
            const errBody = await response.json()
            if (typeof errBody?.detail === 'string') message = errBody.detail
          } catch {
            /* ignore */
          }
          throw new Error(message)
        } else if (response.status === 400) {
          const errorData = await response.json();
          throw new Error(errorData.detail || 'Invalid request data');
        } else {
          if (
            (response.status === 502 || response.status === 504) &&
            this.isEligibleForBackendUnreachableMock(credentials)
          ) {
            return this.applyDevMockLogin(
              credentials,
              `Backend unreachable (HTTP ${response.status})`,
            )
          }
          const message = await this.readLoginErrorMessage(response)
          throw new Error(message)
        }
      }

      const data: AuthResponse = await response.json();
      console.log('AuthService: Received response:', data);
      
      // Store the token
      this.setToken(data.access_token);
      console.log('AuthService: Token stored successfully:', !!data.access_token);
      console.log('AuthService: Token value:', data.access_token);
      
      return data;
    } catch (error: any) {
      const message = error instanceof Error ? error.message : String(error)
      const isExpectedAuthFailure =
        /incorrect username or password|invalid username, password, or tenant id/i.test(message)
      const isBackendUnreachable =
        /cannot reach wfm backend|failed to fetch|networkerror|aborterror|load failed/i.test(
          message,
        )
      if (isExpectedAuthFailure || isBackendUnreachable) {
        console.warn('AuthService: Login failed:', message)
      } else {
        console.warn('AuthService: Login error:', message)
      }

      // Fallback when auth service is unreachable (network / timeout / wrong port)
      if (
        this.isEligibleForDevMockLogin(credentials) ||
        this.isEligibleForBackendUnreachableMock(credentials)
      ) {
        return this.applyDevMockLogin(credentials, 'Auth service unreachable')
      }

      throw error instanceof Error ? error : new Error(message)
    }
  }

  async verifyToken(): Promise<{ valid: boolean; user?: User }> {
    try {
      const token = this.getToken();
      if (!token) {
        return { valid: false };
      }

      if (token.startsWith('mock-jwt-token-for-development-')) {
        return {
          valid: true,
          user: {
            id: 'authenticated-user',
            username: 'testuser',
            email: 'test@wfm.local',
            first_name: 'Test',
            last_name: 'User',
            roles: ['SuperAdmin'],
          },
        };
      }

      const controller = new AbortController();
      const timeoutId = setTimeout(() => controller.abort(), 8000);

      try {
        const response = await fetch(`${API_CONFIG.AUTH_SERVICE}${API_CONFIG.ENDPOINTS.AUTH.VERIFY}`, {
          method: 'POST',
          headers: {
            'Authorization': `${API_CONFIG.HEADERS.AUTHORIZATION} ${token}`,
            'Content-Type': API_CONFIG.HEADERS.CONTENT_TYPE,
          },
          credentials: 'include',
          signal: controller.signal,
        });

        clearTimeout(timeoutId);

        if (!response.ok) {
          return { valid: false };
        }

        const data = await response.json();
        if (data.valid && data.user) {
          return { valid: true, user: data.user as User };
        }
        return { valid: !!data.valid };
      } finally {
        clearTimeout(timeoutId);
      }
    } catch (error) {
      console.error('AuthService: Token verification failed:', error);
      const token = this.getToken();
      if (token?.startsWith('mock-jwt-token-for-development-')) {
        return {
          valid: true,
          user: {
            id: 'authenticated-user',
            username: 'testuser',
            email: 'test@wfm.local',
            first_name: 'Test',
            last_name: 'User',
            roles: ['SuperAdmin'],
          },
        };
      }
      return { valid: false };
    }
  }

  getToken(): string | null {
    if (typeof window === 'undefined') return null;
    return localStorage.getItem('access_token');
  }

  setToken(token: string): void {
    if (typeof window === 'undefined') return;
    localStorage.setItem('access_token', token);
  }

  removeToken(): void {
    if (typeof window === 'undefined') return;
    localStorage.removeItem('access_token');
    document.cookie = 'msal_id_token=; path=/; max-age=0';
    document.cookie = 'msal_access_token=; path=/; max-age=0';
  }

  logout(): void {
    this.removeToken();
  }

  isAuthenticated(): boolean {
    return !!this.getToken();
  }

  // Helper method to add auth headers to requests
  getAuthHeaders(): Record<string, string> {
    const token = this.getToken();
    return {
      'Content-Type': API_CONFIG.HEADERS.CONTENT_TYPE,
      ...(token && { 'Authorization': `${API_CONFIG.HEADERS.AUTHORIZATION} ${token}` }),
    };
  }
}

export const authService = new AuthService();
