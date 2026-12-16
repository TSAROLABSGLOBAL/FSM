// Data Layer: Auth Repository Implementation
// Implements IAuthRepository using authApiClient + SecureStore

import { IAuthRepository } from '../../domain/repositories';
import { AuthSession, User } from '../../domain/entities/User';
import { authApiClient, tokenStorage } from '../api/apiClient';

// ─── JWT Decoder (lightweight, no library needed) ─────────────────────────────
function decodeJwtPayload(token: string): Record<string, any> {
    try {
        const base64Payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
        const jsonPayload = decodeURIComponent(
            atob(base64Payload)
                .split('')
                .map((c) => '%' + ('00' + c.charCodeAt(0).toString(16)).slice(-2))
                .join('')
        );
        return JSON.parse(jsonPayload);
    } catch {
        return {};
    }
}

function mapPayloadToUser(payload: Record<string, any>): User {
    return {
        id: payload.sub ?? payload.user_id ?? 'unknown',
        name: payload.name ?? payload.email ?? 'User',
        email: payload.email ?? '',
        role: payload.role ?? 'technician',
        vendorId: payload.vendor_id ?? payload.company_id,
        status: 'active',
    };
}

// ─── Implementation ────────────────────────────────────────────────────────────
export class AuthRepositoryImpl implements IAuthRepository {
    async loginWithEmail(email: string, password: string): Promise<AuthSession> {
        const resp = await authApiClient.post<{ access_token: string; refresh_token?: string }>('/auth/login', {
            email,
            password,
        });

        const token = resp.data.access_token;
        await tokenStorage.set(token);

        const payload = decodeJwtPayload(token);
        const user = mapPayloadToUser(payload);

        return {
            accessToken: token,
            refreshToken: resp.data.refresh_token,
            user,
            expiresAt: (payload.exp ?? 0) * 1000,
        };
    }

    // Google OAuth: in Expo we use expo-auth-session or Google Sign-In SDK.
    // This stub simulates the flow. In production, swap with real google auth flow.
    async loginWithGoogle(): Promise<AuthSession> {
        // Step 1: client gets google id_token via expo-auth-session
        // Step 2: send id_token to our backend to exchange for app JWT
        // For now we post to /auth/google — backend validates with Google and returns JWT
        const idToken = 'GOOGLE_ID_TOKEN_PLACEHOLDER'; // replaced by real expo-auth-session token
        const resp = await authApiClient.post<{ access_token: string }>('/auth/google', { id_token: idToken });
        const token = resp.data.access_token;
        await tokenStorage.set(token);
        const payload = decodeJwtPayload(token);
        const user = mapPayloadToUser(payload);
        return { accessToken: token, user, expiresAt: (payload.exp ?? 0) * 1000 };
    }

    async register(name: string, email: string, password: string): Promise<AuthSession> {
        // 1. Register
        await authApiClient.post('/auth/register', { name, email, password });
        // 2. Immediately log in to get token
        return this.loginWithEmail(email, password);
    }

    async logout(): Promise<void> {
        await tokenStorage.clear();
    }

    async refreshSession(): Promise<AuthSession | null> {
        try {
            const resp = await authApiClient.post<{ access_token: string }>('/auth/refresh');
            const token = resp.data.access_token;
            await tokenStorage.set(token);
            const payload = decodeJwtPayload(token);
            const user = mapPayloadToUser(payload);
            return { accessToken: token, user, expiresAt: (payload.exp ?? 0) * 1000 };
        } catch {
            return null;
        }
    }

    async getStoredSession(): Promise<AuthSession | null> {
        const token = await tokenStorage.get();
        if (!token) return null;
        const payload = decodeJwtPayload(token);
        // Check expiry
        if (payload.exp && payload.exp * 1000 < Date.now()) return null;
        const user = mapPayloadToUser(payload);
        return { accessToken: token, user, expiresAt: (payload.exp ?? 0) * 1000 };
    }
}

export const authRepository = new AuthRepositoryImpl();
