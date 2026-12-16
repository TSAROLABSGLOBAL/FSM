"use client";

import React, { useEffect, useMemo, useState } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from '@/components/ui/dialog';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Checkbox } from '@/components/ui/checkbox';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { useToast } from '@/components/ui/use-toast';
import { Search, Loader2, HardDrive, PackageSearch, RotateCcw, CheckCircle2, X } from 'lucide-react';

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
  /** Warehouse / van stock location from UIM resourceCharacteristic.stockLocation. */
  stockLocation?: string;
  '@type'?: string;
}

/** A device assigned to a task, carrying the full attribute snapshot stored server-side. */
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
  macId?: string;
  assetTag?: string;
  lifecycleSubState?: string;
  faultReason?: string;
  notes?: string;
  latitude?: number;
  longitude?: number;
  postalCode?: string;
  countryCode?: string;
  /** UIM place snapshot captured at assign time. */
  place?: Record<string, unknown>;
}

interface Props {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  /** Devices already assigned to the task. Used to pre-mark results and to merge on assign. */
  currentDevices?: AssignedDevice[];
  /** Pre-populates the City filter with the task's location city. */
  defaultCity?: string;
  onAssigned: (devices: AssignedDevice[]) => void;
}

interface SearchFilters {
  city: string;
  partNumber: string;
  modelNumber: string;
  serialNumber: string;
}

const EMPTY_FILTERS: SearchFilters = { city: '', partNumber: '', modelNumber: '', serialNumber: '' };

const deviceLabel = (device: InventoryDevice): string =>
  device.name || device.partNumber || device.id;

/** Pull stockLocation from a top-level field or resourceCharacteristic list. */
const extractStockLocation = (raw: any): string | undefined => {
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
};

const mapSearchDevice = (raw: any): InventoryDevice => ({
  id: raw?.id ?? '',
  name: raw?.name,
  partNumber: raw?.partNumber ?? raw?.part_number,
  modelNumber: raw?.modelNumber ?? raw?.model_number,
  serialNumber: raw?.serialNumber ?? raw?.serial_number,
  manufacturer: raw?.manufacturer,
  category: raw?.category,
  equipmentType: raw?.equipmentType ?? raw?.equipment_type,
  resourceStatus: raw?.resourceStatus ?? raw?.resource_status,
  stockLocation: extractStockLocation(raw),
  '@type': raw?.['@type'] ?? raw?.type,
});

/** Map a picked inventory device to the assign request payload (snake_case backend keys). */
const toDevicePayload = (device: InventoryDevice) => ({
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
});

