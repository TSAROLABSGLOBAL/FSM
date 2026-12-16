"use client";

import React, { useEffect, useState } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from '@/components/ui/dialog';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { useToast } from '@/components/ui/use-toast';
import { ArrowLeft, HardDrive, Loader2, PackageSearch, RotateCcw, Search } from 'lucide-react';
import type { AssignedDevice } from './inventory-device-dialog';

export const FAULT_REASONS = [
  'No Power',
  'No Signal',
  'Hardware Failure',
  'Configuration Issue',
  'Other',
] as const;

export type FaultReason = (typeof FAULT_REASONS)[number];

export interface FaultyDevice extends AssignedDevice {
  faultReason: string;
}

interface SearchDevice {
  id: string;
  name?: string;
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
}

interface SearchFilters {
  partNumber: string;
  serialNumber: string;
  macId: string;
  assetTag: string;
  modelNumber: string;
}

const EMPTY_FILTERS: SearchFilters = {
  partNumber: '',
  serialNumber: '',
  macId: '',
  assetTag: '',
  modelNumber: '',
};

const deviceLabel = (device: { id: string; name?: string; partNumber?: string }) =>
  device.name || device.partNumber || device.id;

const mapSearchDevice = (raw: any): SearchDevice => ({
  id: raw?.id ?? '',
  name: raw?.name,
  partNumber: raw?.partNumber ?? raw?.part_number,
  serialNumber: raw?.serialNumber ?? raw?.serial_number,
  macId: raw?.macId ?? raw?.mac_id,
  assetTag: raw?.assetTag ?? raw?.asset_tag,
  modelNumber: raw?.modelNumber ?? raw?.model_number,
  manufacturer: raw?.manufacturer,
  category: raw?.category,
  equipmentType: raw?.equipmentType ?? raw?.equipment_type,
  resourceStatus: raw?.resourceStatus ?? raw?.resource_status,
  lifecycleSubState: raw?.lifecycleSubState ?? raw?.lifecycle_sub_state,
  type: raw?.['@type'] ?? raw?.type,
});

export function mapFaultyDevice(raw: any): FaultyDevice | null {
  const id = raw?.inventory_device_id ?? raw?.id ?? '';
  if (!id) return null;
  return {
    id,
    name: raw?.name || id,
    partNumber: raw?.part_number ?? raw?.partNumber ?? undefined,
    serialNumber: raw?.serial_number ?? raw?.serialNumber ?? undefined,
    macId: raw?.mac_id ?? raw?.macId ?? undefined,
    assetTag: raw?.asset_tag ?? raw?.assetTag ?? undefined,
    modelNumber: raw?.model_number ?? raw?.modelNumber ?? undefined,
    manufacturer: raw?.manufacturer ?? undefined,
    category: raw?.category ?? undefined,
    equipmentType: raw?.equipment_type ?? raw?.equipmentType ?? undefined,
    resourceStatus: 'Faulty',
    lifecycleSubState: raw?.lifecycle_sub_state ?? raw?.lifecycleSubState ?? undefined,
    type: raw?.['@type'] ?? raw?.type ?? undefined,
    faultReason: raw?.fault_reason ?? raw?.faultReason ?? '',
    notes: raw?.notes ?? undefined,
  };
}

interface Props {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  /** Inventory ids already marked faulty on this task. */
  currentDeviceIds?: string[];
  onMarked: (device: FaultyDevice) => void;
}

