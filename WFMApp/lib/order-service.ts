import { API_CONFIG } from './api';
import { authService } from './auth-service';
import { fetchWithCache, clearCache } from './cache-utils';

export interface Order {
    id: string;
    external_id: string;
    source: string;
    status: string;
    /** Additive FSM lifecycle phase; unknown values may be ignored. */
    operational_phase?: string;
    priority: string;
    description: string;
    customer_id?: string;
    created_at: string;
    requested_completion_date?: string;
    total_tasks: number;
    completed_tasks: number;
    process_instances?: ProcessInstance[];
    payload?: any;
    raw_payload?: string;
    payload_type?: string;
    response_data?: any;
}

export interface ProcessInstance {
    id: string;
    process_definition_key: string;
    status: string;
    created_at: string;
    tasks?: TaskInstance[];
}

export interface TaskInstance {
    id: string;
    name: string;
    type: string;
    status: string;
    /** Additive FSM lifecycle phase; unknown values may be ignored. */
    operational_phase?: string;
    assigned_technician_id?: string;
    assigned_technician_name?: string;
    /** Backend enrichTaskResponse / order-details field (same as assigned_technician_name). */
    technician_name?: string;
    assigned_lead_id?: string;
    assigned_lead_name?: string;
    created_at: string;
    scheduled_start?: string;
    location?: { lat: number; lng: number };
    documents?: any[]; // or define Document interface
}

function normalizeTask(t: any): TaskInstance {
    const id = t.id || t._id;
    const techName =
        t.assigned_technician_name ||
        t.assignedTechnicianName ||
        t.technician_name ||
        t.technicianName ||
        undefined;
    return {
        ...t,
        id,
        type: t.type || t.task_type,
        assigned_technician_id:
            t.assigned_technician_id || t.assignedTechnicianId || undefined,
        assigned_technician_name: techName,
        technician_name: techName,
    };
}

class OrderService {
    private baseUrl = API_CONFIG.ORDER_SERVICE;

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

    async getOrders(params?: { skip?: number; limit?: number; status?: string; search?: string }): Promise<Order[]> {
        const queryParams = new URLSearchParams();
        if (params?.skip !== undefined) queryParams.append('skip', params.skip.toString());
        if (params?.limit !== undefined) queryParams.append('limit', params.limit.toString());
        if (params?.status && params.status !== 'all') queryParams.append('status', params.status);
        if (params?.search) queryParams.append('search', params.search);

        const url = `${this.baseUrl}/orders?${queryParams.toString()}`;

        return fetchWithCache(url, async () => {
            const orders = await this.makeRequest<any[]>(`/orders?${queryParams.toString()}`);
            return orders.map(order => ({
                ...order,
                id: order.id || order._id, // Ensure id is populated
                process_instances: order.process_instances?.map((p: any) => ({
                    ...p,
                    id: p.id || p._id, // Ensure process id is populated
                    process_definition_key: p.process_definition_key || p.process_id,
                    tasks: p.tasks?.map((t: any) => normalizeTask(t))
                }))
            }));
        });
    }

    async getOrderDetails(orderId: string): Promise<Order> {
        // Do not cache: processes/tasks are loaded on expand and must reflect current process-service data.
        const order = await this.makeRequest<any>(`/orders/${orderId}/details`);
        clearCache();
        return {
            ...order,
            id: order.id || order._id,
            process_instances: order.process_instances?.map((p: any) => ({
                ...p,
                id: p.id || p._id,
                process_definition_key: p.process_definition_key || p.process_id,
                tasks: p.tasks?.map((t: any) => normalizeTask(t)),
            })),
        };
    }

    async createOrder(orderData: any): Promise<Order> {
        const order = await this.makeRequest<any>('/orders', {
            method: 'POST',
            body: JSON.stringify(orderData),
        });
        return {
            ...order,
            id: order.id || order._id
        };
    }
}

export const orderService = new OrderService();
