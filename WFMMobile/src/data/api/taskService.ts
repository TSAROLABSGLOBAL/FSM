// Task API Service — handles documents, notes/comments, and task status
// Talks to task_service (port 8013) for documents/notes
// and process_service (port 8010) for task instances/status

import { Platform } from 'react-native';
import { processApiClient, taskApiClient, isMockMode, tokenStorage } from './apiClient';
import { Task, TaskStatus, MediaAttachment } from '../../domain/entities/Task';

async function buildFilePayload(
    fileUri: string,
    fileName: string,
    mimeType?: string,
): Promise<any> {
    if (Platform.OS === 'web') {
        const res = await fetch(fileUri);
        const blob = await res.blob();
        return new File([blob], fileName, {
            type: mimeType || blob.type || 'application/octet-stream',
        });
    }
    return { uri: fileUri, type: mimeType || 'application/octet-stream', name: fileName };
}

export interface TaskDocument {
    id: string;
    taskId: string;
    filename: string;
    documentType: string;
    storagePath: string;
    fileSize: number;
    uploadedBy: string;
    url?: string;
    createdAt: string;
}

export interface TaskNote {
    id?: string;
    text: string;
    createdBy: string;
    createdAt: string;
    updatedAt?: string;
}

const NOTE_ID_PATTERN =
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

/** True when the note id came from the task API (UUID) or mock mode. */
export function isPersistedNoteId(id?: string | null): id is string {
    if (!id?.trim()) return false;
    if (id.startsWith('mock_note_')) return true;
    return NOTE_ID_PATTERN.test(id);
}

function mapApiNote(raw: any): TaskNote {
    const id = raw?.id ?? raw?._id ?? raw?.note_id;
    return {
        id: typeof id === 'string' && id.trim() ? id : undefined,
        text: raw?.text ?? raw?.note ?? '',
        createdBy: raw?.created_by ?? raw?.createdBy ?? 'unknown',
        createdAt: raw?.created_at ?? raw?.createdAt ?? new Date().toISOString(),
        updatedAt: raw?.updated_at ?? raw?.updatedAt,
    };
}

function extractNotePayload(data: any): any {
    if (!data) return null;
    if (data.note) return data.note;
    if (data.id || data._id || data.note_id || data.text || data.note) return data;
    return null;
}

function normalizeDocumentUrl(url?: string): string | undefined {
    if (!url) return undefined;
    const taskBase = String(taskApiClient.defaults.baseURL ?? '').replace(/\/$/, '');
    if (!taskBase) return url;

    try {
        const parsed = new URL(url);
        const host = parsed.hostname.toLowerCase();
        const isTaskServiceUrl =
            parsed.port === '8013' ||
            parsed.port === '8080' ||
            host === 'localhost' ||
            host === '127.0.0.1' ||
            host === '10.0.2.2';
        if (
            isTaskServiceUrl &&
            (parsed.pathname.startsWith('/storage/') || parsed.pathname.startsWith('/api/v1/tasks/storage/'))
        ) {
            return `${taskBase}${parsed.pathname}${parsed.search}`;
        }
        return url;
    } catch {
        if (url.startsWith('/api/v1/tasks/')) {
            return `${taskBase}${url}`;
        }
        if (url.startsWith('/storage/')) {
            return `${taskBase}/api/v1/tasks${url}`;
        }
        return url;
    }
}

function mapPlanningDocument(d: any, taskId: string): TaskDocument | null {
    if (!d) return null;
    return {
        id: d.id ?? d._id,
        taskId: d.task_id ?? taskId,
        filename: d.filename,
        documentType: d.document_type ?? 'planning_document',
        storagePath: d.storage_path,
        fileSize: d.file_size ?? 0,
        uploadedBy: d.uploaded_by ?? 'Planning',
        url: normalizeDocumentUrl(d.url),
        createdAt: d.created_at,
    };
}

function isWorkOrderTask(task: Task): boolean {
    return Boolean(task.orderId?.trim());
}

