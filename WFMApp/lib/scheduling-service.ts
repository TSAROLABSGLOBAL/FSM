import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface LocationSchema {
  lat: number;
  lon: number;
  address?: string;
}

export interface TimeWindowSchema {
  start: string;
  end: string;
}

export interface AppointmentRequestCreate {
  serviceLocation: LocationSchema;
  window: TimeWindowSchema;
  requiredSkills: string[];
  durationMinutes?: number;
  createdBy?: string;
}

export interface ScoreBreakdown {
  skillMatch: number;
  travelScore: number;
  workloadScore: number;
}

export interface SuggestionResponse {
  technicianId: string;
  technicianName?: string;
  score: number;
  scoreBreakdown: ScoreBreakdown;
  estimatedTravelMinutes: number;
  availableWindow?: TimeWindowSchema;
  distanceKm?: number;
}

export interface AppointmentCreateResponse {
  appointmentId: string;
  status: 'CREATED' | 'PENDING_SUGGESTIONS';
  suggestions: SuggestionResponse[];
}

export interface AssignRequest {
  technicianId: string;
  assignedBy: string;
  manual?: boolean;
}

export interface TechnicianResponse {
  id: string;
  name: string;
  location: LocationSchema;
  skills: string[];
  calendar: { start: string; end: string; type: string }[];
  hours: Record<string, string>;
  currentUtilizationPct: number;
}

/** Appointment as returned by GET /appointments (for calendar). */
export interface ScheduledAppointment {
  id: string;
  state: string;
  window: { start: string; end: string };
  durationMinutes?: number;
  assignedTechnicianId?: string;
  assignedAt?: string;
  assignedBy?: string;
  serviceLocation?: { lat: number; lon: number; address?: string };
  requiredSkills?: string[];
  cancellationReason?: string;
  cancelledAt?: string;
  cancelledBy?: string;
}

export interface CancelAppointmentBody {
  cancellationReason: string;
  cancelledBy?: string;
}

export interface PatchAppointmentBody {
  window?: TimeWindowSchema;
  durationMinutes?: number;
  assignedTechnicianId?: string;
}

class SchedulingService {
  private baseUrl = API_CONFIG.SCHEDULING_SERVICE;

  private async makeRequest<T>(endpoint: string, options: RequestInit = {}): Promise<T> {
    const url = `${this.baseUrl}${endpoint}`;
    const authHeaders = authService.getAuthHeaders();
    const headers = {
      'Content-Type': 'application/json',
      ...authHeaders,
      ...(options.headers as Record<string, string>),
    };
    let response: Response;
    try {
      response = await fetch(url, { ...options, headers });
    } catch (e) {
      const hint =
        typeof window !== 'undefined' && this.baseUrl.startsWith('http')
          ? ' Check that the scheduling service is running, NEXT_PUBLIC_SCHEDULING_SERVICE_URL is correct, or set NEXT_PUBLIC_USE_BACKEND_PROXY=true with SCHEDULING_SERVICE_INTERNAL_URL.'
          : '';
      const msg = e instanceof Error ? e.message : String(e);
      throw new Error(
        msg === 'Failed to fetch' || e instanceof TypeError
          ? `Cannot reach scheduling service at ${this.baseUrl}.${hint}`
          : msg
      );
    }
    if (!response.ok) {
      const text = await response.text().catch(() => '');
      throw new Error(`Request failed: ${response.status} ${response.statusText}${text ? ` - ${text}` : ''}`);
    }
    return response.json();
  }

  async createAppointment(
    body: AppointmentRequestCreate,
    topN: number = 5
  ): Promise<AppointmentCreateResponse> {
    const params = new URLSearchParams();
    params.set('top_n', String(topN));
    return this.makeRequest<AppointmentCreateResponse>(
      `/api/v1/appointments?${params}`,
      { method: 'POST', body: JSON.stringify(body) }
    );
  }

  async getSuggestions(appointmentId: string, topN: number = 5): Promise<SuggestionResponse[]> {
    const params = new URLSearchParams();
    params.set('top_n', String(topN));
    return this.makeRequest<SuggestionResponse[]>(
      `/api/v1/appointments/${appointmentId}/suggestions?${params}`
    );
  }

  /** List scheduled appointments (for calendar). */
  async getScheduledAppointments(limit = 500): Promise<ScheduledAppointment[]> {
    return this.listAppointmentsForCalendar({ states: ['SCHEDULED'], limit });
  }

  /**
   * List appointments for calendar (active, cancelled, or both).
   * Uses `states` query: comma-separated SCHEDULED, CANCELLED.
   */
  async listAppointmentsForCalendar(opts: {
    states: ('SCHEDULED' | 'CANCELLED')[];
    limit?: number;
  }): Promise<ScheduledAppointment[]> {
    const params = new URLSearchParams();
    params.set('states', opts.states.join(','));
    params.set('limit', String(opts.limit ?? 500));
    return this.makeRequest<ScheduledAppointment[]>(`/api/v1/appointments?${params}`);
  }

  async cancelAppointment(
    appointmentId: string,
    body: CancelAppointmentBody
  ): Promise<Record<string, unknown>> {
    return this.makeRequest(`/api/v1/appointments/${appointmentId}/cancel`, {
      method: 'POST',
      body: JSON.stringify(body),
    });
  }

  async updateAppointment(
    appointmentId: string,
    body: PatchAppointmentBody
  ): Promise<Record<string, unknown>> {
    return this.makeRequest(`/api/v1/appointments/${appointmentId}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    });
  }

  async assignAppointment(
    appointmentId: string,
    body: AssignRequest
  ): Promise<Record<string, unknown>> {
    return this.makeRequest(
      `/api/v1/appointments/${appointmentId}/assign`,
      { method: 'POST', body: JSON.stringify(body) }
    );
  }

  async listTechnicians(skills?: string[]): Promise<TechnicianResponse[]> {
    const params = skills?.length ? `?skills=${skills.join(',')}` : '';
    return this.makeRequest<TechnicianResponse[]>(`/api/v1/technicians${params}`);
  }

  /** Persisted scoring weights and travel speed (admin). */
  async getSchedulingConfig(): Promise<SchedulingConfigResponse> {
    return this.makeRequest<SchedulingConfigResponse>(`/api/v1/config/scheduling`);
  }

  async updateSchedulingConfig(body: SchedulingConfigUpdate): Promise<SchedulingConfigResponse> {
    return this.makeRequest<SchedulingConfigResponse>(`/api/v1/config/scheduling`, {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  }

  async unassignAppointment(appointmentId: string, unassignedBy?: string): Promise<Record<string, unknown>> {
    const payload = unassignedBy ? { unassignedBy } : {};
    return this.makeRequest(
      `/api/v1/appointments/${appointmentId}/unassign`,
      { method: 'POST', body: JSON.stringify(payload) }
    );
  }
}

export interface SchedulingWeights {
  skill: number;
  travel: number;
  workload: number;
}

export interface SchedulingConfigResponse {
  weights: SchedulingWeights;
  avgSpeedKmh: number;
  slaHoursByPriority?: Record<string, number>;
}

export interface SchedulingConfigUpdate {
  weights?: SchedulingWeights;
  avgSpeedKmh?: number;
}

export const schedulingService = new SchedulingService();
