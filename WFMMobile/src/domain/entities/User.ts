// Domain Entity: User — zero framework dependencies, pure business type

export type UserRole = 'admin' | 'manager' | 'technician';

export interface UserLocation {
    latitude: number;
    longitude: number;
    address?: string;
}

export interface ScheduleSlot {
    dayOfWeek: number;        // 0=Sun, 6=Sat
    startTime: string;        // "08:00"
    endTime: string;          // "17:00"
}

export interface User {
    id: string;
    name: string;
    email: string;
    role: UserRole;
    vendorId?: string;
    vendorName?: string;
    skills?: string[];
    phone?: string;
    address?: string;
    location?: UserLocation;
    schedule?: ScheduleSlot[];
    maxConcurrentTasks?: number;
    experienceYears?: number;
    currentTaskCount?: number;
    status: 'active' | 'inactive';
    avatarUrl?: string;
    createdAt?: string;
    updatedAt?: string;
}

export interface AuthSession {
    accessToken: string;
    refreshToken?: string;
    user: User;
    expiresAt: number;         // Unix timestamp ms
}