function mapApiTask(raw: any): Task {
    return {
        id: raw.id ?? raw._id,
        title: raw.name ?? raw.title ?? 'Task',
        description: raw.description ?? raw.input_data?.description,
        status: raw.status ?? 'assigned',
        operationalPhase: raw.operational_phase ?? undefined,
        priority: raw.priority ?? 'medium',
        technicianId: raw.assigned_technician_id ?? raw.technician_id,
        technicianName: raw.technician_name ?? raw.assigned_technician_name,
        orderId: raw.order_id ?? raw.orderId,
        externalOrderId:
            raw.external_order_id
            ?? raw.externalOrderId
            ?? raw.input_data?.external_order_id
            ?? raw.input_data?.externalOrderId,
        taskDefinitionId: raw.task_definition_id ?? raw.taskDefinitionId,
        detailPanes: Array.isArray(raw.detail_panes) ? raw.detail_panes : raw.detailPanes ?? [],
        vendorId: raw.vendor_id,
        location: (() => {
            const loc = raw.location ?? raw.input_data?.location;
            if (!loc) return undefined;
            return {
                latitude: loc.lat ?? loc.latitude,
                longitude: loc.lng ?? loc.longitude,
                address: loc.address,
                city: loc.city,
            };
        })(),
        scheduledStart: raw.scheduled_start ?? raw.start_time,
        scheduledEnd: raw.scheduled_end ?? raw.end_time,
        estimatedDurationMinutes: raw.estimated_duration_minutes ?? raw.estimated_duration ?? raw.duration_minutes,
        requiredSkills: raw.required_skills ?? raw.skills_required ?? raw.input_data?.required_skills ?? [],
        attachments: (raw.attachments ?? raw.documents ?? []).map((a: any) => ({
            id: a.id ?? a._id ?? '',
            taskId: raw.id ?? raw._id ?? '',
            localUri: a.url ?? a.uri ?? '',
            type: a.type ?? a.document_type ?? 'document',
            syncStatus: 'uploaded' as const,
            remoteUrl: a.url,
            filename: a.filename ?? a.name ?? 'file',
            sizeBytes: a.file_size ?? a.size ?? 0,
            createdAt: a.created_at ?? '',
        })),
        outputNotes: Array.isArray(raw.notes) ? (raw.notes.length > 0 ? `${raw.notes.length} note(s)` : undefined) : raw.notes,
        createdAt: raw.created_at ?? new Date().toISOString(),
        updatedAt: raw.updated_at ?? new Date().toISOString(),
    };
}

async function postMultipart(path: string, form: FormData): Promise<any> {
    const baseUrl = String(taskApiClient.defaults.baseURL ?? '').replace(/\/$/, '');
    const token = await tokenStorage.get();
    const headers: Record<string, string> = {};
    if (token) headers.Authorization = `Bearer ${token}`;
    if (baseUrl.includes('ngrok')) headers['ngrok-skip-browser-warning'] = 'true';

    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 60000);
    try {
        const res = await fetch(`${baseUrl}${path}`, {
            method: 'POST',
            headers,
            body: form,
            signal: controller.signal,
        });
        const text = await res.text();
        let data: any = null;
        if (text) {
            try {
                data = JSON.parse(text);
            } catch {
                data = { message: text };
            }
        }
        if (!res.ok) {
            const message = data?.detail ?? data?.message ?? `Upload failed (${res.status})`;
            throw new Error(message);
        }
        return data;
    } finally {
        clearTimeout(timeout);
    }
}

