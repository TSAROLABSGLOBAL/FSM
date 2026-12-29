// Domain Entity: Task — the core work unit a technician interacts with

export type TaskStatus =
    | 'unassigned'
    | 'assigned'
    | 'accepted'
    | 'rejected'
    | 'scheduled'
    | 'traveling'
    | 'arrived'
    | 'in_progress'
    | 'on_hold'
    | 'completed';

export type TaskPriority = 'low' | 'medium' | 'high' | 'urgent';

export interface TaskLocation {
    latitude: number;
    longitude: number;
    address?: string;
    city?: string;
}

export interface MediaAttachment {
    id: string;
    taskId: string;
    localUri: string;                          // always available (offline)
    type: 'image' | 'video' | 'audio' | 'document';
    syncStatus: 'pending' | 'uploaded' | 'failed';
    remoteUrl?: string;
    filename: string;
    sizeBytes?: number;
    createdAt: string;
}

export interface Task {
    id: string;
    title: string;
    description?: string;
    status: TaskStatus;
    /** Additive FSM lifecycle phase from the API; unknown values may be ignored. */
    operationalPhase?: string;
    priority: TaskPriority;
    technicianId?: string;
    technicianName?: string;
    orderId?: string;
    /** Human-readable work order id, for example WFM-FIBR-2025-0008. */
    externalOrderId?: string;
    /** BPMN user-task id, for example repair_equipment. */
    taskDefinitionId?: string;
    /** Optional Task Details pane keys configured for the task definition, e.g. inventory-device. */
    detailPanes?: string[];
    vendorId?: string;
    location?: TaskLocation;
    scheduledStart?: string;           // ISO string
    scheduledEnd?: string;
    estimatedDurationMinutes?: number;
    requiredSkills?: string[];
    attachments?: MediaAttachment[];
    outputNotes?: string;
    createdAt: string;
    updatedAt: string;
}
