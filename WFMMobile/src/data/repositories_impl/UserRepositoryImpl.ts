// Data Layer: User Repository Implementation
// Online: fetches from vendor_service; Offline: falls back to mock

import { IUserRepository } from '../../domain/repositories';
import { User } from '../../domain/entities/User';
import { vendorApiClient } from '../api/apiClient';
import { mockUserService } from '../mock/MockUserService';

function mapApiUser(raw: any): User {
    return {
        id: raw.id ?? raw._id,
        name: raw.name ?? `${raw.first_name ?? ''} ${raw.last_name ?? ''}`.trim(),
        email: raw.email ?? '',
        role: raw.role ?? 'technician',
        vendorId: raw.vendor_id,
        vendorName: raw.vendor_name,
        skills: raw.skills ?? [],
        phone: raw.phone ?? raw.contact_phone,
        address: raw.address,
        location: raw.location
            ? { latitude: raw.location.lat ?? raw.location.latitude, longitude: raw.location.lng ?? raw.location.longitude, address: raw.location.address }
            : undefined,
        maxConcurrentTasks: raw.max_concurrent_tasks,
        experienceYears: raw.experience_years,
        currentTaskCount: raw.current_task_count,
        status: raw.status ?? 'active',
        createdAt: raw.created_at,
        updatedAt: raw.updated_at,
    };
}

export class UserRepositoryImpl implements IUserRepository {
    async getAllUsers(): Promise<User[]> {
        try {
            const resp = await vendorApiClient.get<any[]>('/technicians');
            return (resp.data ?? []).map(mapApiUser);
        } catch {
            return mockUserService.getAllUsers();
        }
    }

    async getUsersByRole(role: string): Promise<User[]> {
        try {
            const resp = await vendorApiClient.get<any[]>('/technicians', { params: { role } });
            return (resp.data ?? []).map(mapApiUser);
        } catch {
            return mockUserService.getUsersByRole(role as any);
        }
    }

    async getTechniciansByVendor(vendorId: string): Promise<User[]> {
        try {
            const resp = await vendorApiClient.get<any[]>(`/vendors/${vendorId}/technicians`);
            return (resp.data ?? []).map(mapApiUser);
        } catch {
            return mockUserService.getTechniciansByVendor(vendorId);
        }
    }

    async getUserById(userId: string): Promise<User | null> {
        try {
            const resp = await vendorApiClient.get<any>(`/technicians/${userId}`);
            return mapApiUser(resp.data);
        } catch {
            return mockUserService.getUserById(userId);
        }
    }

    async updateUser(userId: string, updates: Partial<User>): Promise<User> {
        try {
            const resp = await vendorApiClient.put<any>(`/technicians/${userId}`, {
                name: updates.name,
                email: updates.email,
                phone: updates.phone,
                address: updates.address,
                skills: updates.skills,
                location: updates.location ? { lat: updates.location.latitude, lng: updates.location.longitude } : undefined,
                max_concurrent_tasks: updates.maxConcurrentTasks,
                status: updates.status,
            });
            return mapApiUser(resp.data);
        } catch {
            return mockUserService.updateUser(userId, updates);
        }
    }

    async createUser(user: Omit<User, 'id'>): Promise<User> {
        try {
            const resp = await vendorApiClient.post<any>('/technicians', {
                name: user.name,
                email: user.email,
                phone: user.phone,
                vendor_id: user.vendorId,
                skills: user.skills,
                role: user.role,
                address: user.address,
                max_concurrent_tasks: user.maxConcurrentTasks,
            });
            return mapApiUser(resp.data);
        } catch {
            return mockUserService.createUser(user);
        }
    }

    async deleteUser(userId: string): Promise<void> {
        try {
            await vendorApiClient.delete(`/technicians/${userId}`);
        } catch {
            await mockUserService.deleteUser(userId);
        }
    }

    async searchUsers(query: string): Promise<User[]> {
        try {
            const resp = await vendorApiClient.get<any[]>('/technicians', { params: { search: query } });
            return (resp.data ?? []).map(mapApiUser);
        } catch {
            return mockUserService.searchUsers(query);
        }
    }
}

export const userRepository = new UserRepositoryImpl();