export const taskService = {
    // ─── Task Instance CRUD (process_service :8010) ───────────────────────

    async getMyTasks(technicianId: string): Promise<Task[]> {
        void technicianId; // kept for interface compatibility; backend resolves identity from JWT
        const resp = await processApiClient.get<any[]>('/me/task-instances');
        return (resp.data ?? []).map(mapApiTask).filter(isWorkOrderTask);
    },

    async getUnassignedTasks(skills?: string[]): Promise<Task[]> {
        const params: Record<string, string> = {};
        if (skills?.length) params['skills'] = skills.join(',');
        const resp = await processApiClient.get<any[]>('/task-instances/unassigned', { params });
        return (resp.data ?? []).map(mapApiTask).filter(isWorkOrderTask);
    },

    async getAllTasks(skip = 0, limit = 100, status?: string): Promise<Task[]> {
        const params: Record<string, string> = { skip: String(skip), limit: String(limit) };
        if (status) params['status'] = status;
        const resp = await processApiClient.get<any[]>('/task-instances', { params });
        return (resp.data ?? []).map(mapApiTask).filter(isWorkOrderTask);
    },

    async getTaskById(taskId: string): Promise<Task> {
        const resp = await processApiClient.get<any>(`/task-instances/${taskId}`);
        return mapApiTask(resp.data);
    },

    async updateTask(taskId: string, updates: Record<string, any>): Promise<Task> {
        const resp = await processApiClient.put<any>(`/task-instances/${taskId}`, updates);
        return mapApiTask(resp.data);
    },

    async updateTaskStatus(taskId: string, status: TaskStatus, notes?: string): Promise<Task> {
        return this.updateTask(taskId, { status, notes });
    },

    async completeTask(taskId: string, outputData: Record<string, any> = {}, notes?: string): Promise<Task> {
        const params: Record<string, string> = {};
        if (notes) params['notes'] = notes;
        try {
            const resp = await processApiClient.post<any>(`/task-instances/${taskId}/complete`, outputData, { params });
            return mapApiTask(resp.data);
        } catch (err: any) {
            if (err?.response?.status === 400) {
                return this.updateTask(taskId, { status: 'completed', output_data: outputData, notes });
            }
            throw err;
        }
    },

    async reopenTask(taskId: string): Promise<Task> {
        return this.updateTask(taskId, { status: 'in_progress' });
    },

    // ─── Task Assignment (vendor_service :8009 + process_service :8010) ──

    async assignTask(
        taskId: string,
        technicianId: string,
        _opts?: { taskTitle?: string; message?: string }
    ): Promise<any> {
        // Step 1: Reserve in vendor service
        const assignResp = await import('./apiClient').then(m =>
            m.vendorApiClient.post(`/tasks/${taskId}/assign`, null, { params: { technician_id: technicianId } })
        );
        const assignment = assignResp.data;

        // Step 2: Update task instance in process service
        await processApiClient.put(`/task-instances/${taskId}`, {
            assigned_technician_id: technicianId,
            assigned_lead_id: assignment.lead_id,
            status: 'assigned',
        });
        // in_app + push are sent by process_service after persist (avoids duplicate notifications).

        return assignment;
    },

    async unassignTask(taskId: string, technicianId: string): Promise<void> {
        const { vendorApiClient } = await import('./apiClient');
        await vendorApiClient.delete(`/tasks/${taskId}/unassign`, { params: { technician_id: technicianId } });
        await processApiClient.put(`/task-instances/${taskId}`, {
            assigned_technician_id: null,
            assigned_lead_id: null,
            status: 'unassigned',
        });
    },

    // ─── Documents (task_service :8013) ──────────────────────────────────

    async getDocuments(taskId: string): Promise<TaskDocument[]> {
        const resp = await taskApiClient.get<{ documents: any[]; count: number }>(`/api/v1/tasks/${taskId}/documents`);
        return (resp.data.documents ?? []).map((d: any) => ({
            id: d.id ?? d._id,
            taskId: d.task_id,
            filename: d.filename,
            documentType: d.document_type ?? 'document',
            storagePath: d.storage_path,
            fileSize: d.file_size ?? 0,
            uploadedBy: d.uploaded_by,
            url: normalizeDocumentUrl(d.url),
            createdAt: d.created_at,
        }));
    },

    async getPlanningDocument(taskId: string): Promise<TaskDocument | null> {
        const resp = await taskApiClient.get<{ available: boolean; document?: any }>(`/api/v1/tasks/${taskId}/planning-document`);
        const d = resp.data.document;
        if (!resp.data.available || !d) return null;
        return mapPlanningDocument(d, taskId);
    },

    async getPlanningDocumentForTask(task: Task): Promise<TaskDocument | null> {
        const byId = await this.getPlanningDocument(task.id);
        if (byId || !task.orderId || !task.title) return byId;

        const resp = await taskApiClient.get<{ available: boolean; document?: any }>('/api/v1/tasks/planning-document/lookup', {
            params: { orderId: task.orderId, taskName: task.title },
        });
        const d = resp.data.document;
        if (!resp.data.available || !d) return null;
        return mapPlanningDocument(d, task.id);
    },

    async uploadDocument(taskId: string, fileUri: string, fileName: string, documentType = 'document', mimeType?: string): Promise<TaskDocument> {
        const form = new FormData();
        const filePayload = await buildFilePayload(fileUri, fileName, mimeType);
        form.append('file', filePayload);
        form.append('document_type', documentType);

        const data = await postMultipart(`/api/v1/tasks/${taskId}/upload-document`, form);

        return {
            id: data.id ?? data._id,
            taskId: data.task_id ?? taskId,
            filename: data.filename,
            documentType: data.document_type,
            storagePath: data.storage_path,
            fileSize: data.file_size,
            uploadedBy: data.uploaded_by,
            url: normalizeDocumentUrl(data.url),
            createdAt: data.created_at,
        };
    },

    async deleteDocument(documentId: string): Promise<void> {
        await taskApiClient.delete(`/api/v1/tasks/documents/${documentId}`);
    },

    // ─── Notes / Comments (task_service :8013) ──────────────────────────

    async getNotes(taskId: string): Promise<TaskNote[]> {
        const resp = await taskApiClient.get<{ notes: any[]; count: number }>(`/api/v1/tasks/${taskId}/notes`);
        return (resp.data.notes ?? []).map((n: any) => mapApiNote(n));
    },

    async addNote(taskId: string, noteText: string): Promise<TaskNote> {
        const params = new URLSearchParams();
        params.append('note', noteText);

        const resp = await taskApiClient.post<{ note: any }>(`/api/v1/tasks/${taskId}/notes`, params, {
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        });
        const n = extractNotePayload(resp.data);
        if (!n) {
            throw new Error('Note response missing from task API');
        }
        return mapApiNote(n);
    },

    async updateNote(taskId: string, noteId: string, noteText: string): Promise<TaskNote> {
        const params = new URLSearchParams();
        params.append('note', noteText);

        const resp = await taskApiClient.put<{ note: any }>(`/api/v1/tasks/${taskId}/notes/${noteId}`, params, {
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        });
        const n = extractNotePayload(resp.data);
        if (!n) {
            throw new Error('Note response missing from task API');
        }
        const mapped = mapApiNote(n);
        return { ...mapped, id: mapped.id ?? noteId };
    },

    async deleteNote(taskId: string, noteId: string): Promise<void> {
        await taskApiClient.delete(`/api/v1/tasks/${taskId}/notes/${noteId}`);
    },

    // ─── Inventory devices (process_service) ─────────────────────────────

    async searchInventoryDevices(filters: {
        city?: string;
        partNumber?: string;
        modelNumber?: string;
        serialNumber?: string;
        limit?: number;
    } = {}): Promise<{ items: InventoryDevice[]; total: number }> {
        const params: Record<string, string> = {
            limit: String(filters.limit ?? 50),
        };
        if (filters.city?.trim()) params.city = filters.city.trim();
        if (filters.partNumber?.trim()) params.partNumber = filters.partNumber.trim();
        if (filters.modelNumber?.trim()) params.modelNumber = filters.modelNumber.trim();
        if (filters.serialNumber?.trim()) params.serialNumber = filters.serialNumber.trim();

        const resp = await processApiClient.get<{ items?: any[]; total?: number } | any[]>(
            '/inventory/devices/search',
            { params },
        );
        const data = resp.data;
        const rawItems = Array.isArray(data) ? data : (data?.items ?? []);
        const items: InventoryDevice[] = rawItems.map(mapInventoryDevice);
        const total = Array.isArray(data)
            ? items.length
            : (typeof data?.total === 'number' ? data.total : items.length);
        return { items, total };
    },

    async getTaskDevices(taskId: string): Promise<AssignedDevice[]> {
        const resp = await processApiClient.get<any[]>(`/task-instances/${taskId}/devices`);
        return parseAssignedDevices(resp.data);
    },

    async assignTaskDevices(taskId: string, devices: InventoryDevice[]): Promise<AssignedDevice[]> {
        const payload = {
            devices: devices.map((device) => ({
                inventory_device_id: device.id,
                name: deviceLabel(device),
                part_number: device.partNumber ?? null,
                serial_number: device.serialNumber ?? null,
                manufacturer: device.manufacturer ?? null,
                model_number: device.modelNumber ?? null,
                category: device.category ?? null,
                equipment_type: device.equipmentType ?? null,
                resource_status: device.resourceStatus ?? null,
                '@type': device['@type'] ?? null,
            })),
        };
        const resp = await processApiClient.post<any>(`/task-instances/${taskId}/devices`, payload);
        return parseAssignedDevices(resp.data?.devices ?? payload.devices);
    },

    async unassignTaskDevice(taskId: string, inventoryDeviceId: string): Promise<void> {
        await processApiClient.delete(
            `/task-instances/${taskId}/devices/${encodeURIComponent(inventoryDeviceId)}`,
        );
    },

    async unassignAllTaskDevices(taskId: string): Promise<void> {
        await processApiClient.delete(`/task-instances/${taskId}/devices`);
    },

    async installTaskDevice(taskId: string, inventoryDeviceId: string): Promise<AssignedDevice> {
        const resp = await processApiClient.post<any>(
            `/task-instances/${taskId}/devices/${encodeURIComponent(inventoryDeviceId)}/install`,
        );
        const parsed = parseAssignedDevices([resp.data]);
        return parsed[0] ?? {
            id: inventoryDeviceId,
            name: inventoryDeviceId,
            resourceStatus: 'Installed',
        };
    },

    async searchInstalledDevices(filters: {
        partNumber?: string;
        serialNumber?: string;
        macId?: string;
        assetTag?: string;
        modelNumber?: string;
    } = {}): Promise<{ items: InventoryDevice[]; total: number }> {
        const params: Record<string, string> = {};
        if (filters.partNumber?.trim()) params.partNumber = filters.partNumber.trim();
        if (filters.serialNumber?.trim()) params.serialNumber = filters.serialNumber.trim();
        if (filters.macId?.trim()) params.macId = filters.macId.trim();
        if (filters.assetTag?.trim()) params.assetTag = filters.assetTag.trim();
        if (filters.modelNumber?.trim()) params.modelNumber = filters.modelNumber.trim();

        const resp = await processApiClient.get<{ items?: any[]; total?: number } | any[]>(
            '/inventory/devices/installed/search',
            { params },
        );
        const data = resp.data;
        const rawItems = Array.isArray(data) ? data : (data?.items ?? []);
        const items = rawItems.map(mapInventoryDevice).filter((d) => d.id);
        const total = Array.isArray(data)
            ? items.length
            : (typeof data?.total === 'number' ? data.total : items.length);
        return { items, total };
    },

    async getFaultyDevices(taskId: string): Promise<FaultyDevice[]> {
        const resp = await processApiClient.get<any[]>(`/task-instances/${taskId}/faulty-devices`);
        return parseFaultyDevices(resp.data);
    },

    async markDeviceFaulty(taskId: string, device: InventoryDevice, faultReason: string, notes?: string): Promise<FaultyDevice> {
        const resp = await processApiClient.post<any>(`/task-instances/${taskId}/faulty-devices`, {
            inventory_device_id: device.id,
            name: deviceLabel(device),
            part_number: device.partNumber ?? null,
            serial_number: device.serialNumber ?? null,
            mac_id: device.macId ?? null,
            asset_tag: device.assetTag ?? null,
            model_number: device.modelNumber ?? null,
            manufacturer: device.manufacturer ?? null,
            category: device.category ?? null,
            equipment_type: device.equipmentType ?? null,
            resource_status: 'Faulty',
            lifecycle_sub_state: device.lifecycleSubState ?? 'ASSIGNED',
            '@type': device['@type'] ?? null,
            fault_reason: faultReason,
            notes: notes?.trim() || null,
        });
        return parseFaultyDevices([resp.data])[0] ?? {
            id: device.id,
            name: deviceLabel(device),
            faultReason,
            notes: notes?.trim() || undefined,
            partNumber: device.partNumber,
            serialNumber: device.serialNumber,
            macId: device.macId,
            assetTag: device.assetTag,
            modelNumber: device.modelNumber,
        };
    },

    async clearDeviceFault(taskId: string, inventoryDeviceId: string): Promise<FaultyDevice[]> {
        const resp = await processApiClient.delete<any[]>(
            `/task-instances/${taskId}/faulty-devices/${encodeURIComponent(inventoryDeviceId)}`,
        );
        return parseFaultyDevices(resp.data);
    },

    async uninstallTaskDevice(taskId: string, inventoryDeviceId: string): Promise<AssignedDevice> {
        const resp = await processApiClient.post<any>(
            `/task-instances/${taskId}/devices/${encodeURIComponent(inventoryDeviceId)}/uninstall`,
        );
        const parsed = parseAssignedDevices([resp.data]);
        return parsed[0] ?? {
            id: inventoryDeviceId,
            name: inventoryDeviceId,
            resourceStatus: 'Reserved',
        };
    },

    // ─── Materials (process_service → inventory material-stock) ──────────
    // The task id is the inventory reservation number.

    async searchMaterials(
        filters: { materialId?: string; materialName?: string; city?: string } = {},
    ): Promise<InventoryMaterial[]> {
        const params: Record<string, string> = {};
        if (filters.materialId?.trim()) params.materialId = filters.materialId.trim();
        if (filters.materialName?.trim()) params.materialName = filters.materialName.trim();
        if (filters.city?.trim()) params.city = filters.city.trim();
        const resp = await processApiClient.get<{ items?: any[] } | any[]>('/inventory/materials/search', { params });
        const data = resp.data;
        const rawItems = Array.isArray(data) ? data : (data?.items ?? []);
        return rawItems.map(mapInventoryMaterial).filter((m) => m.materialId);
    },

    async getTaskMaterials(taskId: string): Promise<TaskMaterial[]> {
        const resp = await processApiClient.get<any[]>(`/task-instances/${taskId}/materials`);
        return parseTaskMaterials(resp.data);
    },

    /** Adds the quantities to what the task already has reserved. */
    async reserveTaskMaterials(taskId: string, materials: MaterialQuantity[]): Promise<TaskMaterial[]> {
        const resp = await processApiClient.post<any[]>(`/task-instances/${taskId}/materials`, {
            materials: materials.map((m) => ({ material_id: m.materialId, quantity: m.quantity })),
        });
        return parseTaskMaterials(resp.data);
    },

    /** Partially unreserves: each quantity is returned to inventory. */
    async unreserveTaskMaterials(taskId: string, materials: MaterialQuantity[]): Promise<TaskMaterial[]> {
        const resp = await processApiClient.post<any[]>(`/task-instances/${taskId}/materials/unreserve`, {
            materials: materials.map((m) => ({ material_id: m.materialId, quantity: m.quantity })),
        });
        return parseTaskMaterials(resp.data);
    },

    async unreserveAllTaskMaterials(taskId: string): Promise<TaskMaterial[]> {
        const resp = await processApiClient.delete<any[]>(`/task-instances/${taskId}/materials`);
        return parseTaskMaterials(resp.data);
    },

    async confirmTaskMaterials(taskId: string): Promise<TaskMaterial[]> {
        const resp = await processApiClient.post<any[]>(`/task-instances/${taskId}/materials/confirm`);
        return parseTaskMaterials(resp.data);
    },

    async releaseTaskMaterials(taskId: string): Promise<TaskMaterial[]> {
        const resp = await processApiClient.post<any[]>(`/task-instances/${taskId}/materials/release`);
        return parseTaskMaterials(resp.data);
    },

    /**
     * Newest external test result linked to the task. Returns null when the task
     * has no linked results (HTTP 404) or the app is in mock mode.
     */
    async getLatestExternalTestResult(taskId: string): Promise<ExternalTestResult | null> {
        if (isMockMode()) return null;
        try {
            const resp = await processApiClient.get<any>(
                `/task-instances/${encodeURIComponent(taskId)}/test-results/latest`,
            );
            return mapExternalTestResult(resp.data);
        } catch (err: any) {
            if (err?.response?.status === 404) return null;
            throw err;
        }
    },
};

