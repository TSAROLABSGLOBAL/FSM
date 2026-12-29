// Mock Task Data Service — same task set as the backend's seeded task instances

import { Task, TaskStatus, TaskPriority } from '../../domain/entities/Task';
import fixtures from './mock-task-fixtures.json';

type FixtureTask = (typeof fixtures.tasks)[number];

const VENDOR_ID = fixtures.vendorId;

function mapPriority(p: string): TaskPriority {
    if (p === 'critical') return 'urgent';
    return p as TaskPriority;
}

function buildBaseTasks(): Task[] {
    const now = Date.now();
    return fixtures.tasks.map((f: FixtureTask) => {
        const scheduledStart = new Date(now + f.scheduledStartOffsetMs).toISOString();
        const scheduledEnd =
            f.scheduledEndOffsetMs != null
                ? new Date(now + f.scheduledEndOffsetMs).toISOString()
                : undefined;
        const createdAt = new Date(now - 86400000).toISOString();
        const t: Task = {
            id: f.id,
            title: f.title,
            description: f.description,
            status: f.status as TaskStatus,
            priority: mapPriority(f.priority),
            technicianId: f.technicianId ?? undefined,
            technicianName: f.technicianName ?? undefined,
            vendorId: VENDOR_ID,
            orderId: fixtures.orderId,
            externalOrderId: fixtures.orderId,
            location: {
                latitude: f.location.lat,
                longitude: f.location.lng,
                address: f.location.address,
            },
            scheduledStart,
            scheduledEnd,
            estimatedDurationMinutes: f.estimatedDurationMinutes,
            requiredSkills: [...f.requiredSkills],
            attachments: [],
            createdAt,
            updatedAt: new Date().toISOString(),
        };
        return t;
    });
}

let taskStore: Task[] = buildBaseTasks();

export const mockDemoProcessInstanceId = fixtures.processInstanceId;
export const mockDemoOrderId = fixtures.orderId;

export const mockTaskService = {
    getMyTasks(technicianId: string): Promise<Task[]> {
        return Promise.resolve(taskStore.filter((t) => t.technicianId === technicianId));
    },
    getUnassignedTasks(): Promise<Task[]> {
        return Promise.resolve(taskStore.filter((t) => !t.technicianId));
    },
    getAllTasks(vendorId?: string): Promise<Task[]> {
        return Promise.resolve(vendorId ? taskStore.filter((t) => t.vendorId === vendorId) : taskStore);
    },
    getTaskById(taskId: string): Promise<Task | null> {
        return Promise.resolve(taskStore.find((t) => t.id === taskId) ?? null);
    },
    updateTaskStatus(taskId: string, status: TaskStatus, notes?: string): Promise<Task> {
        const idx = taskStore.findIndex((t) => t.id === taskId);
        if (idx === -1) throw new Error('Task not found');
        taskStore[idx] = { ...taskStore[idx], status, outputNotes: notes, updatedAt: new Date().toISOString() };
        return Promise.resolve(taskStore[idx]);
    },
    assignTask(taskId: string, technicianId: string): Promise<Task> {
        const idx = taskStore.findIndex((t) => t.id === taskId);
        if (idx === -1) throw new Error('Task not found');
        taskStore[idx] = {
            ...taskStore[idx],
            technicianId,
            status: 'assigned',
            updatedAt: new Date().toISOString(),
        };
        return Promise.resolve(taskStore[idx]);
    },
    unassignTask(taskId: string): Promise<void> {
        const idx = taskStore.findIndex((t) => t.id === taskId);
        if (idx === -1) throw new Error('Task not found');
        taskStore[idx] = {
            ...taskStore[idx],
            technicianId: undefined,
            technicianName: undefined,
            status: 'unassigned',
            updatedAt: new Date().toISOString(),
        };
        return Promise.resolve();
    },
    /** Reset in-memory store from fixtures (e.g. after hot reload). */
    resetStore(): void {
        taskStore = buildBaseTasks();
    },
};
