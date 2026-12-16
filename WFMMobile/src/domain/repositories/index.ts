// Repository interfaces — SOLID Dependency Inversion. Domain knows nothing about DB/API details.
import { User, AuthSession } from '../entities/User';
import { Task, TaskStatus, MediaAttachment } from '../entities/Task';

// ─── Auth Repository Interface ────────────────────────────────────────────────
export interface IAuthRepository {
    loginWithEmail(email: string, password: string): Promise<AuthSession>;
    loginWithGoogle(): Promise<AuthSession>;
    register(name: string, email: string, password: string): Promise<AuthSession>;
    logout(): Promise<void>;
    refreshSession(): Promise<AuthSession | null>;
    getStoredSession(): Promise<AuthSession | null>;
}

// ─── Task Repository Interface ─────────────────────────────────────────────────
export interface ITaskRepository {
    getMyTasks(technicianId: string): Promise<Task[]>;
    getUnassignedTasks(): Promise<Task[]>;
    getAllTasks(vendorId?: string): Promise<Task[]>;
    getTaskById(taskId: string): Promise<Task | null>;
    updateTaskStatus(taskId: string, status: TaskStatus, notes?: string): Promise<Task>;
    assignTask(taskId: string, technicianId: string): Promise<Task>;
    addAttachment(attachment: Omit<MediaAttachment, 'id'>): Promise<MediaAttachment>;
    syncPendingChanges(): Promise<{ synced: number; failed: number }>;
}

// ─── User Repository Interface ─────────────────────────────────────────────────
export interface IUserRepository {
    getAllUsers(): Promise<User[]>;
    getUsersByRole(role: string): Promise<User[]>;
    getTechniciansByVendor(vendorId: string): Promise<User[]>;
    getUserById(userId: string): Promise<User | null>;
    updateUser(userId: string, updates: Partial<User>): Promise<User>;
    createUser(user: Omit<User, 'id'>): Promise<User>;
    deleteUser(userId: string): Promise<void>;
    searchUsers(query: string): Promise<User[]>;
}