export interface TestMeasurement {
    name?: string;
    value?: unknown;
    unit?: string | null;
    lowerLimit?: number | string | null;
    upperLimit?: number | string | null;
    status?: string | null;
}

export interface TestDevice {
    model?: string | null;
    manufacturer?: string | null;
    serialNumber?: string | null;
    firmwareVersion?: string | null;
    calibrationDate?: string | null;
}

export interface TestDocument {
    fileName?: string | null;
    contentType?: string | null;
    url?: string | null;
    sizeBytes?: number | null;
}

export interface ExternalTestResult {
    resultId?: string;
    externalResultId?: string;
    sourceSystem?: string;
    workOrderId?: string;
    externalOrderId?: string | null;
    taskId?: string;
    testType?: string;
    taskDefinitionId?: string | null;
    evidenceSlot?: string | null;
    status?: string;
    linkStatus?: string;
    measuredAt?: string;
    receivedAt?: string;
    idempotencyKey?: string | null;
    correlationId?: string | null;
    results?: TestMeasurement[] | null;
    device?: TestDevice | null;
    document?: TestDocument | null;
    attributes?: Record<string, unknown> | null;
    evidenceStatus?: string | null;
    documentStatus?: string | null;
    documentId?: string | null;
}

function mapExternalTestResult(raw: any): ExternalTestResult | null {
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
    const measurements = Array.isArray(raw.results)
        ? raw.results.map((row: any) => ({
            name: row?.name,
            value: row?.value,
            unit: row?.unit ?? null,
            lowerLimit: row?.lowerLimit ?? row?.lower_limit ?? null,
            upperLimit: row?.upperLimit ?? row?.upper_limit ?? null,
            status: row?.status ?? null,
        }))
        : [];
    const device = raw.device && typeof raw.device === 'object' ? raw.device : null;
    const document = raw.document && typeof raw.document === 'object' ? raw.document : null;
    return {
        resultId: raw.resultId ?? raw.result_id,
        externalResultId: raw.externalResultId ?? raw.external_result_id,
        sourceSystem: raw.sourceSystem ?? raw.source_system,
        workOrderId: raw.workOrderId ?? raw.work_order_id,
        externalOrderId: raw.externalOrderId ?? raw.external_order_id ?? null,
        taskId: raw.taskId ?? raw.task_id,
        testType: raw.testType ?? raw.test_type,
        taskDefinitionId: raw.taskDefinitionId ?? raw.task_definition_id ?? null,
        evidenceSlot: raw.evidenceSlot ?? raw.evidence_slot ?? null,
        status: raw.status,
        linkStatus: raw.linkStatus ?? raw.link_status,
        measuredAt: raw.measuredAt ?? raw.measured_at,
        receivedAt: raw.receivedAt ?? raw.received_at,
        idempotencyKey: raw.idempotencyKey ?? raw.idempotency_key ?? null,
        correlationId: raw.correlationId ?? raw.correlation_id ?? null,
        results: measurements,
        device: device
            ? {
                model: device.model ?? null,
                manufacturer: device.manufacturer ?? null,
                serialNumber: device.serialNumber ?? device.serial_number ?? null,
                firmwareVersion: device.firmwareVersion ?? device.firmware_version ?? null,
                calibrationDate: device.calibrationDate ?? device.calibration_date ?? null,
            }
            : null,
        document: document
            ? {
                fileName: document.fileName ?? document.file_name ?? null,
                contentType: document.contentType ?? document.content_type ?? null,
                url: document.url ?? null,
                sizeBytes: document.sizeBytes ?? document.size_bytes ?? null,
            }
            : null,
        attributes: raw.attributes && typeof raw.attributes === 'object' && !Array.isArray(raw.attributes)
            ? raw.attributes
            : null,
        evidenceStatus: raw.evidenceStatus ?? raw.evidence_status ?? null,
        documentStatus: raw.documentStatus ?? raw.document_status ?? null,
        documentId: raw.documentId ?? raw.document_id ?? null,
    };
}

