import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface ManualAuditQueueItem {
  id: string;
  name?: string;
  status?: string;
  operational_phase?: string;
  order_id?: string;
  process_instance_id?: string;
  assigned_technician_id?: string;
  error_message?: string;
  updated_at?: string;
  evidence_audit?: {
    decision?: string;
    message?: string;
    confidence_score?: number;
    requires_supervisor_review?: boolean;
  };
  manual_audit?: {
    decision?: string;
    reason?: string;
    actor?: string;
  };
  evidence?: Record<string, unknown>;
}

export type ManualAuditDecision = 'approved' | 'rejected' | 'retake_requested';

class ManualAuditServiceClient {
  // Same monolith as process — /audit/* lives on :8080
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

  async listQueue(tenantId = 'default'): Promise<ManualAuditQueueItem[]> {
    const data = await this.makeRequest<{ items?: ManualAuditQueueItem[] }>(
      `/audit/manual-queue?tenant_id=${encodeURIComponent(tenantId)}`,
    );
    return data.items ?? [];
  }

  async decide(
    taskId: string,
    decision: ManualAuditDecision,
    reason: string,
    actor?: string,
  ): Promise<{ operational_phase?: string; decision?: Record<string, unknown> }> {
    return this.makeRequest(`/audit/manual-queue/${encodeURIComponent(taskId)}/decide`, {
      method: 'POST',
      body: JSON.stringify({ decision, reason, actor }),
    });
  }

  async listDecisions(taskId: string): Promise<Record<string, unknown>[]> {
    const data = await this.makeRequest<{ decisions?: Record<string, unknown>[] }>(
      `/audit/manual-queue/${encodeURIComponent(taskId)}/decisions`,
    );
    return data.decisions ?? [];
  }
}

export const manualAuditService = new ManualAuditServiceClient();
