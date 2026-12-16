// Vendor API Service — vendor CRUD, technician CRUD, lead CRUD
// Talks to vendor_service (port 8009)

import { vendorApiClient } from './apiClient';
import { User } from '../../domain/entities/User';

export interface Vendor {
    id: string;
    name: string;
    description?: string;
    contactEmail?: string;
    contactPhone?: string;
    address?: string;
    capabilities: string[];
    serviceAreas: string[];
    technicianCount: number;
    leadCount: number;
    rating?: number;
    status: string;
    location?: { lat: number; lng: number };
    createdAt?: string;
    updatedAt?: string;
}

function mapVendor(raw: any): Vendor {
    return {
        id: raw.id ?? raw._id,
        name: raw.name,
        description: raw.description,
        contactEmail: raw.contact_email,
        contactPhone: raw.contact_phone,
        address: raw.address,
        capabilities: raw.capabilities ?? [],
        serviceAreas: raw.service_areas ?? [],
        technicianCount: raw.technician_count ?? 0,
        leadCount: raw.lead_count ?? 0,
        rating: raw.rating,
        status: raw.status ?? 'active',
        location: raw.location,
        createdAt: raw.created_at,
        updatedAt: raw.updated_at,
    };
}

function mapTechnician(raw: any): User {
    return {
        id: raw.id ?? raw._id,
        name: raw.name ?? '',
        email: raw.email ?? '',
        role: 'technician',
        vendorId: raw.vendor_id,
        vendorName: raw.vendor_name,
        skills: raw.skills ?? [],
        phone: raw.phone,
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

export const vendorService = {
    // ─── Vendor CRUD ────────────────────────────────────────────────────

    async getVendors(skip = 0, limit = 100): Promise<Vendor[]> {
        const resp = await vendorApiClient.get<any[]>('/vendors', { params: { skip, limit } });
        return (resp.data ?? []).map(mapVendor);
    },

    async getVendorById(vendorId: string): Promise<Vendor> {
        const resp = await vendorApiClient.get<any>(`/vendors/${vendorId}`);
        return mapVendor(resp.data);
    },

    async createVendor(data: Partial<Vendor>): Promise<Vendor> {
        const resp = await vendorApiClient.post<any>('/vendors', {
            name: data.name,
            description: data.description,
            contact_email: data.contactEmail,
            contact_phone: data.contactPhone,
            address: data.address,
            capabilities: data.capabilities ?? [],
            service_areas: data.serviceAreas ?? [],
            status: data.status ?? 'active',
        });
        return mapVendor(resp.data);
    },

    async updateVendor(vendorId: string, data: Partial<Vendor>): Promise<Vendor> {
        const resp = await vendorApiClient.put<any>(`/vendors/${vendorId}`, {
            name: data.name,
            description: data.description,
            contact_email: data.contactEmail,
            contact_phone: data.contactPhone,
            address: data.address,
            capabilities: data.capabilities,
            service_areas: data.serviceAreas,
            status: data.status,
            rating: data.rating,
        });
        return mapVendor(resp.data);
    },

    async deleteVendor(vendorId: string): Promise<void> {
        await vendorApiClient.delete(`/vendors/${vendorId}`);
    },

    // ─── Technician CRUD ────────────────────────────────────────────────

    async getAllTechnicians(): Promise<User[]> {
        const resp = await vendorApiClient.get<any[]>('/technicians');
        return (resp.data ?? []).map(mapTechnician);
    },

    async getTechniciansByVendor(vendorId: string): Promise<User[]> {
        const resp = await vendorApiClient.get<any[]>(`/vendors/${vendorId}/technicians`);
        return (resp.data ?? []).map(mapTechnician);
    },

    async getTechnicianById(techId: string): Promise<User> {
        const resp = await vendorApiClient.get<any>(`/technicians/${techId}`);
        return mapTechnician(resp.data);
    },

    async createTechnician(data: {
        name: string; email: string; phone?: string;
        vendorId: string; skills?: string[]; experienceYears?: number;
        maxConcurrentTasks?: number; location?: { lat: number; lng: number };
        status?: string;
    }): Promise<User> {
        const resp = await vendorApiClient.post<any>('/technicians', {
            name: data.name,
            email: data.email,
            phone: data.phone,
            vendor_id: data.vendorId,
            skills: data.skills ?? [],
            experience_years: data.experienceYears ?? 0,
            max_concurrent_tasks: data.maxConcurrentTasks ?? 3,
            location: data.location,
            status: data.status ?? 'active',
        });
        return mapTechnician(resp.data);
    },

    async updateTechnician(techId: string, data: Partial<User>): Promise<User> {
        const resp = await vendorApiClient.put<any>(`/technicians/${techId}`, {
            name: data.name,
            email: data.email,
            phone: data.phone,
            skills: data.skills,
            address: data.address,
            max_concurrent_tasks: data.maxConcurrentTasks,
            experience_years: data.experienceYears,
            location: data.location ? { lat: data.location.latitude, lng: data.location.longitude } : undefined,
            status: data.status,
        });
        return mapTechnician(resp.data);
    },

    async deleteTechnician(techId: string): Promise<void> {
        await vendorApiClient.delete(`/technicians/${techId}`);
    },

    async getAvailableTechnicians(skills?: string[], lat?: number, lng?: number, radiusKm = 50): Promise<User[]> {
        const params: Record<string, string> = {};
        if (skills?.length) params['skills'] = skills.join(',');
        if (lat != null) params['lat'] = String(lat);
        if (lng != null) params['lng'] = String(lng);
        params['radius_km'] = String(radiusKm);
        const resp = await vendorApiClient.get<any[]>('/technicians/available', { params });
        return (resp.data ?? []).map(mapTechnician);
    },

    // ─── Lead (Manager) CRUD ────────────────────────────────────────────

    async getLeadsByVendor(vendorId: string): Promise<any[]> {
        const resp = await vendorApiClient.get<any[]>(`/vendors/${vendorId}/leads`);
        return resp.data ?? [];
    },

    async createLead(data: { name: string; email: string; phone?: string; vendorId: string }): Promise<any> {
        const resp = await vendorApiClient.post<any>('/leads', {
            name: data.name,
            email: data.email,
            phone: data.phone,
            vendor_id: data.vendorId,
            managed_technicians: [],
            max_managed_technicians: 10,
            status: 'active',
        });
        return resp.data;
    },

    // ─── Task Assignment ────────────────────────────────────────────────

    async assignTask(taskId: string, technicianId: string): Promise<any> {
        const resp = await vendorApiClient.post(`/tasks/${taskId}/assign`, null, {
            params: { technician_id: technicianId },
        });
        return resp.data;
    },

    async unassignTask(taskId: string, technicianId: string): Promise<void> {
        await vendorApiClient.delete(`/tasks/${taskId}/unassign`, {
            params: { technician_id: technicianId },
        });
    },
};