/** An available material from the inventory search. {@code quantity} is the available stock. */
export interface InventoryMaterial {
    materialId: string;
    materialName: string;
    packSize?: string;
    quantity: number;
    manufacturer?: string;
    specifications?: string;
    /** Inventory place id holding the stock. */
    stockLocation?: string;
}

export interface MaterialQuantity {
    materialId: string;
    quantity: number;
}

/** A material reserved for a task. {@code status} is RESERVED, CONFIRMED or PARTIALLY_CONFIRMED. */
export interface TaskMaterial {
    materialId: string;
    materialName: string;
    packSize?: string;
    manufacturer?: string;
    specifications?: string;
    reservedQuantity: number;
    confirmedQuantity: number;
    availableQuantity?: number;
    status: string;
    reservationNumber?: string;
}

export function materialStatusLabel(status: string): string {
    if (status === 'PARTIALLY_CONFIRMED') return 'Partially Confirmed';
    return status === 'CONFIRMED' ? 'Confirmed' : 'Reserved';
}

function mapInventoryMaterial(m: any): InventoryMaterial {
    return {
        materialId: m?.materialId ?? m?.material_id ?? '',
        materialName: m?.materialName ?? m?.material_name ?? '',
        packSize: m?.packSize ?? m?.pack_size ?? undefined,
        quantity: Number(m?.quantity ?? 0),
        manufacturer: m?.manufacturer ?? undefined,
        specifications: m?.specifications ?? undefined,
        stockLocation: m?.stockLocation ?? m?.stock_location ?? undefined,
    };
}

