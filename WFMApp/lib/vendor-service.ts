import { API_CONFIG } from './api';
import { authService } from './auth-service';
import { fetchWithCache } from './cache-utils';

export interface Vendor {
  _id?: string;
  id: string;
  tenant_id: string;
  name: string;
  description?: string;
  contact_email: string;
  contact_phone: string;
  address: string;
  status: 'active' | 'inactive' | 'suspended';
  capabilities: string[];
  specializations: string[];
  service_areas: string[];
  technician_count: number;
  lead_count: number;
  created_at: string;
  updated_at: string;
  created_by?: string;
  updated_by?: string;
  rating?: number;
  location?: { lat: number; lng: number } | string;
}

export interface VendorUser {
  id: string;
  vendor_id?: string;
  name: string;
  email: string;
  phone: string;
  alt_phone?: string;
  address?: string;
  location?: { lat: number; lng: number } | string;
  skills: string[];
  role: 'manager' | 'user'; // manager = Lead, user = Technician
  avatar_url?: string;
  status?: string;
  max_concurrent_tasks?: number;
  experience_years?: number;
  availability?: any;
}

export interface TechnicianTravelHistoryPoint {
  latitude: number;
  longitude: number;
  timestamp: string;
}

function normalizeTravelHistoryPoint(raw: any): TechnicianTravelHistoryPoint | null {
  const latitude = Number(raw?.latitude ?? raw?.lat ?? raw?.coordinates?.lat ?? raw?.location?.lat);
  const longitude = Number(raw?.longitude ?? raw?.lng ?? raw?.coordinates?.lng ?? raw?.location?.lng);
  const timestamp = String(raw?.timestamp ?? raw?.recorded_at ?? raw?.recordedAt ?? raw?.created_at ?? raw?.createdAt ?? '');

  if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || !timestamp) {
    return null;
  }

  return { latitude, longitude, timestamp };
}

export interface CreateVendorRequest {
  name: string;
  description?: string;
  contact_email: string;
  contact_phone: string;
  address: string;
  capabilities: string[];
  service_areas?: string[];
  tenant_id: string;
  rating?: number;
  location?: any;
}

export interface VendorsResponse {
  vendors: Vendor[];
  total: number;
  page: number;
  limit: number;
}

class VendorService {
  private baseUrl = API_CONFIG.VENDOR_SERVICE;

  private async makeRequest<T>(
    endpoint: string,
    options: RequestInit = {}
  ): Promise<T> {
    const url = `${this.baseUrl}${endpoint}`;
    // Get headers from auth service
    const authHeaders = authService.getAuthHeaders();

    // Default headers
    const defaultHeaders = {
      'Content-Type': 'application/json',
      ...authHeaders,
    };

    // Merge headers
    const headers = {
      ...defaultHeaders,
      ...options.headers,
    };

    let response: Response;
    try {
      response = await fetch(url, {
        ...options,
        headers,
      });
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e);
      const hint =
        typeof window !== 'undefined' && this.baseUrl.startsWith('http')
          ? ' Is the vendor service running? For local dev use NEXT_PUBLIC_VENDOR_SERVICE_URL or NEXT_PUBLIC_USE_BACKEND_PROXY with VENDOR_SERVICE_INTERNAL_URL.'
          : '';
      throw new Error(
        msg === 'Failed to fetch' || e instanceof TypeError
          ? `Cannot reach vendor service at ${this.baseUrl}.${hint}`
          : msg
      );
    }

    if (!response.ok) {
      // If 404, it might mean the endpoint construction is wrong or path is missing
      // If 403/401, auth issue
      const errorText = await response.text();
      console.error('VendorService: Request failed:', response.status, errorText);
      throw new Error(`Request failed: ${response.status} ${errorText}`);
    }

