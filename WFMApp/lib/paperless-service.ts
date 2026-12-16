import { API_CONFIG } from './api';

export interface PaperlessDocument {
  id: number;
  correspondent: number | null;
  document_type: number | null;
  storage_path: number | null;
  title: string;
  content: string;
  tags: number[];
  created: string;
  created_date: string;
  modified: string;
  added: string;
  archive_serial_number: number | null;
  original_file_name: string;
  archived_file_name: string;
  owner: number;
  user_can_change: boolean;
  notes: any[];
  custom_fields: PaperlessCustomFieldValue[];
}

export interface PaperlessCustomFieldValue {
  field: number;
  value: string | number | boolean | null;
}

export interface PaperlessTag {
  id: number;
  slug: string;
  name: string;
  color: string;
  text_color: string;
  is_inbox_tag: boolean;
  document_count: number;
  owner: number | null;
}

export interface PaperlessDocumentType {
  id: number;
  slug: string;
  name: string;
  match: string;
  matching_algorithm: number;
  is_insensitive: boolean;
  document_count: number;
  owner: number | null;
}

export interface PaperlessCustomField {
  id: number;
  name: string;
  data_type: 'string' | 'url' | 'date' | 'boolean' | 'integer' | 'float' | 'monetary' | 'documentlink' | 'select';
}

export interface PaperlessListResponse<T> {
  count: number;
  next: string | null;
  previous: string | null;
  all: number[];
  results: T[];
}

export interface DocumentFilter {
  order_id?: string;
  task_id?: string;
  vendor_id?: string;
  tags?: string[];
  document_type?: number;
  search?: string;
}

class PaperlessService {
  private baseUrl = API_CONFIG.PAPERLESS_SERVICE;
  private token: string | null = null;

  /** Paperless DRF list endpoints return { results, count, ... }; proxies or empty bodies may omit `results`. */
  private normalizeListResponse<T>(
    data: Partial<PaperlessListResponse<T>> | null | undefined
  ): PaperlessListResponse<T> {
    if (!data || typeof data !== 'object') {
      return { count: 0, next: null, previous: null, all: [], results: [] };
    }
    return {
      count: data.count ?? 0,
      next: data.next ?? null,
      previous: data.previous ?? null,
      all: Array.isArray(data.all) ? data.all : [],
      results: Array.isArray(data.results) ? data.results : [],
    };
  }

  setToken(token: string) {
    this.token = token;
  }

  private getStoredToken(): string | null {
    if (this.token) return this.token;
    if (typeof window !== 'undefined') {
      return localStorage.getItem('paperless_token');
    }
    return null;
  }

  private async makeRequest<T>(
    endpoint: string,
    options: RequestInit = {}
  ): Promise<T> {
    const url = `${this.baseUrl}/api${endpoint}`;
    const token = this.getStoredToken();

    const headers: Record<string, string> = {
      'Accept': 'application/json',
      ...(options.headers as Record<string, string> || {}),
    };

    if (token) {
      headers['Authorization'] = `Token ${token}`;
    }

    if (options.body && !(options.body instanceof FormData)) {
      headers['Content-Type'] = 'application/json';
    }

    const response = await fetch(url, {
      ...options,
      headers,
    });

    if (!response.ok) {
      const errorText = await response.text();
      console.error('PaperlessService: Request failed:', response.status, errorText);
      throw new Error(`Request failed: ${response.status} ${errorText}`);
    }

    const contentType = response.headers.get('content-type');
    if (contentType && contentType.includes('application/json')) {
      return response.json();
    }
    
    return {} as T;
  }