export function parseTaskMaterials(materials: any): TaskMaterial[] {
    if (!Array.isArray(materials)) return [];
    return materials
        .map((m) => {
            const materialId = m?.material_id ?? m?.materialId;
            if (!materialId) return null;
            const available = m?.available_quantity ?? m?.availableQuantity;
            return {
                materialId,
                materialName: m?.material_name ?? m?.materialName ?? materialId,
                packSize: m?.pack_size ?? m?.packSize ?? undefined,
                manufacturer: m?.manufacturer ?? undefined,
                specifications: m?.specifications ?? undefined,
                reservedQuantity: Number(m?.reserved_quantity ?? m?.reservedQuantity ?? 0),
                confirmedQuantity: Number(m?.confirmed_quantity ?? m?.confirmedQuantity ?? 0),
                availableQuantity: available != null ? Number(available) : undefined,
                status: m?.status ?? 'RESERVED',
                reservationNumber: m?.reservation_number ?? m?.reservationNumber ?? undefined,
            } as TaskMaterial;
        })
        .filter((m): m is TaskMaterial => m !== null);
}

export interface InventoryDevice {
    id: string;
    name?: string;
    partNumber?: string;
    modelNumber?: string;
    serialNumber?: string;
    manufacturer?: string;
    category?: string;
    equipmentType?: string;
    resourceStatus?: string;
    lifecycleSubState?: string;
    macId?: string;
    assetTag?: string;
    /** Warehouse / van stock location from UIM resourceCharacteristic.stockLocation. */
    stockLocation?: string;
    '@type'?: string;
}

