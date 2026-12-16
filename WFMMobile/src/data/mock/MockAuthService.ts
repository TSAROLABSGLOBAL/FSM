// Mock Authentication Service
// Works 100% offline. Simulates JWT decode and role-based routing.
// Demo accounts are loaded from mock-accounts.json (same ids as the backend seed runner).

import { Platform } from 'react-native';
import { AuthSession, User, UserRole } from '../../domain/entities/User';
import raw from './mock-accounts.json';

const SESSION_KEY = 'wfm_mock_session';

// Platform-aware session storage (SecureStore is native-only; web uses localStorage)
let _secureStore: typeof import('expo-secure-store') | null = null;
async function getSecureStore() {
    if (Platform.OS === 'web') return null;
    if (!_secureStore) {
        try { _secureStore = await import('expo-secure-store'); } catch { return null; }
    }
    return _secureStore;
}

const sessionStore = {
    async get(): Promise<string | null> {
        if (Platform.OS === 'web') {
            try { return localStorage.getItem(SESSION_KEY); } catch { return null; }
        }
        const store = await getSecureStore();
        return store ? store.getItemAsync(SESSION_KEY) : null;
    },
    async set(value: string): Promise<void> {
        if (Platform.OS === 'web') {
            try { localStorage.setItem(SESSION_KEY, value); } catch { /* noop */ }
            return;
        }
        const store = await getSecureStore();
        if (store) await store.setItemAsync(SESSION_KEY, value);
    },
    async remove(): Promise<void> {
        if (Platform.OS === 'web') {
            try { localStorage.removeItem(SESSION_KEY); } catch { /* noop */ }
            return;
        }
        const store = await getSecureStore();
        if (store) await store.deleteItemAsync(SESSION_KEY);
    },
};

const usersById = new Map<string, User>(
    (raw.users as User[]).map((u) => [u.id, { ...u }])
);

function roleLabel(role: UserRole): string {
    if (role === 'admin') return 'Admin';
    if (role === 'manager') return 'Manager';
    return 'Technician';
}

/** Logins for mock mode (same users as mock directory / task fixtures). */
const MOCK_USERS: Record<string, { password: string; user: User }> = {};
for (const login of raw.authLogins) {
    const base = usersById.get(login.userId);
    if (!base) continue;
    const email = login.email.toLowerCase().trim();
    MOCK_USERS[email] = {
        password: login.password,
        user: { ...base, email },
    };
}

export const DEMO_CREDENTIALS = raw.authLogins.map((login) => {
    const u = usersById.get(login.userId);
    return {
        role: u ? roleLabel(u.role) : 'User',
        email: login.email,
        password: login.password,
    };
});

function buildSession(user: User): AuthSession {
    return {
        accessToken: `mock_token_${user.id}_${Date.now()}`,
        user,
        expiresAt: Date.now() + 1000 * 60 * 60 * 24, // 24 hours
    };
}

export const mockAuthService = {
    async loginWithEmail(email: string, password: string): Promise<AuthSession> {
        await new Promise((r) => setTimeout(r, 800)); // Simulate network delay
        const entry = MOCK_USERS[email.toLowerCase().trim()];
        if (!entry || entry.password !== password) {
            throw new Error('Invalid email or password.');
        }
        const session = buildSession({ ...entry.user });
        await sessionStore.set(JSON.stringify(session));
        return session;
    },

    async loginWithGoogle(): Promise<AuthSession> {
        // Simulate Google OAuth — returns an available mock technician account.
        await new Promise((r) => setTimeout(r, 1200));
        const t = Object.values(MOCK_USERS).find((entry) => entry.user.role === 'technician' && entry.user.status === 'active');
        if (!t) throw new Error('Demo technician account missing');
        const session = buildSession({ ...t.user });
        await sessionStore.set(JSON.stringify(session));
        return session;
    },

    async register(name: string, email: string, password: string): Promise<AuthSession> {
        await new Promise((r) => setTimeout(r, 1000));
        if (MOCK_USERS[email.toLowerCase()]) {
            throw new Error('An account with this email already exists.');
        }
        const newUser: User = {
            id: `usr_new_${Date.now()}`,
            name,
            email: email.toLowerCase(),
            role: 'technician',
            status: 'active',
            skills: [],
        };
        MOCK_USERS[email.toLowerCase()] = { password, user: newUser };
        const session = buildSession(newUser);
        await sessionStore.set(JSON.stringify(session));
        return session;
    },

    async getStoredSession(): Promise<AuthSession | null> {
        const rawJson = await sessionStore.get();
        if (!rawJson) return null;
        const session: AuthSession = JSON.parse(rawJson);
        if (session.expiresAt < Date.now()) return null;
        return session;
    },

    async logout(): Promise<void> {
        await sessionStore.remove();
    },
};