const FaultyDeviceDialog: React.FC<Props> = ({
  isOpen,
  onClose,
  taskId,
  currentDeviceIds = [],
  onMarked,
}) => {
  const { toast } = useToast();
  const [step, setStep] = useState<'search' | 'reason'>('search');
  const [filters, setFilters] = useState<SearchFilters>(EMPTY_FILTERS);
  const [results, setResults] = useState<SearchDevice[]>([]);
  const [total, setTotal] = useState(0);
  const [isSearching, setIsSearching] = useState(false);
  const [hasSearched, setHasSearched] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<SearchDevice | null>(null);
  const [faultReason, setFaultReason] = useState<FaultReason | ''>('');
  const [notes, setNotes] = useState('');
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    setStep('search');
    setFilters(EMPTY_FILTERS);
    setResults([]);
    setTotal(0);
    setHasSearched(false);
    setError(null);
    setSelected(null);
    setFaultReason('');
    setNotes('');
    setIsSaving(false);
  }, [isOpen]);

  const markedIds = new Set(currentDeviceIds);

  const runSearch = async () => {
    setIsSearching(true);
    setError(null);
    try {
      const params = new URLSearchParams();
      if (filters.partNumber.trim()) params.set('partNumber', filters.partNumber.trim());
      if (filters.serialNumber.trim()) params.set('serialNumber', filters.serialNumber.trim());
      if (filters.macId.trim()) params.set('macId', filters.macId.trim());
      if (filters.assetTag.trim()) params.set('assetTag', filters.assetTag.trim());
      if (filters.modelNumber.trim()) params.set('modelNumber', filters.modelNumber.trim());

      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/inventory/devices/installed/search?${params.toString()}`,
        { headers: authService.getAuthHeaders() },
      );
      if (!res.ok) {
        throw new Error(`Search failed (${res.status})`);
      }
      const data = await res.json();
      const rawItems = Array.isArray(data) ? data : data.items ?? [];
      const items: SearchDevice[] = rawItems.map(mapSearchDevice).filter((d: SearchDevice) => d.id);
      setResults(items);
      setTotal(typeof data.total === 'number' ? data.total : items.length);
      setHasSearched(true);
    } catch (e) {
      console.error('Installed device search failed', e);
      setError('Unable to reach the inventory service. Please try again.');
      setResults([]);
      setTotal(0);
      setHasSearched(true);
    } finally {
      setIsSearching(false);
    }
  };

  const handleSearch = (e: React.FormEvent) => {
    e.preventDefault();
    void runSearch();
  };

  const handleReset = () => {
    setFilters(EMPTY_FILTERS);
    setResults([]);
    setTotal(0);
    setHasSearched(false);
    setError(null);
    setSelected(null);
  };

  const notesRequired = faultReason === 'Other';
  const canDone = !!selected && !!faultReason && (!notesRequired || notes.trim().length > 0) && !isSaving;

  const handleDone = async () => {
    if (!selected || !faultReason) return;
    if (notesRequired && !notes.trim()) {
      setError('Notes are required when the fault reason is Other.');
      return;
    }
    setIsSaving(true);
    setError(null);
    try {
      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(taskId)}/faulty-devices`,
        {
          method: 'POST',
          headers: { ...authService.getAuthHeaders(), 'Content-Type': 'application/json' },
          body: JSON.stringify({
            inventory_device_id: selected.id,
            name: deviceLabel(selected),
            part_number: selected.partNumber ?? null,
            serial_number: selected.serialNumber ?? null,
            mac_id: selected.macId ?? null,
            asset_tag: selected.assetTag ?? null,
            model_number: selected.modelNumber ?? null,
            manufacturer: selected.manufacturer ?? null,
            category: selected.category ?? null,
            equipment_type: selected.equipmentType ?? null,
            resource_status: 'Faulty',
            lifecycle_sub_state: selected.lifecycleSubState ?? 'ASSIGNED',
            '@type': selected.type ?? null,
            fault_reason: faultReason,
            notes: notes.trim() || null,
          }),
        },
      );
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        const detail = typeof body?.detail === 'string' ? body.detail : 'Failed to mark the device as faulty.';
        throw new Error(detail);
      }
      const saved = mapFaultyDevice(await res.json());
      const device = saved ?? {
        id: selected.id,
        name: deviceLabel(selected),
        partNumber: selected.partNumber,
        serialNumber: selected.serialNumber,
        macId: selected.macId,
        assetTag: selected.assetTag,
        modelNumber: selected.modelNumber,
        manufacturer: selected.manufacturer,
        category: selected.category,
        equipmentType: selected.equipmentType,
        resourceStatus: 'Faulty',
        lifecycleSubState: selected.lifecycleSubState,
        type: selected.type,
        faultReason,
        notes: notes.trim() || undefined,
      };
      toast({
        title: 'Device marked faulty',
        description: `${device.name} is now listed under Faulty Device(s).`,
      });
      onMarked(device);
      onClose();
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Failed to mark the device as faulty.';
      setError(message);
      toast({ title: 'Error', description: message, variant: 'destructive' });
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && !isSaving && onClose()}>
      <DialogContent
        overlayClassName="z-[130]"
        className="z-[140] max-w-3xl max-h-[90vh] overflow-hidden flex flex-col"
        aria-describedby={undefined}
        onOpenAutoFocus={(e) => e.preventDefault()}
        onPointerDownOutside={(e) => e.stopPropagation()}
        onInteractOutside={(e) => e.stopPropagation()}
      >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            {step === 'reason' && (
              <Button
                type="button"
                variant="ghost"
                size="sm"
                className="h-8 px-2 -ml-2"
                onClick={() => {
                  setError(null);
                  setStep('search');
                }}
                disabled={isSaving}
              >
                <ArrowLeft className="h-4 w-4 mr-1" />
                Back
              </Button>
            )}
            <HardDrive className="h-5 w-5 text-red-500" />
            {step === 'search' ? 'Mark Device(s) Faulty' : 'Fault Reason'}
          </DialogTitle>
          <DialogDescription>
            {step === 'search'
              ? 'Search installed devices that are assigned, select one, then mark it faulty.'
              : `Why is ${selected ? deviceLabel(selected) : 'this device'} faulty?`}
          </DialogDescription>
        </DialogHeader>

        {step === 'search' ? (
          <>
            <form onSubmit={handleSearch} className="rounded-lg border bg-muted/30 p-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                <div className="space-y-1">
                  <Label htmlFor="faulty-partNumber" className="text-xs">Part Number</Label>
                  <Input
                    id="faulty-partNumber"
                    placeholder="e.g. ONT-3200"
                    value={filters.partNumber}
                    onChange={(e) => setFilters((f) => ({ ...f, partNumber: e.target.value }))}
                  />
                </div>
                <div className="space-y-1">
                  <Label htmlFor="faulty-serialNumber" className="text-xs">Serial Number</Label>
                  <Input
                    id="faulty-serialNumber"
                    placeholder="e.g. SN123456"
                    value={filters.serialNumber}
                    onChange={(e) => setFilters((f) => ({ ...f, serialNumber: e.target.value }))}
                  />
                </div>
                <div className="space-y-1">
                  <Label htmlFor="faulty-macId" className="text-xs">MAC Id</Label>
                  <Input
                    id="faulty-macId"
                    placeholder="e.g. 00:11:22:33:44:55"
                    value={filters.macId}
                    onChange={(e) => setFilters((f) => ({ ...f, macId: e.target.value }))}
                  />
                </div>
                <div className="space-y-1">
                  <Label htmlFor="faulty-assetTag" className="text-xs">Asset Tag</Label>
                  <Input
                    id="faulty-assetTag"
                    placeholder="e.g. AST-10021"
                    value={filters.assetTag}
                    onChange={(e) => setFilters((f) => ({ ...f, assetTag: e.target.value }))}
                  />
                </div>
                <div className="space-y-1">
                  <Label htmlFor="faulty-modelNumber" className="text-xs">Model Number</Label>
                  <Input
                    id="faulty-modelNumber"
                    placeholder="e.g. DJE-2425G"
                    value={filters.modelNumber}
                    onChange={(e) => setFilters((f) => ({ ...f, modelNumber: e.target.value }))}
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
                  Installed devices in <span className="font-medium">ASSIGNED</span> state.
                </span>
              </div>
            </form>

            <div className="flex-1 overflow-y-auto mt-2 pr-1">
              {isSearching && (
                <div className="flex flex-col items-center justify-center py-12 text-muted-foreground">
                  <Loader2 className="h-6 w-6 animate-spin mb-2" />
                  Searching installed inventory…
                </div>
              )}
              {!isSearching && error && (
                <div className="text-center text-red-600 py-12">{error}</div>
              )}
              {!isSearching && !error && !hasSearched && (
                <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
                  <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
                  <p className="text-sm">Enter one or more filters and press <span className="font-medium">Search</span>.</p>
                  <p className="text-xs mt-1">Leave all fields blank to browse installed assigned devices.</p>
                </div>
              )}
              {!isSearching && !error && hasSearched && results.length === 0 && (
                <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
                  <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
                  <p className="text-sm">No installed assigned devices match your search.</p>
                </div>
              )}
              {!isSearching && !error && results.length > 0 && (
                <>
                  <div className="text-xs text-muted-foreground mb-2 px-1">
                    Showing {results.length}{total > results.length ? ` of ${total}` : ''} device{results.length === 1 ? '' : 's'}
                  </div>
                  <div className="space-y-2" role="radiogroup" aria-label="Installed devices">
                    {results.map((device) => {
                      const already = markedIds.has(device.id);
                      const isSelected = selected?.id === device.id;
                      return (
                        <label
                          key={device.id}
                          className={`flex items-center gap-3 rounded-lg border p-3 transition-colors ${
                            already
                              ? 'border-red-200 bg-red-50 cursor-default'
                              : isSelected
                                ? 'border-red-300 bg-red-50/70 cursor-pointer'
                                : 'hover:bg-gray-50 cursor-pointer'
                          }`}
                        >
                          <input
                            type="radio"
                            name="faulty-device"
                            className="h-4 w-4 accent-red-600"
                            checked={isSelected}
                            disabled={already}
                            onChange={() => setSelected(device)}
                          />
                          <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-slate-100">
                            <HardDrive className="h-5 w-5 text-slate-500" />
                          </div>
                          <div className="min-w-0 flex-1">
                            <div className="flex items-center gap-2">
                              <span className="font-medium text-sm truncate">{deviceLabel(device)}</span>
                              <Badge variant="outline" className="text-[10px] py-0 bg-green-50 text-green-700 border-green-200">
                                {device.resourceStatus || 'Installed'}
                              </Badge>
                            </div>
                            <div className="mt-0.5 flex flex-wrap gap-x-4 gap-y-0.5 text-xs text-muted-foreground">
                              {device.partNumber && <span>Part: <span className="font-medium text-foreground/80">{device.partNumber}</span></span>}
                              {device.serialNumber && <span>Serial: <span className="font-medium text-foreground/80">{device.serialNumber}</span></span>}
                              {device.macId && <span>MAC: <span className="font-medium text-foreground/80">{device.macId}</span></span>}
                              {device.assetTag && <span>Asset: <span className="font-medium text-foreground/80">{device.assetTag}</span></span>}
                              {device.modelNumber && <span>Model: <span className="font-medium text-foreground/80">{device.modelNumber}</span></span>}
                            </div>
                          </div>
                          {already && (
                            <Badge className="flex-shrink-0 bg-red-600 hover:bg-red-600">Marked faulty</Badge>
                          )}
                        </label>
                      );
                    })}
                  </div>
                </>
              )}
            </div>

            <div className="flex items-center gap-2 border-t pt-3">
              <span className="text-xs text-muted-foreground">
                {selected ? `${deviceLabel(selected)} selected` : 'Select one device.'}
              </span>
              <div className="ml-auto flex items-center gap-2">
                <Button type="button" variant="ghost" onClick={onClose}>Cancel</Button>
                <Button
                  type="button"
                  className="bg-red-600 hover:bg-red-700 text-white"
                  disabled={!selected}
                  onClick={() => {
                    setError(null);
                    setFaultReason('');
                    setNotes('');
                    setStep('reason');
                  }}
                >
                  Mark as Faulty
                </Button>
              </div>
            </div>
          </>
        ) : (
          <>
            <div className="flex-1 overflow-y-auto space-y-4 pr-1">
              {selected && (
                <div className="rounded-lg border bg-red-50 border-red-200 p-3 text-sm">
                  <div className="font-medium">{deviceLabel(selected)}</div>
                  <div className="text-xs text-muted-foreground mt-1">
                    {[selected.partNumber && `Part ${selected.partNumber}`, selected.serialNumber && `SN ${selected.serialNumber}`, selected.id]
                      .filter(Boolean)
                      .join(' · ')}
                  </div>
                </div>
              )}
              <div className="space-y-2">
                <Label className="text-sm">
                  Fault Reason<span className="text-red-600">*</span>
                </Label>
                <RadioGroup
                  value={faultReason}
                  onValueChange={(value) => setFaultReason(value as FaultReason)}
                  className="gap-2"
                >
                  {FAULT_REASONS.map((reason) => (
                    <label
                      key={reason}
                      className="flex items-center gap-3 rounded-lg border px-3 py-2 cursor-pointer hover:bg-gray-50"
                    >
                      <RadioGroupItem value={reason} id={`fault-reason-${reason}`} />
                      <span className="text-sm">
                        {reason === 'Other' ? 'Other (specify in notes)' : reason}
                      </span>
                    </label>
                  ))}
                </RadioGroup>
              </div>
              <div className="space-y-1">
                <Label htmlFor="fault-notes" className="text-sm">
                  Notes{notesRequired ? <span className="text-red-600">*</span> : <span className="text-muted-foreground font-normal"> (optional)</span>}
                </Label>
                <Textarea
                  id="fault-notes"
                  rows={4}
                  placeholder={notesRequired ? 'Describe the fault…' : 'Additional notes…'}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  maxLength={1024}
                />
              </div>
              {error && <p className="text-sm text-red-600">{error}</p>}
            </div>
            <div className="flex items-center gap-2 border-t pt-3">
              <Button
                type="button"
                variant="ghost"
                onClick={() => {
                  setError(null);
                  setStep('search');
                }}
                disabled={isSaving}
              >
                <ArrowLeft className="h-4 w-4 mr-1" />
                Back
              </Button>
              <div className="ml-auto">
                <Button
                  type="button"
                  className="bg-red-600 hover:bg-red-700 text-white"
                  disabled={!canDone}
                  onClick={() => void handleDone()}
                >
                  {isSaving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
                  Done
                </Button>
              </div>
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
};

export default FaultyDeviceDialog;
