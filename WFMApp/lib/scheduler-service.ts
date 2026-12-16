import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface SchedulerJob {
    id: string;
    name: string;
    description?: string;
    status: 'pending' | 'scheduled' | 'in_progress' | 'completed' | 'cancelled';
    priority: string;
    duration_minutes: number;
    assigned_analyst?: string; // Technician ID
    start_time?: string;
    end_time?: string;
    location?: {
        latitude: number;
        longitude: number;
        address?: string;
    };
    skills_required?: string[];
    order_id?: string;
}

export interface SchedulerAnalyst {
    id: string;
    name: string;
    skills: string[];
    calendar_id?: string;
    current_load: number;
    max_load: number;
}

class SchedulerService {
    private baseUrl = API_CONFIG.SCHEDULER_SERVICE;

    private async makeRequest<T>(
        endpoint: string,
        options: RequestInit = {}
    ): Promise<T> {
        const url = `${this.baseUrl}${endpoint}`;
        // Get headers from auth service
        const authHeaders = authService.getAuthHeaders();

        const headers = {
            'Content-Type': 'application/json',
            ...authHeaders,
            ...options.headers,
        };

        const response = await fetch(url, {
            ...options,
            headers,
        });

        if (!response.ok) {
            throw new Error(`Request failed: ${response.status} ${response.statusText}`);
        }

        return response.json();
    }

    async getJobs(params?: { skip?: number; limit?: number }): Promise<SchedulerJob[]> {
        const queryParams = new URLSearchParams();
        if (params?.skip) queryParams.append('skip', params.skip.toString());
        if (params?.limit) queryParams.append('limit', params.limit.toString());

        return this.makeRequest<SchedulerJob[]>(`/jobs?${queryParams.toString()}`);
    }

    async getJob(id: string): Promise<SchedulerJob> {
        return this.makeRequest<SchedulerJob>(`/jobs/${id}`);
    }

    async createJob(jobData: Partial<SchedulerJob>): Promise<SchedulerJob> {
        return this.makeRequest<SchedulerJob>('/jobs', {
            method: 'POST',
            body: JSON.stringify(jobData),
        });
    }

    async scheduleJob(jobId: string): Promise<any> {
        return this.makeRequest(`/jobs/${jobId}/schedule`, {
            method: 'POST'
        });
    }

    async getAnalysts(): Promise<SchedulerAnalyst[]> {
        return this.makeRequest<SchedulerAnalyst[]>('/analysts');
    }
}

export const schedulerService = new SchedulerService();
