// Auth Context — real auth by default; optional mock fallback via env flag.
import React, { createContext, useContext, useEffect, useState, useCallback, useRef } from 'react';
import { Platform } from 'react-native';
import { AuthSession, User, UserRole } from '../../domain/entities/User';
import { apiBaseUrls, authApiClient, tokenStorage, isMockMode, BACKEND_DEV_MOCK_JWT } from '../../data/api/apiClient';
import { vendorService } from '../../data/api/vendorService';
import { mockAuthService } from '../../data/mock/MockAuthService';
import { notificationService } from '../../data/api/notificationService';
import {
    registerTechnicianPushToken,
} from '../../services/pushNotifications';

interface AuthContextValue {
    session: AuthSession | null;
    user: User | null;
    role: UserRole | null;
    isLoading: boolean;
    loginWithEmail: (email: string, password: string) => Promise<void>;
    loginWithGoogle: () => Promise<void>;
    register: (name: string, email: string, password: string) => Promise<void>;
    logout: () => Promise<void>;
    updateUser: (updates: Partial<User>) => void;
    error: string | null;
    clearError: () => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function decodeJwtPayload(token: string): Record<string, any> {
    try {
        const base64 = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
        const json = decodeURIComponent(
            atob(base64).split('').map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2)).join('')
        );
        return JSON.parse(json);
    } catch {
        return {};
    }
}

function mapBackendUser(data: any): User {
    const email = data.email ?? '';
    const username = data.username ?? '';
    const fallbackName = data.name ?? username;
    const derivedName = (() => {
        const source = email || username;
        const local = source.includes('@') ? source.split('@')[0] : source;
        const words = local.split(/[._-]+/).filter(Boolean);
        if (!words.length) return 'User';
        return words.map((word: string) => word.charAt(0).toUpperCase() + word.slice(1)).join(' ');
    })();
    const firstName = data.first_name && !String(data.first_name).includes('@') ? data.first_name : '';
    const name = firstName
        ? `${data.first_name} ${data.last_name ?? ''}`.trim()
        : fallbackName && !String(fallbackName).includes('@')
            ? fallbackName
            : derivedName;

    return {
        id: data.id ?? data.user_id ?? 'unknown',
        name,
        email,
        role: mapRole(data.roles ?? data.role),
        vendorId: data.vendor_id,
        vendorName: data.vendor_name,
        skills: data.skills ?? [],
        phone: data.phone ?? data.contact_phone,
        address: data.address,
        schedule: data.schedule,
        maxConcurrentTasks: data.max_concurrent_tasks,
        status: data.status ?? 'active',
    };
}

async function enrichTechnicianProfile(user: User): Promise<User> {
    if (user.role !== 'technician' || !user.email) return user;
    if (isMockMode()) return user;
    try {
        const technicians = await vendorService.getAllTechnicians();
        const match = technicians.find(
            (tech) => tech.email?.toLowerCase() === user.email.toLowerCase(),
        );
        if (!match) return user;
        return {
            ...user,
            ...match,
            id: match.id || user.id,
            role: 'technician',
            email: match.email || user.email,
        };
    } catch {
        return user;
    }
}

function isMockAccessToken(token: string | undefined): boolean {
    return !!token && token.startsWith('mock_token_');
}

async function syncBackendTokenForSession(session: AuthSession | null): Promise<void> {
    if (!session) return;
    if (isMockMode()) return;
    if (isMockAccessToken(session.accessToken)) {
        await tokenStorage.set(BACKEND_DEV_MOCK_JWT);
    }
}

function allowMockFallback(): boolean {
    return process.env.EXPO_PUBLIC_ALLOW_AUTH_MOCK_FALLBACK === 'true';
}

function mapRole(roles: any): UserRole {
    if (Array.isArray(roles)) {
        if (roles.includes('admin') || roles.includes('superadmin')) return 'admin';
        if (roles.includes('manager') || roles.includes('supervisor')) return 'manager';
        return 'technician';
    }
    if (typeof roles === 'string') {
        if (roles === 'admin' || roles === 'superadmin') return 'admin';
        if (roles === 'manager' || roles === 'supervisor') return 'manager';
    }
    return 'technician';
}

async function tryRealLogin(email: string, password: string): Promise<AuthSession> {
    // Backend expects `username` field
    const resp = await authApiClient.post<{
        access_token: string;
        token_type?: string;
        expires_in?: number;
        user?: any;
    }>('/auth/login', { username: email, password });

    const token = resp.data.access_token;
    await tokenStorage.set(token);

    const payload = decodeJwtPayload(token);
    let user = resp.data.user
        ? mapBackendUser(resp.data.user)
        : mapBackendUser({ ...payload, user_id: payload.sub ?? payload.user_id });
    user = await enrichTechnicianProfile(user);

    return {
        accessToken: token,
        user,
        expiresAt: payload.exp ? payload.exp * 1000 : Date.now() + (resp.data.expires_in ?? 86400) * 1000,
    };
}

