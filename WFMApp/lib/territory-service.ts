import { API_CONFIG } from './api';
import { authService } from './auth-service';

export interface TerritoryOption {
  id: string;
  name: string;
  code?: string;
  country_id?: string;
  state_id?: string;
  city_id?: string;
  branch_id?: string;
  min_lng?: number;
  min_lat?: number;
  max_lng?: number;
  max_lat?: number;
  boundary_geojson?: unknown;
}

export interface TerritorySelection {
  countryId?: string;
  stateId?: string;
  cityId?: string;
  areaId?: string;
}

class TerritoryService {
  private baseUrl = API_CONFIG.PROCESS_SERVICE;

  private async makeRequest<T>(endpoint: string): Promise<T> {
    const response = await fetch(`${this.baseUrl}${endpoint}`, {
      headers: {
        'Content-Type': 'application/json',
        ...authService.getAuthHeaders(),
      },
    });

    if (!response.ok) {
      throw new Error(`Territory request failed: ${response.status} ${response.statusText}`);
    }

    return response.json();
  }

  getCountries(): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>('/territories/countries');
  }

  getStates(countryId: string): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>(`/territories/states?countryId=${encodeURIComponent(countryId)}`);
  }

  getCities(stateId: string): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>(`/territories/cities?stateId=${encodeURIComponent(stateId)}`);
  }

  getBranches(cityId: string): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>(`/territories/branches?cityId=${encodeURIComponent(cityId)}`);
  }

  getAreas(branchId: string): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>(`/territories/areas?branchId=${encodeURIComponent(branchId)}`);
  }

  getAreasByCity(cityId: string): Promise<TerritoryOption[]> {
    return this.makeRequest<TerritoryOption[]>(`/territories/areas?cityId=${encodeURIComponent(cityId)}`);
  }

  getSelection(): Promise<TerritorySelection> {
    return this.makeRequest<TerritorySelection>('/territories/selection');
  }

  async saveSelection(selection: TerritorySelection): Promise<TerritorySelection> {
    const response = await fetch(`${this.baseUrl}/territories/selection`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        ...authService.getAuthHeaders(),
      },
      body: JSON.stringify(selection),
    });

    if (!response.ok) {
      throw new Error(`Territory selection save failed: ${response.status} ${response.statusText}`);
    }

    return response.json();
  }
}

export const territoryService = new TerritoryService();