const InventoryDeviceDialog: React.FC<Props> = ({
  isOpen,
  onClose,
  taskId,
  currentDevices = [],
  defaultCity,
  onAssigned,
}) => {
  const { toast } = useToast();
  const initialFilters = useMemo<SearchFilters>(
    () => ({ ...EMPTY_FILTERS, city: defaultCity?.trim() ?? '' }),
    [defaultCity],
  );
  const [filters, setFilters] = useState<SearchFilters>(initialFilters);
  const [results, setResults] = useState<InventoryDevice[]>([]);
  const [total, setTotal] = useState(0);
  const [isSearching, setIsSearching] = useState(false);
  const [hasSearched, setHasSearched] = useState(false);
  const [isAssigning, setIsAssigning] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Devices the user has picked in this session, keyed by id.
  const [selected, setSelected] = useState<Record<string, InventoryDevice>>({});

  // Reset state whenever the dialog is (re)opened.
  useEffect(() => {
    if (isOpen) {
      setFilters(initialFilters);
      setResults([]);
      setTotal(0);
      setHasSearched(false);
      setError(null);
      setIsAssigning(false);
      setSelected({});
    }
  }, [isOpen, initialFilters]);

  const currentIds = useMemo(
    () => new Set(currentDevices.map((d) => d.id)),
    [currentDevices],
  );

  const selectedList = useMemo(() => Object.values(selected), [selected]);

  const runSearch = async () => {
    setIsSearching(true);
    setError(null);
    try {
      const params = new URLSearchParams();
      if (filters.city.trim()) params.set('city', filters.city.trim());
      if (filters.partNumber.trim()) params.set('partNumber', filters.partNumber.trim());
      if (filters.modelNumber.trim()) params.set('modelNumber', filters.modelNumber.trim());
      if (filters.serialNumber.trim()) params.set('serialNumber', filters.serialNumber.trim());
      params.set('limit', '50');

      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/inventory/devices/search?${params.toString()}`,
        { headers: authService.getAuthHeaders() },
      );
      if (!res.ok) {
        throw new Error(`Search failed (${res.status})`);
      }
      const data = await res.json();
      const rawItems = Array.isArray(data) ? data : data.items ?? [];
      const items: InventoryDevice[] = rawItems.map(mapSearchDevice);
      setResults(items);
      setTotal(typeof data.total === 'number' ? data.total : items.length);
      setHasSearched(true);
    } catch (e) {
      console.error('Device search failed', e);
      setError('Unable to reach the inventory service. Please try again.');
      setResults([]);
      setTotal(0);
      setHasSearched(true);
    } finally {
      setIsSearching(false);
    }
  };

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    runSearch();
  };

  const handleReset = () => {
    setFilters(initialFilters);
    setResults([]);
    setTotal(0);
    setHasSearched(false);
    setError(null);
  };

  const toggleSelect = (device: InventoryDevice) => {
    setSelected((prev) => {
      const next = { ...prev };
      if (next[device.id]) {
        delete next[device.id];
      } else {
        next[device.id] = device;
      }
      return next;
    });
  };

  const removeSelected = (id: string) => {
    setSelected((prev) => {
      const next = { ...prev };
      delete next[id];
      return next;
    });
  };

  const handleAssign = async () => {
    if (selectedList.length === 0) return;
    setIsAssigning(true);

    try {
      const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/devices`, {
        method: 'POST',
        headers: { ...authService.getAuthHeaders(), 'Content-Type': 'application/json' },
        body: JSON.stringify({ devices: selectedList.map(toDevicePayload) }),
      });
      if (!res.ok) {
        throw new Error(`Assign failed (${res.status})`);
      }
      const body = await res.json().catch(() => null);
      const assignedFromServer: AssignedDevice[] = Array.isArray(body?.devices)
        ? body.devices.map((d: any) => {
            const id = d?.inventory_device_id ?? d?.id ?? '';
            const latitude = d?.latitude != null ? Number(d.latitude) : undefined;
            const longitude = d?.longitude != null ? Number(d.longitude) : undefined;
            return {
              id,
              name: d?.name || id,
              partNumber: d?.part_number ?? undefined,
              serialNumber: d?.serial_number ?? undefined,
              manufacturer: d?.manufacturer ?? undefined,
              modelNumber: d?.model_number ?? undefined,
              category: d?.category ?? undefined,
              equipmentType: d?.equipment_type ?? undefined,
              resourceStatus: d?.resource_status ?? 'Reserved',
              type: d?.['@type'] ?? undefined,
              latitude: Number.isFinite(latitude) ? latitude : undefined,
              longitude: Number.isFinite(longitude) ? longitude : undefined,
              postalCode: d?.postal_code ?? d?.postalCode ?? undefined,
              countryCode: d?.country_code ?? d?.countryCode ?? undefined,
              place: d?.place && typeof d.place === 'object' ? d.place : undefined,
            } as AssignedDevice;
          })
        : selectedList.map((d) => ({
            id: d.id,
            name: deviceLabel(d),
            partNumber: d.partNumber,
            serialNumber: d.serialNumber,
            manufacturer: d.manufacturer,
            modelNumber: d.modelNumber,
            category: d.category,
            equipmentType: d.equipmentType,
            resourceStatus: 'Reserved',
            type: d['@type'],
          }));
      const count = assignedFromServer.length;
      toast({
        title: count === 1 ? 'Device assigned' : 'Devices assigned',
        description: `${count} device${count === 1 ? '' : 's'} assigned to this task.`,
      });
      onAssigned(assignedFromServer);
      onClose();
    } catch (e) {
      console.error('Device assign failed', e);
      toast({ title: 'Error', description: 'Failed to assign devices to task.', variant: 'destructive' });
    } finally {
      setIsAssigning(false);
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        // Must stack above TaskDetailsModal (overlay z-[110] / content z-[120]).
        overlayClassName="z-[130]"
        className="z-[140] max-w-3xl max-h-[90vh] overflow-hidden flex flex-col"
        aria-describedby={undefined}
        onOpenAutoFocus={(e) => {
          // Keep focus in this dialog without letting the parent Dialog treat it as an outside focus.
          e.preventDefault();
          const city = document.getElementById('city') as HTMLInputElement | null;
          city?.focus();
        }}
        onPointerDownOutside={(e) => e.stopPropagation()}
        onInteractOutside={(e) => e.stopPropagation()}
      >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <HardDrive className="h-5 w-5 text-orange-500" />
            Assign Inventory Devices
          </DialogTitle>
          <DialogDescription>
            Search available inventory by city, part number, model number or serial number, then select one or more devices to assign to this task.
          </DialogDescription>
        </DialogHeader>

        {/* Search pane */}
        <form onSubmit={handleSubmit} className="rounded-lg border bg-muted/30 p-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <div className="space-y-1">
              <Label htmlFor="city" className="text-xs">City</Label>
              <Input
                id="city"
                placeholder="e.g. Chicago"
                value={filters.city}
                onChange={(e) => setFilters((f) => ({ ...f, city: e.target.value }))}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="partNumber" className="text-xs">Part Number</Label>
              <Input
                id="partNumber"
                placeholder="e.g. ONT-3200"
                value={filters.partNumber}
                onChange={(e) => setFilters((f) => ({ ...f, partNumber: e.target.value }))}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="modelNumber" className="text-xs">Model Number</Label>
              <Input
                id="modelNumber"
                placeholder="e.g. G-010G-A"
                value={filters.modelNumber}
                onChange={(e) => setFilters((f) => ({ ...f, modelNumber: e.target.value }))}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="serialNumber" className="text-xs">Serial Number</Label>
              <Input
                id="serialNumber"
                placeholder="e.g. SN123456"
                value={filters.serialNumber}
                onChange={(e) => setFilters((f) => ({ ...f, serialNumber: e.target.value }))}
              />
            </div>
          </div>
          <div className="flex items-center gap-2 mt-3">
            <Button type="submit" disabled={isSearching} className="bg-orange-500 hover:bg-orange-600 text-white">
              {isSearching ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : <Search className="h-4 w-4 mr-2" />}
              Search
            </Button>
            <Button type="button" variant="ghost" onClick={handleReset} disabled={isSearching}>
              <RotateCcw className="h-4 w-4 mr-2" />
              Reset
            </Button>
            <span className="ml-auto text-xs text-muted-foreground">
              Only devices with status <span className="font-medium text-green-600">Available</span> are shown.
            </span>
          </div>
        </form>

        {/* Selected devices summary */}
        {selectedList.length > 0 && (
          <div className="mt-2 rounded-lg border border-orange-200 bg-orange-50 p-3">
            <div className="text-xs font-medium text-orange-700 mb-2">
              Selected {selectedList.length} device{selectedList.length === 1 ? '' : 's'}
            </div>
            <div className="flex flex-wrap gap-2">
              {selectedList.map((device) => (
                <Badge
                  key={device.id}
                  variant="outline"
                  className="gap-1 bg-white border-orange-200 py-1 pl-2 pr-1"
                >
                  <HardDrive className="h-3 w-3 text-orange-500" />
                  <span className="max-w-[160px] truncate">{deviceLabel(device)}</span>
                  <button
                    type="button"
                    onClick={() => removeSelected(device.id)}
                    className="ml-0.5 rounded-full p-0.5 hover:bg-orange-100"
                    aria-label={`Remove ${deviceLabel(device)}`}
                  >
                    <X className="h-3 w-3" />
                  </button>
                </Badge>
              ))}
            </div>
          </div>
        )}

        {/* Results */}
        <div className="flex-1 overflow-y-auto mt-2 pr-1">
          {isSearching && (
            <div className="flex flex-col items-center justify-center py-12 text-muted-foreground">
              <Loader2 className="h-6 w-6 animate-spin mb-2" />
              Searching available inventory…
            </div>
          )}

          {!isSearching && error && (
            <div className="text-center text-red-600 py-12">{error}</div>
          )}

          {!isSearching && !error && !hasSearched && (
            <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
              <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
              <p className="text-sm">Enter one or more filters above and press <span className="font-medium">Search</span>.</p>
              <p className="text-xs mt-1">Leave all fields blank to browse all available devices.</p>
            </div>
          )}

          {!isSearching && !error && hasSearched && results.length === 0 && (
            <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
              <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
              <p className="text-sm">No available devices match your search.</p>
              <p className="text-xs mt-1">Try broadening or clearing the filters.</p>
            </div>
          )}

          {!isSearching && !error && results.length > 0 && (
            <>
              <div className="text-xs text-muted-foreground mb-2 px-1">
                Showing {results.length}{total > results.length ? ` of ${total}` : ''} available device{results.length === 1 ? '' : 's'}
              </div>
              <div className="space-y-2">
                {results.map((device) => {
                  const isCurrent = currentIds.has(device.id);
                  const isSelected = !!selected[device.id];
                  return (
                    <label
                      key={device.id}
                      className={`flex items-center gap-3 rounded-lg border p-3 transition-colors ${
                        isCurrent
                          ? 'border-orange-300 bg-orange-50 cursor-default'
                          : isSelected
                            ? 'border-orange-300 bg-orange-50/60 cursor-pointer'
                            : 'hover:bg-gray-50 cursor-pointer'
                      }`}
                    >
                      <Checkbox
                        checked={isCurrent || isSelected}
                        disabled={isCurrent || isAssigning}
                        onCheckedChange={() => !isCurrent && toggleSelect(device)}
                        className="flex-shrink-0"
                      />
                      <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-slate-100">
                        <HardDrive className="h-5 w-5 text-slate-500" />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex items-center gap-2">
                          <span className="font-medium text-sm truncate">{deviceLabel(device)}</span>
                          {device['@type'] && (
                            <Badge variant="outline" className="text-[10px] py-0">{device['@type']}</Badge>
                          )}
                          <Badge variant="outline" className="text-[10px] py-0 bg-green-50 text-green-700 border-green-200">
                            {device.resourceStatus || 'Available'}
                          </Badge>
                        </div>
                        <div className="mt-0.5 flex flex-wrap gap-x-4 gap-y-0.5 text-xs text-muted-foreground">
                          {device.partNumber && <span>Part: <span className="font-medium text-foreground/80">{device.partNumber}</span></span>}
                          {device.modelNumber && <span>Model: <span className="font-medium text-foreground/80">{device.modelNumber}</span></span>}
                          {device.serialNumber && <span>Serial: <span className="font-medium text-foreground/80">{device.serialNumber}</span></span>}
                          {device.stockLocation && <span>Stock Location: <span className="font-medium text-foreground/80">{device.stockLocation}</span></span>}
                          {device.manufacturer && <span>{device.manufacturer}</span>}
                        </div>
                      </div>
                      {isCurrent && (
                        <Badge className="flex-shrink-0 gap-1 bg-orange-500 hover:bg-orange-500">
                          <CheckCircle2 className="h-3 w-3" /> Assigned
                        </Badge>
                      )}
                    </label>
                  );
                })}
              </div>
            </>
          )}
        </div>

        {/* Footer actions */}
        <div className="flex items-center gap-2 border-t pt-3">
          <span className="text-xs text-muted-foreground">
            {selectedList.length > 0
              ? `${selectedList.length} device${selectedList.length === 1 ? '' : 's'} ready to assign`
              : 'Select one or more devices to assign.'}
          </span>
          <div className="ml-auto flex items-center gap-2">
            <Button type="button" variant="ghost" onClick={onClose} disabled={isAssigning}>
              Cancel
            </Button>
            <Button
              type="button"
              className="bg-orange-500 hover:bg-orange-600 text-white"
              disabled={selectedList.length === 0 || isAssigning}
              onClick={handleAssign}
            >
              {isAssigning ? (
                <Loader2 className="h-4 w-4 mr-2 animate-spin" />
              ) : (
                <CheckCircle2 className="h-4 w-4 mr-2" />
              )}
              Assign{selectedList.length > 0 ? ` ${selectedList.length}` : ''} Device{selectedList.length === 1 ? '' : 's'}
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
};

export default InventoryDeviceDialog;