  async authenticate(username: string, password: string): Promise<string> {
    const response = await fetch(`${this.baseUrl}/api/token/`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ username, password }),
    });

    if (!response.ok) {
      throw new Error('Authentication failed');
    }

    const data = await response.json();
    this.token = data.token;
    
    if (typeof window !== 'undefined') {
      localStorage.setItem('paperless_token', data.token);
    }
    
    return data.token;
  }

  async getDocuments(filters?: DocumentFilter): Promise<PaperlessListResponse<PaperlessDocument>> {
    const params = new URLSearchParams();
    
    if (filters?.search) {
      params.append('query', filters.search);
    }
    
    if (filters?.document_type) {
      params.append('document_type__id', filters.document_type.toString());
    }

    if (filters?.order_id) {
      params.append('custom_field_query', JSON.stringify(['order_id', 'exact', filters.order_id]));
    }

    if (filters?.task_id) {
      params.append('custom_field_query', JSON.stringify(['task_id', 'exact', filters.task_id]));
    }

    if (filters?.vendor_id) {
      params.append('custom_field_query', JSON.stringify(['vendor_id', 'exact', filters.vendor_id]));
    }

    const queryString = params.toString();
    const endpoint = `/documents/${queryString ? `?${queryString}` : ''}`;

    const data = await this.makeRequest<PaperlessListResponse<PaperlessDocument>>(endpoint);
    return this.normalizeListResponse(data);
  }

  async getDocument(id: number): Promise<PaperlessDocument> {
    return this.makeRequest<PaperlessDocument>(`/documents/${id}/`);
  }

  async getDocumentPreviewUrl(id: number): Promise<string> {
    const token = this.getStoredToken();
    return `${this.baseUrl}/api/documents/${id}/preview/?auth_token=${token}`;
  }

  async getDocumentDownloadUrl(id: number): Promise<string> {
    const token = this.getStoredToken();
    return `${this.baseUrl}/api/documents/${id}/download/?auth_token=${token}`;
  }

  async getDocumentThumbUrl(id: number): Promise<string> {
    const token = this.getStoredToken();
    return `${this.baseUrl}/api/documents/${id}/thumb/?auth_token=${token}`;
  }

  async getTags(): Promise<PaperlessListResponse<PaperlessTag>> {
    const data = await this.makeRequest<PaperlessListResponse<PaperlessTag>>('/tags/');
    return this.normalizeListResponse(data);
  }

  async getDocumentTypes(): Promise<PaperlessListResponse<PaperlessDocumentType>> {
    const data = await this.makeRequest<PaperlessListResponse<PaperlessDocumentType>>(
      '/document_types/'
    );
    return this.normalizeListResponse(data);
  }

  async getCustomFields(): Promise<PaperlessListResponse<PaperlessCustomField>> {
    const data = await this.makeRequest<PaperlessListResponse<PaperlessCustomField>>(
      '/custom_fields/'
    );
    return this.normalizeListResponse(data);
  }

  async createTag(name: string, color?: string): Promise<PaperlessTag> {
    return this.makeRequest<PaperlessTag>('/tags/', {
      method: 'POST',
      body: JSON.stringify({ name, color: color || '#3498db' }),
    });
  }

  async createDocumentType(name: string): Promise<PaperlessDocumentType> {
    return this.makeRequest<PaperlessDocumentType>('/document_types/', {
      method: 'POST',
      body: JSON.stringify({ name }),
    });
  }

  async createCustomField(name: string, dataType: PaperlessCustomField['data_type']): Promise<PaperlessCustomField> {
    return this.makeRequest<PaperlessCustomField>('/custom_fields/', {
      method: 'POST',
      body: JSON.stringify({ name, data_type: dataType }),
    });
  }

  async uploadDocument(
    file: File,
    metadata?: {
      title?: string;
      tags?: number[];
      document_type?: number;
      custom_fields?: Record<number, string | number | boolean>;
    }
  ): Promise<string> {
    const formData = new FormData();
    formData.append('document', file);

    if (metadata?.title) {
      formData.append('title', metadata.title);
    }

    if (metadata?.tags && metadata.tags.length > 0) {
      metadata.tags.forEach(tagId => {
        formData.append('tags', tagId.toString());
      });
    }

    if (metadata?.document_type) {
      formData.append('document_type', metadata.document_type.toString());
    }

    // Note: custom_fields cannot be set during upload
    // They will be set via PATCH after the document is created
    const customFieldsToSet = metadata?.custom_fields;

    const token = this.getStoredToken();
    const response = await fetch(`${this.baseUrl}/api/documents/post_document/`, {
      method: 'POST',
      headers: {
        Authorization: `Token ${token}`,
      },
      body: formData,
    });

    if (!response.ok) {
      const errorText = await response.text();
      throw new Error(`Upload failed: ${response.status} ${errorText}`);
    }

    const taskId = await response.text();
    
    // If custom fields were provided, we need to set them after upload
    // Store them for later application (the caller should handle this)
    if (customFieldsToSet && Object.keys(customFieldsToSet).length > 0) {
      // Store pending custom fields in sessionStorage for the polling to pick up
      const pendingFields = {
        title: metadata?.title,
        custom_fields: Object.entries(customFieldsToSet).map(([fieldId, value]) => ({
          field: parseInt(fieldId),
          value,
        })),
      };
      if (typeof window !== 'undefined') {
        sessionStorage.setItem(`pending_custom_fields_${metadata?.title}`, JSON.stringify(pendingFields));
      }
    }
    return taskId;
  }

  async updateDocumentTags(documentId: number, tagIds: number[]): Promise<PaperlessDocument> {
    return this.makeRequest<PaperlessDocument>(`/documents/${documentId}/`, {
      method: 'PATCH',
      body: JSON.stringify({ tags: tagIds }),
    });
  }

  async updateDocumentCustomFields(
    documentId: number, 
    customFields: { field: number; value: string | number | boolean | null }[]
  ): Promise<PaperlessDocument> {
    return this.makeRequest<PaperlessDocument>(`/documents/${documentId}/`, {
      method: 'PATCH',
      body: JSON.stringify({ custom_fields: customFields }),
    });
  }

  async searchDocuments(query: string): Promise<PaperlessListResponse<PaperlessDocument>> {
    return this.getDocuments({ search: query });
  }

  async getDocumentsByOrderId(orderId: string): Promise<PaperlessDocument[]> {
    const response = await this.getDocuments({ order_id: orderId });
    return response.results ?? [];
  }

  async getDocumentsByTaskId(taskId: string): Promise<PaperlessDocument[]> {
    const response = await this.getDocuments({ task_id: taskId });
    return response.results ?? [];
  }

  async getDocumentsByVendorId(vendorId: string): Promise<PaperlessDocument[]> {
    const response = await this.getDocuments({ vendor_id: vendorId });
    return response.results ?? [];
  }

  getLifecycleState(tags: PaperlessTag[]): string {
    const lifecycleTags = ['lifecycle-draft', 'lifecycle-submitted', 'lifecycle-approved', 'lifecycle-rejected', 'lifecycle-superseded'];
    for (const tag of tags) {
      if (lifecycleTags.includes(tag.slug || tag.name.toLowerCase().replace(/\s+/g, '-'))) {
        return tag.name.replace('lifecycle-', '').charAt(0).toUpperCase() + 
               tag.name.replace('lifecycle-', '').slice(1);
      }
    }
    return 'Unknown';
  }

  async ensureCustomFieldsExist(): Promise<{ 
    order_id: number; 
    task_id: number; 
    vendor_id: number; 
    version: number;
    order_name: number;
    task_name: number;
  }> {
    const existingFields = await this.getCustomFields();
    const fieldMap: Record<string, number> = {};

    for (const field of existingFields.results) {
      fieldMap[field.name] = field.id;
    }

    const requiredFields = [
      { name: 'order_id', type: 'string' as const },
      { name: 'task_id', type: 'string' as const },
      { name: 'vendor_id', type: 'string' as const },
      { name: 'version', type: 'integer' as const },
      { name: 'order_name', type: 'string' as const },
      { name: 'task_name', type: 'string' as const },
    ];

    for (const field of requiredFields) {
      if (!fieldMap[field.name]) {
        const created = await this.createCustomField(field.name, field.type);
        fieldMap[field.name] = created.id;
      }
    }

    return {
      order_id: fieldMap['order_id'],
      task_id: fieldMap['task_id'],
      vendor_id: fieldMap['vendor_id'],
      version: fieldMap['version'],
      order_name: fieldMap['order_name'],
      task_name: fieldMap['task_name'],
    };
  }

  async ensureTagsExist(): Promise<{ draft: number; submitted: number; approved: number; rejected: number; superseded: number }> {
    const existingTags = await this.getTags();
    const tagMap: Record<string, number> = {};

    for (const tag of existingTags.results) {
      tagMap[tag.name.toLowerCase()] = tag.id;
    }

    const requiredTags = [
      { name: 'lifecycle-draft', color: '#95a5a6' },
      { name: 'lifecycle-submitted', color: '#f39c12' },
      { name: 'lifecycle-approved', color: '#27ae60' },
      { name: 'lifecycle-rejected', color: '#e74c3c' },
      { name: 'lifecycle-superseded', color: '#9b59b6' },
    ];

    for (const tag of requiredTags) {
      if (!tagMap[tag.name]) {
        const created = await this.createTag(tag.name, tag.color);
        tagMap[tag.name] = created.id;
      }
    }

    return {
      draft: tagMap['lifecycle-draft'],
      submitted: tagMap['lifecycle-submitted'],
      approved: tagMap['lifecycle-approved'],
      rejected: tagMap['lifecycle-rejected'],
      superseded: tagMap['lifecycle-superseded'],
    };
  }

  // ============ WORKFLOW METHODS ============

  private async getLifecycleTagIds(): Promise<Record<string, number>> {
    const tags = await this.getTags();
    const lifecycleTagMap: Record<string, number> = {};
    
    for (const tag of tags.results) {
      const name = tag.name.toLowerCase();
      if (name.startsWith('lifecycle-')) {
        lifecycleTagMap[name] = tag.id;
      }
    }
    
    return lifecycleTagMap;
  }

  private removeLifecycleTags(tagIds: number[], lifecycleTagIds: number[]): number[] {
    return tagIds.filter(id => !lifecycleTagIds.includes(id));
  }

  async changeDocumentLifecycle(
    documentId: number,
    newState: 'draft' | 'submitted' | 'approved' | 'rejected' | 'superseded',
    comment?: string
  ): Promise<PaperlessDocument> {
    const lifecycleTags = await this.getLifecycleTagIds();
    const lifecycleTagIds = Object.values(lifecycleTags);
    const newTagId = lifecycleTags[`lifecycle-${newState}`];

    if (!newTagId) {
      throw new Error(`Lifecycle tag 'lifecycle-${newState}' not found. Run ensureTagsExist() first.`);
    }

    const document = await this.getDocument(documentId);
    const otherTags = this.removeLifecycleTags(document.tags, lifecycleTagIds);
    const updatedTags = [...otherTags, newTagId];

    const updatedDoc = await this.updateDocumentTags(documentId, updatedTags);

    if (comment) {
      await this.addDocumentNote(documentId, comment);
    }

    return updatedDoc;
  }

  async submitForApproval(documentId: number, submitterNote?: string): Promise<PaperlessDocument> {
    const note = submitterNote || `Submitted for approval on ${new Date().toLocaleString()}`;
    return this.changeDocumentLifecycle(documentId, 'submitted', note);
  }

  async approveDocument(documentId: number, approverName: string, approverNote?: string): Promise<PaperlessDocument> {
    const note = `Approved by ${approverName} on ${new Date().toLocaleString()}${approverNote ? `: ${approverNote}` : ''}`;
    return this.changeDocumentLifecycle(documentId, 'approved', note);
  }

  async rejectDocument(documentId: number, reviewerName: string, reason: string): Promise<PaperlessDocument> {
    const note = `Rejected by ${reviewerName} on ${new Date().toLocaleString()}: ${reason}`;
    return this.changeDocumentLifecycle(documentId, 'rejected', note);
  }

  async supersededDocument(documentId: number, newVersionDocId: number): Promise<PaperlessDocument> {
    const note = `Superseded by document #${newVersionDocId} on ${new Date().toLocaleString()}`;
    return this.changeDocumentLifecycle(documentId, 'superseded', note);
  }

  async revertToDraft(documentId: number, reason?: string): Promise<PaperlessDocument> {
    const note = `Reverted to draft on ${new Date().toLocaleString()}${reason ? `: ${reason}` : ''}`;
    return this.changeDocumentLifecycle(documentId, 'draft', note);
  }

  async addDocumentNote(documentId: number, note: string): Promise<void> {
    await this.makeRequest(`/documents/${documentId}/notes/`, {
      method: 'POST',
      body: JSON.stringify({ note }),
    });
  }

  async getDocumentNotes(documentId: number): Promise<Array<{ id: number; note: string; created: string; user: number }>> {
    const response = await this.makeRequest<Array<{ id: number; note: string; created: string; user: number }>>(
      `/documents/${documentId}/notes/`
    );
    return response;
  }

  canTransitionTo(currentState: string, targetState: string): boolean {
    const transitions: Record<string, string[]> = {
      'draft': ['submitted'],
      'submitted': ['approved', 'rejected', 'draft'],
      'approved': ['superseded'],
      'rejected': ['draft'],
      'superseded': [],
    };

    const normalized = currentState.toLowerCase().replace('lifecycle-', '');
    const allowed = transitions[normalized] || [];
    return allowed.includes(targetState.toLowerCase());
  }

  getAvailableTransitions(currentState: string): string[] {
    const transitions: Record<string, string[]> = {
      'draft': ['submitted'],
      'submitted': ['approved', 'rejected', 'draft'],
      'approved': ['superseded'],
      'rejected': ['draft'],
      'superseded': [],
    };

    const normalized = currentState.toLowerCase().replace('lifecycle-', '');
    return transitions[normalized] || [];
  }
}

export const paperlessService = new PaperlessService();
