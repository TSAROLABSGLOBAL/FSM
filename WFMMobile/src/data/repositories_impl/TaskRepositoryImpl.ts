// Data Layer: Task Repository Implementation
// Online: fetches/updates from process_service
// Offline: falls through to AsyncStorage queue
// Sync: flushes queued mutations when network returns

import AsyncStorage from '@react-native-async-storage/async-storage';
import { ITaskRepository } from '../../domain/repositories';
import { Task, TaskStatus, MediaAttachment } from '../../domain/entities/Task';
import { processApiClient } from '../api/apiClient';

const QUEUE_KEY = 'wfm_mutation_queue';
const TASKS_CACHE_KEY = 'wfm_tasks_cache';

type QueuedMutation = {
    id: string;
    type: 'UPDATE_STATUS' | 'ASSIGN' | 'ATTACH_MEDIA';
    payload: Record<string, any>;
    timestamp: number;
};

// ─── Queue Helpers ─────────────────────────────────────────────────────────────
async function readQueue(): Promise<QueuedMutation[]> {
    const raw = await AsyncStorage.getItem(QUEUE_KEY);
    return raw ? JSON.parse(raw) : [];
}

async function pushToQueue(mutation: QueuedMutation): Promise<void> {
    const queue = await readQueue();
    queue.push(mutation);
    await AsyncStorage.setItem(QUEUE_KEY, JSON.stringify(queue));
}

async function clearQueue(): Promise<void> {
    await AsyncStorage.removeItem(QUEUE_KEY);
}

// ─── API / Mock helpers ────────────────────────────────────────────────────────
async function fetchTasksFromApi(params?: Record<string, string>): Promise<Task[]> {
    const resp = await processApiClient.get<{ items?: any[]; data?: any[] }>('/api/v1/processes/tasks', { params });
    const raw: any[] = resp.data?.items ?? resp.data?.data ?? (resp.data as any) ?? [];
    return raw.map(mapApiTask);
}

function mapApiTask(raw: any): Task {
    return {
        id: raw.id ?? raw._id,
        title: raw.name ?? raw.title ?? 'Task',
        description: raw.description,
        status: raw.status ?? 'assigned',
        operationalPhase: raw.operational_phase ?? undefined,
        priority: raw.priority ?? 'medium',
        technicianId: raw.assigned_technician_id ?? raw.technician_id,
        technicianName: raw.technician_name,
        vendorId: raw.vendor_id,
        location: raw.location
            ? {
                latitude: raw.location.latitude ?? raw.location.lat,
                longitude: raw.location.longitude ?? raw.location.lng,
                address: raw.location.address,
                city: raw.location.city,
            }
            : undefined,
        scheduledStart: raw.scheduled_start ?? raw.start_time,
        scheduledEnd: raw.scheduled_end ?? raw.end_time,
        estimatedDurationMinutes: raw.estimated_duration ?? raw.duration_minutes,
        requiredSkills: raw.required_skills ?? raw.skills_required,
        attachments: [],
        createdAt: raw.created_at ?? new Date().toISOString(),
        updatedAt: raw.updated_at ?? new Date().toISOString(),
    };
}

// ─── Implementation ────────────────────────────────────────────────────────────
export class TaskRepositoryImpl implements ITaskRepository {
    async getMyTasks(technicianId: string): Promise<Task[]> {
        try {
            const tasks = await fetchTasksFromApi({ assigned_technician_id: technicianId, limit: '200' });
            // Cache locally
            await AsyncStorage.setItem(`${TASKS_CACHE_KEY}_${technicianId}`, JSON.stringify(tasks));
            return tasks;
        } catch {
            // Serve from cache when offline
            const cached = await AsyncStorage.getItem(`${TASKS_CACHE_KEY}_${technicianId}`);
            return cached ? JSON.parse(cached) : [];
        }
    }

    async getUnassignedTasks(): Promise<Task[]> {
        try {
            const tasks = await fetchTasksFromApi({ status: 'unassigned', limit: '200' });
            return tasks;
        } catch {
            return [];
        }
    }

    async getAllTasks(vendorId?: string): Promise<Task[]> {
        const params: Record<string, string> = { limit: '500' };
        if (vendorId) params['vendor_id'] = vendorId;
        return fetchTasksFromApi(params);
    }

    async getTaskById(taskId: string): Promise<Task | null> {
        try {
            const resp = await processApiClient.get<any>(`/api/v1/processes/tasks/${taskId}`);
            return mapApiTask(resp.data);
        } catch {
            return null;
        }
    }

    async updateTaskStatus(taskId: string, status: TaskStatus, notes?: string): Promise<Task> {
        const mutation: QueuedMutation = {
            id: `${taskId}_${Date.now()}`,
            type: 'UPDATE_STATUS',
            payload: { taskId, status, notes },
            timestamp: Date.now(),
        };

        try {
            // Optimistic: try API immediately
            const resp = await processApiClient.post<any>(`/api/v1/processes/tasks/${taskId}/status`, { status, notes });
            return mapApiTask(resp.data);
        } catch {
            // Queue for later sync (offline mode)
            await pushToQueue(mutation);
            // Return local optimistic update
            return { id: taskId, title: '', status, priority: 'medium', createdAt: '', updatedAt: new Date().toISOString() };
        }
    }

    async assignTask(taskId: string, technicianId: string): Promise<Task> {
        const resp = await processApiClient.post<any>(`/api/v1/processes/tasks/${taskId}/assign`, { technician_id: technicianId });
        return mapApiTask(resp.data);
    }

    async addAttachment(attachment: Omit<MediaAttachment, 'id'>): Promise<MediaAttachment> {
        const id = `attach_${Date.now()}`;
        const full: MediaAttachment = { ...attachment, id };

        // Queue the upload
        await pushToQueue({
            id,
            type: 'ATTACH_MEDIA',
            payload: full as any,
            timestamp: Date.now(),
        });

        return full;
    }

    // ─── Background Sync ──────────────────────────────────────────────────────
    async syncPendingChanges(): Promise<{ synced: number; failed: number }> {
        const queue = await readQueue();
        if (queue.length === 0) return { synced: 0, failed: 0 };

        let synced = 0;
        let failed = 0;
        const remaining: QueuedMutation[] = [];

        for (const mutation of queue) {
            try {
                if (mutation.type === 'UPDATE_STATUS') {
                    const { taskId, status, notes } = mutation.payload;
                    await processApiClient.post(`/api/v1/processes/tasks/${taskId}/status`, { status, notes });
                    synced++;
                } else if (mutation.type === 'ATTACH_MEDIA') {
                    // Upload the file via FormData
                    const attachment = mutation.payload as MediaAttachment;
                    const form = new FormData();
                    form.append('file', { uri: attachment.localUri, type: attachment.type, name: attachment.filename } as any);
                    form.append('task_id', attachment.taskId);
                    await processApiClient.post(`/api/v1/processes/tasks/${attachment.taskId}/attachments`, form);
                    synced++;
                }
            } catch {
                failed++;
                remaining.push(mutation);
            }
        }

        await AsyncStorage.setItem(QUEUE_KEY, JSON.stringify(remaining));
        return { synced, failed };
    }
}

export const taskRepository = new TaskRepositoryImpl();