export interface FaultyDevice {
    id: string;
    name: string;
    partNumber?: string;
    serialNumber?: string;
    macId?: string;
    assetTag?: string;
    modelNumber?: string;
    manufacturer?: string;
    category?: string;
    equipmentType?: string;
    resourceStatus?: string;
    lifecycleSubState?: string;
    type?: string;
    faultReason: string;
    notes?: string;
}

export const FAULT_REASONS = [
    'No Power',
    'No Signal',
    'Hardware Failure',
    'Configuration Issue',
    'Other',
] as const;

/** Pull stockLocation from a top-level field or resourceCharacteristic list. */
function extractStockLocation(raw: any): string | undefined {
    if (!raw || typeof raw !== 'object') return undefined;
    const top = raw.stockLocation ?? raw.stock_location;
    if (typeof top === 'string' && top.trim()) return top.trim();
    const chars = raw.resourceCharacteristic;
    if (!Array.isArray(chars)) return undefined;
    const match = chars.find(
        (c: any) =>
            c &&
            (c.name === 'stockLocation' || c.name === 'stock_location') &&
            typeof c.value === 'string' &&
            c.value.trim(),
    );
    return match?.value?.trim() || undefined;
}

function mapInventoryDevice(d: any): InventoryDevice {
    return {
        id: d?.id ?? '',
        name: d?.name,
        partNumber: d?.partNumber ?? d?.part_number,
        modelNumber: d?.modelNumber ?? d?.model_number,
        serialNumber: d?.serialNumber ?? d?.serial_number,
        manufacturer: d?.manufacturer,
        category: d?.category,
        equipmentType: d?.equipmentType ?? d?.equipment_type,
        resourceStatus: d?.resourceStatus ?? d?.resource_status,
        lifecycleSubState: d?.lifecycleSubState ?? d?.lifecycle_sub_state,
        macId: d?.macId ?? d?.mac_id,
        assetTag: d?.assetTag ?? d?.asset_tag,
        stockLocation: extractStockLocation(d),
        '@type': d?.['@type'] ?? d?.type,
    };
}