async function tryRestoreSession(): Promise<AuthSession | null> {
    if (isMockMode()) return mockAuthService.getStoredSession();

    const token = await tokenStorage.get();
    if (token) {
        try {
            const resp = await authApiClient.post<{ valid: boolean; user?: any }>('/auth/verify', null, {
                headers: { Authorization: `Bearer ${token}` },
            });
            if (resp.data.valid && resp.data.user) {
                let user = mapBackendUser(resp.data.user);
                user = await enrichTechnicianProfile(user);
                const payload = decodeJwtPayload(token);
                return { accessToken: token, user, expiresAt: payload.exp ? payload.exp * 1000 : Date.now() + 86400000 };
            }
        } catch {
            // Token invalid or service down — drop stale JWT so protected APIs are not sent a bad token.
            await tokenStorage.clear();
        }
    }
    if (!allowMockFallback()) return null;
    const mock = await mockAuthService.getStoredSession();
    if (mock) {
        await syncBackendTokenForSession(mock);
    }
    return mock;
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
    const [session, setSession] = useState<AuthSession | null>(null);
    const [isLoading, setIsLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);
    const sessionRef = useRef<AuthSession | null>(null);
    sessionRef.current = session;

    useEffect(() => {
        tryRestoreSession()
            .then(async (s) => {
                if (s) await syncBackendTokenForSession(s);
                setSession(s);
            })
            .catch(() => {})
            .finally(() => setIsLoading(false));
    }, []);

    // Register Expo push token after login / restore (technicians only; native + real JWT).
    useEffect(() => {
        if (!session?.user || session.user.role !== 'technician') return;
        if (isMockMode()) return;
        if (isMockAccessToken(session.accessToken)) return;
        if (Platform.OS === 'web') return;
        if (process.env.EXPO_PUBLIC_DISABLE_PUSH === 'true') return;

        (async () => {
            try {
                await registerTechnicianPushToken();
            } catch (e) {
                console.warn('[push] registration error', e);
            }
        })();
    }, [session?.user?.id, session?.user?.role, session?.accessToken]);

    const loginWithEmail = useCallback(async (email: string, password: string) => {
        setError(null);
        setIsLoading(true);
        try {
            if (isMockMode()) {
                await tokenStorage.clear();
                const s = await mockAuthService.loginWithEmail(email, password);
                setSession(s);
            } else {
                try {
                    const s = await tryRealLogin(email, password);
                    setSession(s);
                } catch (realErr: any) {
                    const status = realErr?.response?.status;
                    const detail = realErr?.response?.data?.detail;
                    const msg = status === 404
                        ? `Login endpoint not found at ${apiBaseUrls.auth}/auth/login`
                        : detail ?? realErr?.message ?? 'Login failed';
                    if (allowMockFallback()) {
                        try {
                            await tokenStorage.clear();
                            const s = await mockAuthService.loginWithEmail(email, password);
                            await syncBackendTokenForSession(s);
                            setSession(s);
                        } catch {
                            setError(msg);
                            throw new Error(msg);
                        }
                    } else {
                        setError(msg);
                        throw new Error(msg);
                    }
                }
            }
        } catch (e: any) {
            if (!error) {
                const msg = e?.message ?? 'Login failed';
                setError(msg);
            }
            throw e;
        } finally {
            setIsLoading(false);
        }
    }, []);

    const loginWithGoogle = useCallback(async () => {
        setError(null);
        setIsLoading(true);
        try {
            await tokenStorage.clear();
            const s = await mockAuthService.loginWithGoogle();
            await syncBackendTokenForSession(s);
            setSession(s);
        } catch (e: any) {
            setError(e?.message ?? 'Google login failed');
            throw e;
        } finally {
            setIsLoading(false);
        }
    }, []);

    const register = useCallback(async (name: string, email: string, password: string) => {
        setError(null);
        setIsLoading(true);
        try {
            if (isMockMode()) {
                await tokenStorage.clear();
                const s = await mockAuthService.register(name, email, password);
                setSession(s);
            } else {
                try {
                    await authApiClient.post('/auth/register', { name, email, password });
                    const s = await tryRealLogin(email, password);
                    setSession(s);
                } catch (realErr: any) {
                    if (allowMockFallback()) {
                        await tokenStorage.clear();
                        const s = await mockAuthService.register(name, email, password);
                        await syncBackendTokenForSession(s);
                        setSession(s);
                    } else {
                        const msg = realErr?.response?.data?.detail ?? realErr?.message ?? 'Registration failed';
                        setError(msg);
                        throw new Error(msg);
                    }
                }
            }
        } catch (e: any) {
            setError(e?.message ?? 'Registration failed');
            throw e;
        } finally {
            setIsLoading(false);
        }
    }, []);

    const logout = useCallback(async () => {
        const s = sessionRef.current;
        if (
            s?.user?.role === 'technician' &&
            !isMockMode() &&
            !isMockAccessToken(s.accessToken)
        ) {
            try {
                await notificationService.unregisterPushTokens();
            } catch {
                /* best-effort before JWT is cleared */
            }
        }
        await tokenStorage.clear();
        await mockAuthService.logout();
        setSession(null);
        setError(null);
    }, []);

    const updateUser = useCallback((updates: Partial<User>) => {
        setSession((prev) => {
            if (!prev) return prev;
            return { ...prev, user: { ...prev.user, ...updates } };
        });
    }, []);

    return (
        <AuthContext.Provider value={{
            session,
            user: session?.user ?? null,
            role: session?.user?.role ?? null,
            isLoading,
            loginWithEmail,
            loginWithGoogle,
            register,
            logout,
            updateUser,
            error,
            clearError: () => setError(null),
        }}>
            {children}
        </AuthContext.Provider>
    );
}

export function useAuth(): AuthContextValue {
    const ctx = useContext(AuthContext);
    if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
    return ctx;
}
