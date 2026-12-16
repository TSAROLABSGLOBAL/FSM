import { API_CONFIG } from './api';
import { authService } from './auth-service';
import { fetchWithCache, clearCache } from './cache-utils';

export interface ProcessRule {
    id: string;
    _id?: string;
    name: string;
    order_type: string;
    description?: string;
    example_payload?: Record<string, any>;
    tasks_array_path: string;
    task_name_path: string;
    task_type_path?: string;
    task_skills_path?: string;
    task_location_path?: string;
    is_active: boolean;
    tenant_id: string;
    created_at: string;
    updated_at?: string;
}

export interface ProcessRuleCreate {
    name: string;
    order_type: string;
    description?: string;
    example_payload?: Record<string, any>;
    tasks_array_path: string;
    task_name_path: string;
    task_type_path?: string;
    task_skills_path?: string;
    task_location_path?: string;
    is_active?: boolean;
}

class ProcessRulesService {
    private baseUrl = API_CONFIG.PROCESS_SERVICE;

    private async makeRequest<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
        const url = `${this.baseUrl}${endpoint}`;
        const authHeaders = authService.getAuthHeaders();

        const headers = {
            'Content-Type': 'application/json',
            ...authHeaders,
            ...options.headers,
        };

        const response = await fetch(url, { ...options, headers });
        if (!response.ok) {
            throw new Error(`Request failed: ${response.status} ${response.statusText}`);
        }
        return response.json();
    }

    async getProcessRules(skip = 0, limit = 50): Promise<ProcessRule[]> {
        const url = `${this.baseUrl}/process-rules?skip=${skip}&limit=${limit}`;
        return fetchWithCache(url, async () => {
            const rules = await this.makeRequest<any[]>(`/process-rules?skip=${skip}&limit=${limit}`);
            return rules.map(r => ({ ...r, id: r._id || r.id }));
        });
    }

    async createProcessRule(data: ProcessRuleCreate): Promise<ProcessRule> {
        const result = await this.makeRequest<any>('/process-rules', {
            method: 'POST',
            body: JSON.stringify(data),
        });
        clearCache();
        return { ...result, id: result._id || result.id };
    }

    async updateProcessRule(ruleId: string, data: Partial<ProcessRuleCreate>): Promise<ProcessRule> {
        const result = await this.makeRequest<any>(`/process-rules/${ruleId}`, {
            method: 'PUT',
            body: JSON.stringify(data),
        });
        clearCache();
        return { ...result, id: result._id || result.id };
    }

    async deleteProcessRule(ruleId: string): Promise<boolean> {
        await this.makeRequest(`/process-rules/${ruleId}`, {
            method: 'DELETE',
        });
        // Clear cache so the next fetch reflects deletion
        clearCache();
        return true;
    }

    async parsePayload(payloadBody: string): Promise<any> {
        const response = await this.makeRequest<any>('/process-rules/parse-payload', {
            method: 'POST',
            body: payloadBody,
            headers: {
                'Content-Type': 'text/plain',
            }
        });
        return response.parsed_payload;
    }
}

export const processRulesService = new ProcessRulesService();
