// Inventory API — search / reserve / custody for a task (stub or UIM via backend)

import { processApiClient, isMockMode } from './apiClient';

export interface InventoryProviderInfo {
    provider: string;
    enabled: boolean;
}

export interface InventoryDevice {
    id: string;
    resourceType?: string;
    name?: string;
    partNumber?: string;
    serialNumber?: string;
    stockLocation?: string;
    resourceStatus?: string;
}

export interface AssetReservation {
    id: string;
    task_id: string;
    external_resource_id: string;
    part_number?: string;
    serial_number?: string;
    confirmed_serial_number?: string;
    collection_location?: string;
    status: string;
    custody_status?: string;
    reservation_number?: string;
}

export interface CustodyEventResult {
    event?: Record<string, unknown>;
    reservation?: AssetReservation;
    alternatives?: InventoryDevice[];
    reschedule_suggested?: boolean;
}

export const inventoryService = {
    async getProvider(): Promise<InventoryProviderInfo> {
        if (isMockMode()) {
            return { provider: 'noop', enabled: false };
        }
        try {
            const resp = await processApiClient.get('/api/v1/inventory/provider');
            return {
                provider: resp.data?.provider ?? 'noop',
                enabled: !!resp.data?.enabled,
            };
        } catch {
            return { provider: 'noop', enabled: false };
        }
    },

    async searchDevices(params: {
        q?: string;
        partNumber?: string;
        location?: string;
    }): Promise<InventoryDevice[]> {
        if (isMockMode()) {
            return [
                {
                    id: 'mock-ont-1',
                    name: 'ONT-GPON',
                    partNumber: 'ONT-3200',
                    serialNumber: 'MOCK-SN-1',
                    stockLocation: 'WAREHOUSE-CENTRAL',
                    resourceStatus: 'Available',
                },
            ];
        }
        const resp = await processApiClient.get('/api/v1/inventory/devices/search', {
            params: {
                q: params.q,
                partNumber: params.partNumber,
                location: params.location,
                availableOnly: true,
                limit: 20,
            },
        });
        return (resp.data?.devices ?? []).map((d: any) => ({
            id: d.id,
            resourceType: d.resourceType,
            name: d.name,
            partNumber: d.partNumber,
            serialNumber: d.serialNumber,
            stockLocation: d.stockLocation,
            resourceStatus: d.resourceStatus,
        }));
    },

    async listAssets(taskId: string): Promise<AssetReservation[]> {
        if (isMockMode()) return [];
        const resp = await processApiClient.get(`/task-instances/${taskId}/assets`);
        return resp.data?.assets ?? [];
    },

    async reserve(
        taskId: string,
        device: InventoryDevice,
    ): Promise<{ operational_phase?: string; reservation?: AssetReservation }> {
        if (isMockMode()) {
            return { operational_phase: 'assets_reserved' };
        }
        const resp = await processApiClient.post(`/task-instances/${taskId}/assets/reserve`, {
            external_resource_id: device.id,
            resource_type: device.resourceType ?? 'PhysicalDevice',
            part_number: device.partNumber,
            serial_number: device.serialNumber,
            collection_location: device.stockLocation,
            quantity: 1,
        });
        return resp.data;
    },

    async recordCustody(
        taskId: string,
        reservationId: string,
        body: {
            event_type: string;
            serial_number?: string;
            location?: string;
            notes?: string;
            suggest_reschedule?: boolean;
        },
    ): Promise<CustodyEventResult> {
        if (isMockMode()) {
            return { reschedule_suggested: false };
        }
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/assets/${reservationId}/custody`,
            body,
        );
        return resp.data;
    },

    async faultReplacement(taskId: string): Promise<{
        ok?: boolean;
        status?: string;
        message?: string;
        faultyDevice?: InventoryDevice;
        assignedReplacement?: InventoryDevice;
        replacements?: InventoryDevice[];
    }> {
        if (isMockMode()) {
            return { ok: true, status: 'replacements_available', replacements: [] };
        }
        const resp = await processApiClient.get(`/task-instances/${taskId}/fault-replacement`);
        return resp.data ?? {};
    },

    async reserveReplacement(taskId: string, replacementResourceId: string): Promise<Record<string, unknown>> {
        if (isMockMode()) return { ok: true, status: 'reserved' };
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/fault-replacement/reserve`,
            { replacementResourceId },
        );
        return resp.data ?? {};
    },

    async technicianConfirm(
        taskId: string,
        body: {
            oldSerialNumber?: string;
            newSerialNumber?: string;
            replacementResourceId?: string;
            notes?: string;
            confirmedBy?: string;
        },
    ): Promise<Record<string, unknown>> {
        if (isMockMode()) return { ok: true, status: 'technician_confirmed' };
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/fault-replacement/technician-confirm`,
            body,
        );
        return resp.data ?? {};
    },

    async confirmReplacement(
        taskId: string,
        body: { replacementResourceId?: string; faultCode?: string; reason?: string },
    ): Promise<Record<string, unknown>> {
        if (isMockMode()) return { ok: true, status: 'replaced' };
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/fault-replacement/confirm`,
            body,
        );
        return resp.data ?? {};
    },

    async recordDisposition(
        taskId: string,
        body: { action?: string; rmaNumber?: string; notes?: string },
    ): Promise<Record<string, unknown>> {
        if (isMockMode()) return { ok: true, status: 'disposition_recorded' };
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/fault-replacement/disposition`,
            body,
        );
        return resp.data ?? {};
    },

    async recordFaultyReturn(
        taskId: string,
        body: {
            serial_number: string;
            part_number?: string;
            location?: string;
            notes?: string;
        },
    ): Promise<CustodyEventResult> {
        if (isMockMode()) {
            return { reschedule_suggested: false };
        }
        const resp = await processApiClient.post(
            `/task-instances/${taskId}/assets/faulty-return`,
            body,
        );
        return resp.data;
    },
};