    const data = await response.json();
    return data;
  }

  async getVendors(params?: {
    page?: number;
    limit?: number;
    search?: string;
    status?: string;
  }): Promise<Vendor[]> {
    try {
      const queryParams = new URLSearchParams();
      if (params?.page) queryParams.append('page', params.page.toString());
      if (params?.limit) queryParams.append('limit', params.limit.toString());
      if (params?.search) queryParams.append('search', params.search);
      if (params?.status && params.status !== 'all') queryParams.append('status', params.status);

      const endpoint = `/vendors${queryParams.toString() ? `?${queryParams.toString()}` : ''}`;
      const url = `${this.baseUrl}${endpoint}`;

      return fetchWithCache(url, async () => {
        const vendors = await this.makeRequest<Vendor[]>(endpoint);

        // Normalize the response - ensure id field exists
        return vendors.map((vendor: any) => {
          let possibleId = vendor._id || vendor.id || vendor.vendor_id;

          if (!possibleId) {
            const fallbackId = `temp_${vendor.name}_${vendor.tenant_id}`.replace(/[^a-zA-Z0-9_]/g, '_');
            possibleId = fallbackId;
          }

          return {
            ...vendor,
            id: possibleId,
            specializations: vendor.capabilities || [],
          };
        });
      });
    } catch (error) {
      console.error('VendorService: Error fetching vendors:', error);
      throw error;
    }
  }

  async getAllTechnicians(): Promise<any[]> {
    const url = `${this.baseUrl}/technicians`;
    return fetchWithCache(url, async () => {
      return this.makeRequest<any[]>('/technicians');
    });
  }

  async getAvailableTechnicians(): Promise<any[]> {
    return this.makeRequest<any[]>('/technicians/available');
  }

  async fetchTravelHistory(
    technicianId: string,
    startTime?: string,
    endTime?: string,
    limit?: number
  ): Promise<TechnicianTravelHistoryPoint[]> {
    const params = new URLSearchParams();
    if (startTime) params.set('startTime', startTime);
    if (endTime) params.set('endTime', endTime);
    if (limit) params.set('limit', String(limit));

    const query = params.toString();
    const endpoint = `/technicians/${encodeURIComponent(technicianId)}/travel-history${query ? `?${query}` : ''}`;
    const authHeaders = authService.getAuthHeaders();

    try {
      const response = await fetch(`${this.baseUrl}${endpoint}`, {
        headers: {
          'Content-Type': 'application/json',
          ...authHeaders,
        },
      });

      if (!response.ok) {
        return [];
      }

      const data = await response.json();
      const rows = Array.isArray(data)
        ? data
        : Array.isArray(data?.items)
          ? data.items
          : Array.isArray(data?.data)
            ? data.data
            : [];

      return rows
        .map(normalizeTravelHistoryPoint)
        .filter((point): point is TechnicianTravelHistoryPoint => Boolean(point))
        .sort((a, b) => new Date(a.timestamp).getTime() - new Date(b.timestamp).getTime());
    } catch {
      return [];
    }
  }

  async getVendor(id: string): Promise<Vendor> {
    try {
      const vendor: any = await this.makeRequest<Vendor>(`/vendors/${id}`);
      return {
        ...vendor,
        id: vendor._id || vendor.id || '',
        specializations: vendor.capabilities || [],
      };
    } catch (error) {
      console.error('VendorService: Error fetching vendor:', error);
      throw error;
    }
  }

  async createVendor(vendorData: CreateVendorRequest): Promise<Vendor> {
    try {
      const vendor: any = await this.makeRequest<Vendor>('/vendors', {
        method: 'POST',
        body: JSON.stringify(vendorData),
      });
      return {
        ...vendor,
        id: vendor._id || vendor.id || '',
        specializations: vendor.capabilities || [],
      };
    } catch (error) {
      console.error('VendorService: Error creating vendor:', error);
      throw error;
    }
  }

  async updateVendor(id: string, vendorData: Partial<Vendor>): Promise<Vendor> {
    if (!id || id.startsWith('temp_')) {
      throw new Error(`Invalid vendor ID: "${id}"`);
    }

    return this.makeRequest<Vendor>(`/vendors/${id}`, {
      method: 'PUT',
      body: JSON.stringify(vendorData),
    });
  }

  async deleteVendor(id: string): Promise<void> {
    try {
      await this.makeRequest(`/vendors/${id}`, {
        method: 'DELETE',
      });
    } catch (error) {
      console.error('VendorService: Error deleting vendor:', error);
      throw error;
    }
  }

  // User Management Methods
  async getVendorUsers(vendorId: string): Promise<VendorUser[]> {
    try {
      // Fetch both technicians and leads

      const [technicians, leads] = await Promise.all([
        this.makeRequest<any[]>(`/vendors/${vendorId}/technicians`).catch(e => {
          console.warn("Failed to fetch technicians", e);
          return [];
        }),
        this.makeRequest<any[]>(`/vendors/${vendorId}/leads`).catch(e => {
          console.warn("Failed to fetch leads", e);
          return [];
        })
      ]);

      const mappedTechs: VendorUser[] = technicians.map((t: any) => ({
        id: t.id || t._id,
        name: t.name,
        email: t.email,
        phone: t.phone,
        location: t.location,
        skills: t.skills || [],
        role: 'user',
        vendor_id: vendorId,
        status: t.status,
        experience_years: t.experience_years,
        availability: t.availability
      }));

      const mappedLeads: VendorUser[] = leads.map((l: any) => ({
        id: l.id || l._id,
        name: l.name,
        email: l.email,
        phone: l.phone,
        location: l.location,
        skills: [],
        role: 'manager',
        vendor_id: vendorId,
        status: l.status
      }));

      return [...mappedLeads, ...mappedTechs];
    } catch (error) {
      console.error('Error fetching vendor users:', error);
      throw error;
    }
  }

  async createVendorUser(vendorId: string, userData: Partial<VendorUser>): Promise<VendorUser> {
    const endpoint = userData.role === 'manager' ? '/leads' : '/technicians';
    const payload = {
      ...userData,
      vendor_id: vendorId,
      tenant_id: "default",
      // Ensure required fields are present
      skills: userData.skills || [],
      // Add defaults for technician fields if missing
      experience_years: userData.experience_years || 1,
      availability: userData.availability || { type: 'full-time' },
      max_concurrent_tasks: userData.max_concurrent_tasks || 5
    };

    const result: any = await this.makeRequest(endpoint, {
      method: 'POST',
      body: JSON.stringify(payload)
    });

    return {
      id: result.id || result._id,
      name: result.name,
      email: result.email,
      phone: result.phone,
      role: userData.role || 'user',
      skills: result.skills || [],
      vendor_id: vendorId,
      status: result.status,
      experience_years: result.experience_years,
      availability: result.availability
    };
  }

  async updateVendorUser(userId: string, userData: Partial<VendorUser>, role: 'manager' | 'user'): Promise<VendorUser> {
    const endpoint = role === 'manager' ? `/leads/${userId}` : `/technicians/${userId}`;
    const payload = {
      ...userData,
      skills: userData.skills || [],
    };

    const result: any = await this.makeRequest(endpoint, {
      method: 'PUT',
      body: JSON.stringify(payload)
    });

    return {
      id: result.id || result._id,
      name: result.name,
      email: result.email,
      phone: result.phone,
      role: role,
      skills: result.skills || [],
      vendor_id: result.vendor_id,
      status: result.status,
      experience_years: result.experience_years,
      availability: result.availability
    };
  }

  async deleteVendorUser(userId: string, role: 'manager' | 'user'): Promise<void> {
    const endpoint = role === 'manager' ? `/leads/${userId}` : `/technicians/${userId}`;
    await this.makeRequest(endpoint, { method: 'DELETE' });
  }

  // Helper for CSV Parsing
  parseCSV(file: File): Promise<any[]> {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = (event) => {
        try {
          const csvText = event.target?.result as string;
          const lines = csvText.split('\n');
          if (lines.length < 2) {
            resolve([]);
            return;
          }
          const headers = lines[0].split(',').map(h => h.trim().replace(/^"|"$/g, '')); // Remove potential quotes
          const results: any[] = [];

          for (let i = 1; i < lines.length; i++) {
            if (!lines[i].trim()) continue;
            // Simple split, doesn't handle commas inside quotes, but good enough for simple CSVs
            const values = lines[i].split(',').map(v => v.trim().replace(/^"|"$/g, ''));
            const obj: any = {};

            headers.forEach((h, index) => {
              if (h) {
                obj[h] = values[index];
              }
            });
            results.push(obj);
          }
          resolve(results);
        } catch (err) {
          reject(err);
        }
      };
      reader.onerror = (err) => reject(err);
      reader.readAsText(file);
    });
  }
}

export const vendorService = new VendorService();
