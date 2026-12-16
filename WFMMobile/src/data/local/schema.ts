// Local persistence schema definitions
// Phase 1: using AsyncStorage (Expo-managed workflow compatible).
// Phase 2 (production): swap these with WatermelonDB table schemas
//   after ejecting to bare React Native workflow with native module linking.

export type ColumnType = 'string' | 'number' | 'boolean';

export interface ColumnSchema {
    name: string;
    type: ColumnType;
    isOptional?: boolean;
    isIndexed?: boolean;
}

export interface TableSchema {
    name: string;
    columns: ColumnSchema[];
}

export interface AppSchema {
    version: number;
    tables: TableSchema[];
}

// This schema mirrors what WatermelonDB will use in Phase 2.
// AsyncStorage keys follow the same naming convention.
const schema: AppSchema = {
    version: 1,
    tables: [
        {
            name: 'tasks',
            columns: [
                { name: 'task_id', type: 'string', isIndexed: true },
                { name: 'title', type: 'string' },
                { name: 'description', type: 'string', isOptional: true },
                { name: 'status', type: 'string' },
                { name: 'priority', type: 'string' },
                { name: 'address', type: 'string', isOptional: true },
                { name: 'latitude', type: 'number', isOptional: true },
                { name: 'longitude', type: 'number', isOptional: true },
                { name: 'vendor_id', type: 'string', isIndexed: true },
                { name: 'technician_id', type: 'string', isIndexed: true },
                { name: 'created_at', type: 'number' },
                { name: 'updated_at', type: 'number' },
            ],
        },
        {
            name: 'technicians',
            columns: [
                { name: 'user_id', type: 'string', isIndexed: true },
                { name: 'name', type: 'string' },
                { name: 'email', type: 'string' },
                { name: 'role', type: 'string' },
                { name: 'vendor_id', type: 'string', isIndexed: true },
                { name: 'skills', type: 'string', isOptional: true },
                { name: 'status', type: 'string' },
            ],
        },
        {
            name: 'media_attachments',
            columns: [
                { name: 'attachment_id', type: 'string', isIndexed: true },
                { name: 'task_id', type: 'string', isIndexed: true },
                { name: 'local_uri', type: 'string' },
                { name: 'type', type: 'string' },
                { name: 'sync_status', type: 'string' },
                { name: 'remote_url', type: 'string', isOptional: true },
            ],
        },
    ],
};

export default schema;
