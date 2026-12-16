// Mock User Service — in-memory user store for offline development
// Same users as mock-accounts.json (shared with MockAuthService and task fixtures user ids)

import { User, UserRole } from '../../domain/entities/User';
import raw from './mock-accounts.json';

let userStore: User[] = (raw.users as User[]).map((u) => ({ ...u }));

export const mockUserService = {
    async getAllUsers(): Promise<User[]> {
        await delay(300);
        return [...userStore];
    },

    async getUsersByRole(role: UserRole): Promise<User[]> {
        await delay(200);
        return userStore.filter((u) => u.role === role);
    },

    async getTechniciansByVendor(vendorId: string): Promise<User[]> {
        await delay(200);
        return userStore.filter((u) => u.vendorId === vendorId && u.role === 'technician');
    },

    async getUsersByVendor(vendorId: string): Promise<User[]> {
        await delay(200);
        return userStore.filter((u) => u.vendorId === vendorId);
    },

    async getUserById(userId: string): Promise<User | null> {
        await delay(100);
        return userStore.find((u) => u.id === userId) ?? null;
    },

    async createUser(userData: Omit<User, 'id'>): Promise<User> {
        await delay(400);
        if (userStore.some((u) => u.email === userData.email)) {
            throw new Error('A user with this email already exists.');
        }
        const newUser: User = {
            ...userData,
            id: `usr_${Date.now()}`,
            createdAt: new Date().toISOString(),
            updatedAt: new Date().toISOString(),
        };
        userStore.push(newUser);
        return newUser;
    },

    async updateUser(userId: string, updates: Partial<User>): Promise<User> {
        await delay(300);
        const idx = userStore.findIndex((u) => u.id === userId);
        if (idx === -1) throw new Error('User not found');
        userStore[idx] = {
            ...userStore[idx],
            ...updates,
            id: userStore[idx].id,
            updatedAt: new Date().toISOString(),
        };
        return userStore[idx];
    },

    async deleteUser(userId: string): Promise<void> {
        await delay(200);
        const idx = userStore.findIndex((u) => u.id === userId);
        if (idx === -1) throw new Error('User not found');
        userStore = userStore.filter((u) => u.id !== userId);
    },

    async searchUsers(query: string): Promise<User[]> {
        await delay(200);
        const q = query.toLowerCase();
        return userStore.filter(
            (u) =>
                u.name.toLowerCase().includes(q) ||
                u.email.toLowerCase().includes(q) ||
                (u.phone ?? '').includes(q) ||
                (u.skills ?? []).some((s) => s.toLowerCase().includes(q))
        );
    },
};

function delay(ms: number): Promise<void> {
    return new Promise((r) => setTimeout(r, ms));
}