export function parseFaultyDevices(devices: any): FaultyDevice[] {
    if (!Array.isArray(devices)) return [];
    return devices
        .map((d) => {
            const id = d?.inventory_device_id ?? d?.id ?? '';
            if (!id) return null;
            return {
                id,
                name: d?.name || id,
                partNumber: d?.part_number ?? d?.partNumber ?? undefined,
                serialNumber: d?.serial_number ?? d?.serialNumber ?? undefined,
                macId: d?.mac_id ?? d?.macId ?? undefined,
                assetTag: d?.asset_tag ?? d?.assetTag ?? undefined,
                modelNumber: d?.model_number ?? d?.modelNumber ?? undefined,
                manufacturer: d?.manufacturer ?? undefined,
                category: d?.category ?? undefined,
                equipmentType: d?.equipment_type ?? d?.equipmentType ?? undefined,
                resourceStatus: 'Faulty',
                lifecycleSubState: d?.lifecycle_sub_state ?? d?.lifecycleSubState ?? undefined,
                type: d?.['@type'] ?? d?.type ?? undefined,
                faultReason: d?.fault_reason ?? d?.faultReason ?? '',
                notes: d?.notes ?? undefined,
            } as FaultyDevice;
        })
        .filter((d): d is FaultyDevice => d !== null);
}

/** A device assigned to a task, carrying the attribute snapshot stored server-side. */
export interface AssignedDevice {
    id: string;
    name: string;
    partNumber?: string;
    serialNumber?: string;
    manufacturer?: string;
    modelNumber?: string;
    category?: string;
    equipmentType?: string;
    resourceStatus?: string;
    type?: string;
    latitude?: number;
    longitude?: number;
    postalCode?: string;
    countryCode?: string;
    /** UIM place snapshot captured at assign time. */
    place?: Record<string, unknown>;
}

export function deviceLabel(device: Pick<InventoryDevice, 'id' | 'name' | 'partNumber'>): string {
    return device.name || device.partNumber || device.id;
}

export function parseAssignedDevices(devices: any): AssignedDevice[] {
    if (!Array.isArray(devices)) return [];
    return devices
        .map((d) => {
            const id = d?.inventory_device_id ?? d?.id ?? '';
            const name = d?.name || id;
            if (!id && !name) return null;
            const latitude = d?.latitude != null ? Number(d.latitude) : undefined;
            const longitude = d?.longitude != null ? Number(d.longitude) : undefined;
            return {
                id,
                name,
                partNumber: d?.part_number ?? d?.partNumber ?? undefined,
                serialNumber: d?.serial_number ?? d?.serialNumber ?? undefined,
                manufacturer: d?.manufacturer ?? undefined,
                modelNumber: d?.model_number ?? d?.modelNumber ?? undefined,
                category: d?.category ?? undefined,
                equipmentType: d?.equipment_type ?? d?.equipmentType ?? undefined,
                resourceStatus: d?.resource_status ?? d?.resourceStatus ?? undefined,
                type: d?.['@type'] ?? d?.type ?? undefined,
                latitude: Number.isFinite(latitude) ? latitude : undefined,
                longitude: Number.isFinite(longitude) ? longitude : undefined,
                postalCode: d?.postal_code ?? d?.postalCode ?? undefined,
                countryCode: d?.country_code ?? d?.countryCode ?? undefined,
                place: d?.place && typeof d.place === 'object' ? d.place : undefined,
            } as AssignedDevice;
        })
        .filter((d): d is AssignedDevice => d !== null);
}
