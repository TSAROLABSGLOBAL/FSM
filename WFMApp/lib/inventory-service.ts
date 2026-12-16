import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface InventoryReservationRow {
  id: string;
  task_id?: string;
  work_order_id?: string;
  external_resource_id?: string;
  part_number?: string;
  serial_number?: string;
  status?: string;
  custody_status?: string;
  sync_status?: string;
  sync_error?: string;
  provider?: string;
  created_at?: string;
  last_sync_at?: string;
}

class InventoryServiceClient {
  private baseUrl = API_CONFIG.PROCESS_SERVICE;

  private async makeRequest<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
    const url = `${this.baseUrl}${endpoint}`;
    const headers = {
      'Content-Type': 'application/json',
      ...authService.getAuthHeaders(),
      ...options.headers,
    };
    const response = await fetch(url, { ...options, headers });
    if (!response.ok) {
      let detail = `${response.status} ${response.statusText}`;
      try {
        const body = await response.json();
        if (body?.detail) detail = body.detail;
        else if (body?.title) detail = body.title;
      } catch {
        /* ignore */
      }
      throw new Error(detail);
    }
    return response.json();
  }

  async providerInfo(): Promise<{ provider?: string; enabled?: boolean }> {
    return this.makeRequest('/api/v1/inventory/provider');
  }

  async listRecentReservations(limit = 50): Promise<{
    reservations: InventoryReservationRow[];
    count: number;
    provider?: string;
    enabled?: boolean;
  }> {
    return this.makeRequest(`/api/v1/inventory/reservations?limit=${limit}`);
  }

  async retrySync(taskId: string, tenantId = 'default'): Promise<{ inventory_sync?: Record<string, unknown> }> {
    return this.makeRequest(
      `/task-instances/${encodeURIComponent(taskId)}/inventory-sync/retry?tenant_id=${encodeURIComponent(tenantId)}`,
      { method: 'POST' },
    );
  }
}

export const inventoryService = new InventoryServiceClient();
