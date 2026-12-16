import { API_CONFIG } from './api';
import { authService } from './auth-service';
import type { ScoreBreakdown, SuggestionResponse } from './scheduling-service';

export interface AiRecommendation extends SuggestionResponse {
  recommendationId: string;
  confidence: number;
  rationale: string;
  rank: number;
  source: 'AI' | 'HEURISTIC';
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  batchId?: string;
  factors?: string[];
}

export interface AiRecommendationBatch {
  batchId: string;
  entityType: string;
  entityId: string;
  recommendations: AiRecommendation[];
  latencyMs?: number;
}

function aiBase(): string {
  if (API_CONFIG.USE_BACKEND_PROXY) {
    return '/api/backend/ai/api/v1/ai';
  }
  const root = API_CONFIG.SCHEDULING_SERVICE.replace(/\/$/, '');
  return `${root}/api/v1/ai`;
}

async function aiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const token = authService.getToken();
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(init?.headers as Record<string, string>),
  };
  if (token) headers['Authorization'] = `Bearer ${token}`;
  const res = await fetch(`${aiBase()}${path}`, { ...init, headers });
  if (!res.ok) {
    const text = await res.text();
    throw new Error(text || `AI API error ${res.status}`);
  }
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

export const aiSchedulingService = {
  health(): Promise<{ mode: string; enabled: boolean; active: boolean }> {
    return aiFetch('/health');
  },

  generateForAppointment(appointmentId: string): Promise<AiRecommendationBatch> {
    return aiFetch(`/recommendations/scheduling/appointments/${appointmentId}`, {
      method: 'POST',
    });
  },

  listRecommendations(entityType: string, entityId: string): Promise<AiRecommendation[]> {
    const q = new URLSearchParams({ entityType, entityId });
    return aiFetch(`/recommendations?${q}`);
  },

  approve(recommendationId: string): Promise<unknown> {
    return aiFetch(`/recommendations/${recommendationId}/approve`, { method: 'POST', body: '{}' });
  },

  reject(recommendationId: string, reason?: string): Promise<unknown> {
    return aiFetch(`/recommendations/${recommendationId}/reject`, {
      method: 'POST',
      body: JSON.stringify({ reason: reason ?? 'Dispatcher rejected' }),
    });
  },
};

export type { ScoreBreakdown };
