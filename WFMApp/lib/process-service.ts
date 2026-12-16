import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface ProcessInstance {
    id: string;
    process_id: string;
    status: string;
    tenant_id: string;
    created_at: string;
    updated_at: string;
    tasks?: string[] | any[];
}

export interface TaskInstance {
    id: string;
    name: string;
    status: string;
    process_instance_id: string;
    description?: string;
    updated_at?: string;
    technician_name?: string;
    [key: string]: any;
}

class ProcessService {
    private baseUrl = API_CONFIG.PROCESS_SERVICE;

    private async makeRequest<T>(
        endpoint: string,
        options: RequestInit = {}
    ): Promise<T> {
        const url = `${this.baseUrl}${endpoint}`;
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

    async getProcessInstances(params?: {
        skip?: number;
        limit?: number;
        status?: string
    }): Promise<ProcessInstance[]> {
        const queryParams = new URLSearchParams();
        if (params?.skip) queryParams.append('skip', params.skip.toString());
        if (params?.limit) queryParams.append('limit', params.limit.toString());
        if (params?.status) queryParams.append('status', params.status);

        return this.makeRequest<ProcessInstance[]>(`/process-instances?${queryParams.toString()}`);
    }

    async getTasks(params?: {
        skip?: number;
        limit?: number;
        status?: string
    }): Promise<TaskInstance[]> {
        const queryParams = new URLSearchParams();
        if (params?.skip !== undefined) queryParams.append('skip', params.skip.toString());
        if (params?.limit !== undefined) queryParams.append('limit', params.limit.toString());
        else queryParams.append('limit', '500');
        if (params?.status) queryParams.append('status', params.status);

        // Do not cache: process_definition_key is enriched server-side; stale cache showed "Unknown Process".
        try {
            return await this.makeRequest<TaskInstance[]>(`/task-instances?${queryParams.toString()}`);
        } catch (e) {
            // Process endpoint may 500 on malformed rows; keep dashboards/reports usable with empty tasks.
            console.warn('[processService.getTasks] failed, returning []:', e);
            return [];
        }
    }
}

export const processService = new ProcessService();
