import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface DispatchCandidate {
  technicianId: string;
  technicianName: string;
  score: number;
  travelEtaMinutes: number;
  rationale: string;
  constraintsPassed: boolean;
  rejectionReason?: string;
}

export interface PendingTaskSummary {
  taskId: string;
  taskName: string;
  priority: string;
  scheduledEnd?: string;
  topCandidate: DispatchCandidate | null;
}

export interface AssignmentPlan {
  taskId: string;
  taskName: string;
  technicianId: string;
  technicianName: string;
  score: number;
  travelEtaMinutes: number;
  rationale: string;
  dryRun: boolean;
}

export interface BatchDispatchResult {
  planId: string;
  assignments: AssignmentPlan[];
  unassignableTaskIds: string[];
  optimizerVersion: string;
  totalScoredCandidates: number;
}

export interface TechnicianAvailability {
  technicianId: string;
  technicianName: string;
  currentTaskCount: number;
  maxConcurrentTasks: number;
  utilizationPct: number;
  calendarEntries: { start: string; end: string; type?: string }[];
}

export interface SchedulingAnalytics {
  slaCompliancePct: number;
  technicianUtilizationPct: number;
  mttrHours: number;
  assignmentSuccessRate: number;
  pendingTasksByPriority: Record<string, number>;
}

class DispatchService {
  private baseUrl = API_CONFIG.SCHEDULING_SERVICE;

  private async makeRequest<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
    const url = `${this.baseUrl}${endpoint}`;
    const headers = {
      'Content-Type': 'application/json',
      ...authService.getAuthHeaders(),
      ...(options.headers as Record<string, string>),
    };
    const response = await fetch(url, { ...options, headers });
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`Dispatch request failed: ${response.status}${text ? ` - ${text}` : ''}`);
    }
    return response.json();
  }

  async getPendingTasks(): Promise<PendingTaskSummary[]> {
    return this.makeRequest<PendingTaskSummary[]>('/api/v1/dispatch/tasks/pending');
  }

  async optimize(body: { taskIds?: string[]; dryRun: boolean }): Promise<BatchDispatchResult> {
    return this.makeRequest<BatchDispatchResult>('/api/v1/dispatch/optimize', {
      method: 'POST',
      body: JSON.stringify(body),
    });
  }

  async getTechnicianAvailability(date?: string): Promise<TechnicianAvailability[]> {
    const params = date ? `?date=${encodeURIComponent(date)}` : '';
    return this.makeRequest<TechnicianAvailability[]>(`/api/v1/dispatch/technicians/availability${params}`);
  }

  async getSchedulingAnalytics(from?: string, to?: string): Promise<SchedulingAnalytics> {
    const params = new URLSearchParams();
    if (from) params.set('from', from);
    if (to) params.set('to', to);
    const qs = params.toString();
    return this.makeRequest<SchedulingAnalytics>(`/api/v1/analytics/scheduling${qs ? `?${qs}` : ''}`);
  }
}

export const dispatchService = new DispatchService();
