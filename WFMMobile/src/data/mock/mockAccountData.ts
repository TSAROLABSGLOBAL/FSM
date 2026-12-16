import { User, UserRole } from '../../domain/entities/User';

export type MockAccountLogin = {
    email: string;
    password: string;
    userId: string;
};

export type MockAccountsPayload = {
    users: User[];
    authLogins: MockAccountLogin[];
};

const MOCK_ACCOUNTS_HELP =
    'mock-accounts.json is missing. Run scripts/seed_local_wfm.py (or copy a generated file) to enable mock/demo login.';

let cachedPayload: MockAccountsPayload | null | undefined;

function useMockRuntime(): boolean {
    return process.env.EXPO_PUBLIC_USE_MOCK === 'true';
}

function allowMockAuthFallback(): boolean {
    return process.env.EXPO_PUBLIC_ALLOW_AUTH_MOCK_FALLBACK === 'true';
}

/** True when the app may read mock-accounts.json (mock mode or auth mock fallback). */
export function shouldLoadMockAccounts(): boolean {
    return useMockRuntime() || allowMockAuthFallback();
}

function readMockAccountsFile(): MockAccountsPayload {
    if (cachedPayload !== undefined) {
        if (!cachedPayload) {
            throw new Error(MOCK_ACCOUNTS_HELP);
        }
        return cachedPayload;
    }
    try {
        // Lazy require keeps real-API bundles working when the gitignored file is absent.
        cachedPayload = require('./mock-accounts.json') as MockAccountsPayload;
    } catch {
        cachedPayload = null;
    }
    if (!cachedPayload) {
        throw new Error(MOCK_ACCOUNTS_HELP);
    }
    return cachedPayload;
}

/** Load mock accounts when mock runtime is enabled; otherwise return empty data. */
export function loadMockAccountsData(): MockAccountsPayload {
    if (!shouldLoadMockAccounts()) {
        return { users: [], authLogins: [] };
    }
    return readMockAccountsFile();
}

function roleLabel(role: UserRole): string {
    if (role === 'admin') return 'Admin';
    if (role === 'manager') return 'Manager';
    return 'Technician';
}

export type DemoCredential = {
    role: string;
    email: string;
    password: string;
};

/** Demo logins for the login screen; empty when mock accounts are not in use. */
export function getDemoCredentials(): DemoCredential[] {
    if (!shouldLoadMockAccounts()) return [];
    let raw: MockAccountsPayload;
    try {
        raw = readMockAccountsFile();
    } catch {
        return [];
    }
    const usersById = new Map<string, User>(
        (raw.users ?? []).map((u) => [u.id, { ...u }]),
    );
    return (raw.authLogins ?? [])
        .map((login) => {
            const u = usersById.get(login.userId);
            return {
                role: u ? roleLabel(u.role) : 'User',
                email: login.email,
                password: login.password,
            };
        })
}

export type MockUserLogin = { password: string; user: User };

/** Mutable mock login map; populated on first use in mock runtime. */
export function getMockUserLogins(): Record<string, MockUserLogin> {
    const raw = loadMockAccountsData();
    const usersById = new Map<string, User>(
        (raw.users ?? []).map((u) => [u.id, { ...u }]),
    );
    const logins: Record<string, MockUserLogin> = {};
    for (const login of raw.authLogins ?? []) {
        const base = usersById.get(login.userId);
        if (!base) continue;
        const email = login.email.toLowerCase().trim();
        logins[email] = {
            password: login.password,
            user: { ...base, email },
        };
    }
    return logins;
}
