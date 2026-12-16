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
import { Search, Loader2, Package, PackageSearch, RotateCcw, CheckCircle2, X, Undo2 } from 'lucide-react';

/** An available material returned by the inventory material search. */
export interface InventoryMaterial {
  materialId: string;
  materialName: string;
  packSize?: string;
  /** Available stock. */
  quantity: number;
  manufacturer?: string;
  specifications?: string;
  /** Inventory place id holding the stock. */
  stockLocation?: string;
}

/** A material reserved for a task (task_materials snapshot). */
export interface TaskMaterial {
  materialId: string;
  materialName: string;
  packSize?: string;
  manufacturer?: string;
  specifications?: string;
  reservedQuantity: number;
  confirmedQuantity: number;
  availableQuantity?: number;
  /** RESERVED, CONFIRMED or PARTIALLY_CONFIRMED. */
  status: string;
  reservationNumber?: string;
  updatedAt?: string;
}

export function mapTaskMaterial(raw: any): TaskMaterial | null {
  const materialId = raw?.material_id ?? raw?.materialId;
  if (!materialId) return null;
  return {
    materialId,
    materialName: raw?.material_name ?? raw?.materialName ?? materialId,
    packSize: raw?.pack_size ?? raw?.packSize ?? undefined,
    manufacturer: raw?.manufacturer ?? undefined,
    specifications: raw?.specifications ?? undefined,
    reservedQuantity: Number(raw?.reserved_quantity ?? raw?.reservedQuantity ?? 0),
    confirmedQuantity: Number(raw?.confirmed_quantity ?? raw?.confirmedQuantity ?? 0),
    availableQuantity:
      raw?.available_quantity != null || raw?.availableQuantity != null
        ? Number(raw?.available_quantity ?? raw?.availableQuantity)
        : undefined,
    status: raw?.status ?? 'RESERVED',
    reservationNumber: raw?.reservation_number ?? raw?.reservationNumber ?? undefined,
    updatedAt: raw?.updated_at ?? raw?.updatedAt ?? undefined,
  };
}

export function parseTaskMaterials(data: any): TaskMaterial[] {
  return Array.isArray(data)
    ? data.map(mapTaskMaterial).filter((m): m is TaskMaterial => m !== null)
    : [];
}

export const materialStatusLabel = (status: string) =>
  status === 'PARTIALLY_CONFIRMED' ? 'Partially Confirmed' : status === 'CONFIRMED' ? 'Confirmed' : 'Reserved';

export const materialStatusClass = (status: string) =>
  status === 'CONFIRMED'
    ? 'bg-green-50 text-green-700 border-green-200'
    : status === 'PARTIALLY_CONFIRMED'
      ? 'bg-blue-50 text-blue-700 border-blue-200'
      : 'bg-amber-50 text-amber-700 border-amber-200';

/** Reads a Problem Details {@code detail} from a failed response. */
export async function problemMessage(res: Response, fallback: string): Promise<string> {
  const body = await res.json().catch(() => null);
  return typeof body?.detail === 'string' && body.detail.trim() ? body.detail : fallback;
}

export async function callTaskMaterials(
  taskId: string,
  path: '' | '/unreserve' | '/confirm' | '/release',
  method: 'POST' | 'DELETE',
  body?: unknown,
  fallbackError = 'Material operation failed.',
): Promise<TaskMaterial[]> {
  const res = await fetch(
    `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(taskId)}/materials${path}`,
    {
      method,
      headers: body
        ? { ...authService.getAuthHeaders(), 'Content-Type': 'application/json' }
        : authService.getAuthHeaders(),
      body: body ? JSON.stringify(body) : undefined,
    },
  );
  if (!res.ok) throw new Error(await problemMessage(res, fallbackError));
  return parseTaskMaterials(await res.json().catch(() => []));
}

const mapSearchMaterial = (raw: any): InventoryMaterial => ({
  materialId: raw?.materialId ?? raw?.material_id ?? '',
  materialName: raw?.materialName ?? raw?.material_name ?? '',
  packSize: raw?.packSize ?? raw?.pack_size ?? undefined,
  quantity: Number(raw?.quantity ?? 0),
  manufacturer: raw?.manufacturer ?? undefined,
  specifications: raw?.specifications ?? undefined,
  stockLocation: raw?.stockLocation ?? raw?.stock_location ?? undefined,
});

interface ReserveProps {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  /** Materials already reserved for the task, shown as a hint on matching results. */
  currentMaterials?: TaskMaterial[];
  onReserved: (materials: TaskMaterial[]) => void;
  /** Pre-populates the City filter with the task's location city. */
  defaultCity?: string;
}

interface SearchFilters {
  materialId: string;
  materialName: string;
  city: string;
}

const EMPTY_FILTERS: SearchFilters = { materialId: '', materialName: '', city: '' };

const MaterialReserveDialog: React.FC<ReserveProps> = ({
  isOpen,
  onClose,
  taskId,
  currentMaterials = [],
  onReserved,
  defaultCity,
}) => {
  const { toast } = useToast();
  const initialFilters = useMemo<SearchFilters>(
    () => ({ ...EMPTY_FILTERS, city: defaultCity?.trim() ?? '' }),
    [defaultCity],
  );
  const [filters, setFilters] = useState<SearchFilters>(initialFilters);
  const [results, setResults] = useState<InventoryMaterial[]>([]);
  const [isSearching, setIsSearching] = useState(false);
  const [hasSearched, setHasSearched] = useState(false);
  const [isReserving, setIsReserving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // Picked materials keyed by id, with the quantity text the user typed.
  const [selected, setSelected] = useState<Record<string, { material: InventoryMaterial; quantity: string }>>({});

  useEffect(() => {
    if (isOpen) {
      setFilters(initialFilters);
      setResults([]);
      setHasSearched(false);
      setError(null);
      setIsReserving(false);
      setSelected({});
    }
  }, [isOpen, initialFilters]);

  const reservedById = useMemo(() => {
    const map = new Map<string, TaskMaterial>();
    for (const m of currentMaterials) map.set(m.materialId.toLowerCase(), m);
    return map;
  }, [currentMaterials]);

  const selectedList = useMemo(() => Object.values(selected), [selected]);

  const quantityError = (entry: { material: InventoryMaterial; quantity: string }): string | null => {
    const value = Number(entry.quantity);
    if (!entry.quantity.trim() || !Number.isInteger(value) || value <= 0) return 'Enter a whole number above 0';
    if (value > entry.material.quantity) return `Only ${entry.material.quantity} available`;
    return null;
  };

  const canReserve =
    selectedList.length > 0 && selectedList.every((entry) => quantityError(entry) === null) && !isReserving;

  const runSearch = async () => {
    setIsSearching(true);
    setError(null);
    try {
      const params = new URLSearchParams();
      if (filters.materialId.trim()) params.set('materialId', filters.materialId.trim());
      if (filters.materialName.trim()) params.set('materialName', filters.materialName.trim());
      if (filters.city.trim()) params.set('city', filters.city.trim());
      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/inventory/materials/search?${params.toString()}`,
        { headers: authService.getAuthHeaders() },
      );
      if (!res.ok) throw new Error(`Search failed (${res.status})`);
      const data = await res.json();
      const rawItems = Array.isArray(data) ? data : data.items ?? [];
      setResults(rawItems.map(mapSearchMaterial).filter((m: InventoryMaterial) => m.materialId));
      setHasSearched(true);
    } catch (e) {
      console.error('Material search failed', e);
      setError('Unable to reach the inventory service. Please try again.');
      setResults([]);
      setHasSearched(true);
    } finally {
      setIsSearching(false);
    }
  };

  const toggleSelect = (material: InventoryMaterial) => {
    setSelected((prev) => {
      const next = { ...prev };
      if (next[material.materialId]) delete next[material.materialId];
      else next[material.materialId] = { material, quantity: '1' };
      return next;
    });
  };

  const setQuantity = (materialId: string, quantity: string) => {
    setSelected((prev) =>
      prev[materialId] ? { ...prev, [materialId]: { ...prev[materialId], quantity } } : prev,
    );
  };

  const handleReserve = async () => {
    if (!canReserve) return;
    setIsReserving(true);
    try {
      const materials = await callTaskMaterials(
        taskId,
        '',
        'POST',
        {
          materials: selectedList.map((entry) => ({
            material_id: entry.material.materialId,
            quantity: Number(entry.quantity),
          })),
        },
        'Failed to reserve materials.',
      );
      const count = selectedList.length;
      toast({
        title: count === 1 ? 'Material reserved' : 'Materials reserved',
        description: `${count} material${count === 1 ? '' : 's'} reserved for this task.`,
      });
      onReserved(materials);
      onClose();
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Failed to reserve materials.';
      toast({ title: 'Error', description: message, variant: 'destructive' });
    } finally {
      setIsReserving(false);
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && !isReserving && onClose()}>
      <DialogContent
        // Must stack above TaskDetailsModal (overlay z-[110] / content z-[120]).
        overlayClassName="z-[130]"
        className="z-[140] max-w-4xl max-h-[90vh] overflow-hidden flex flex-col"
        aria-describedby={undefined}
        onOpenAutoFocus={(e) => {
          e.preventDefault();
          (document.getElementById('materialId') as HTMLInputElement | null)?.focus();
        }}
        onPointerDownOutside={(e) => e.stopPropagation()}
        onInteractOutside={(e) => e.stopPropagation()}
      >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Package className="h-5 w-5 text-orange-500" />
            Reserve Materials
          </DialogTitle>
          <DialogDescription>
            Search available materials by material ID, name, or stock-location city, select them, enter the quantity needed for this task, then reserve.
          </DialogDescription>
        </DialogHeader>

        <form
          onSubmit={(e) => {
            e.preventDefault();
            runSearch();
          }}
          className="rounded-lg border bg-muted/30 p-4"
        >
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="space-y-1">
              <Label htmlFor="materialCity" className="text-xs">City</Label>
              <Input
                id="materialCity"
                placeholder="e.g. Chicago"
                value={filters.city}
                onChange={(e) => setFilters((f) => ({ ...f, city: e.target.value }))}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="materialId" className="text-xs">Material ID</Label>
              <Input
                id="materialId"
                placeholder="e.g. RM-001"
                value={filters.materialId}
                onChange={(e) => setFilters((f) => ({ ...f, materialId: e.target.value }))}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="materialName" className="text-xs">Material Name</Label>
              <Input
                id="materialName"
                placeholder="e.g. sealant"
                value={filters.materialName}
                onChange={(e) => setFilters((f) => ({ ...f, materialName: e.target.value }))}
              />
            </div>
          </div>
          <div className="flex items-center gap-2 mt-3">
            <Button type="submit" disabled={isSearching} className="bg-orange-500 hover:bg-orange-600 text-white">
              {isSearching ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : <Search className="h-4 w-4 mr-2" />}
              Search
            </Button>
            <Button
              type="button"
              variant="ghost"
              disabled={isSearching}
              onClick={() => {
                setFilters(initialFilters);
                setResults([]);
                setHasSearched(false);
                setError(null);
              }}
            >
              <RotateCcw className="h-4 w-4 mr-2" />
              Reset
            </Button>
            <span className="ml-auto text-xs text-muted-foreground">
              Only materials with available quantity are shown.
            </span>
          </div>
        </form>

        <div className="flex-1 overflow-y-auto mt-2 pr-1">
          {isSearching && (
            <div className="flex flex-col items-center justify-center py-12 text-muted-foreground">
              <Loader2 className="h-6 w-6 animate-spin mb-2" />
              Searching available materials…
            </div>
          )}

          {!isSearching && error && <div className="text-center text-red-600 py-12">{error}</div>}

          {!isSearching && !error && !hasSearched && (
            <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
              <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
              <p className="text-sm">Enter a material ID or name and press <span className="font-medium">Search</span>.</p>
              <p className="text-xs mt-1">Leave both blank to browse all available materials.</p>
            </div>
          )}

          {!isSearching && !error && hasSearched && results.length === 0 && (
            <div className="flex flex-col items-center justify-center py-12 text-center text-muted-foreground">
              <PackageSearch className="h-10 w-10 mb-3 opacity-50" />
              <p className="text-sm">No available materials match your search.</p>
            </div>
          )}

          {!isSearching && !error && results.length > 0 && (
            <>
              <div className="text-xs text-muted-foreground mb-2 px-1">
                Showing {results.length} available material{results.length === 1 ? '' : 's'}
              </div>
              <div className="space-y-2">
                {results.map((material) => {
                  const entry = selected[material.materialId];
                  const reserved = reservedById.get(material.materialId.toLowerCase());
                  const qtyError = entry ? quantityError(entry) : null;
                  return (
                    <div
                      key={material.materialId}
                      className={`flex items-start gap-3 rounded-lg border p-3 transition-colors ${
                        entry ? 'border-orange-300 bg-orange-50/60' : 'hover:bg-gray-50'
                      }`}
                    >
                      <Checkbox
                        checked={!!entry}
                        disabled={isReserving}
                        onCheckedChange={() => toggleSelect(material)}
                        className="mt-1 flex-shrink-0"
                        aria-label={`Select ${material.materialName}`}
                      />
                      <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-slate-100">
                        <Package className="h-5 w-5 text-slate-500" />
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-medium text-sm">{material.materialName}</span>
                          <Badge variant="outline" className="text-[10px] py-0">{material.materialId}</Badge>
                          <Badge variant="outline" className="text-[10px] py-0 bg-green-50 text-green-700 border-green-200">
                            {material.quantity} available
                          </Badge>
                          {reserved && (
                            <Badge className="text-[10px] py-0 bg-orange-500 hover:bg-orange-500">
                              {reserved.reservedQuantity + reserved.confirmedQuantity} on task
                            </Badge>
                          )}
                        </div>
                        <div className="mt-0.5 flex flex-wrap gap-x-4 gap-y-0.5 text-xs text-muted-foreground">
                          {material.packSize && <span>Pack Size: <span className="font-medium text-foreground/80">{material.packSize}</span></span>}
                          {material.manufacturer && <span>Manufacturer: <span className="font-medium text-foreground/80">{material.manufacturer}</span></span>}
                          {material.specifications && <span>Specifications: <span className="font-medium text-foreground/80">{material.specifications}</span></span>}
                          {material.stockLocation && <span>Stock Location: <span className="font-medium text-foreground/80">{material.stockLocation}</span></span>}
                        </div>
                      </div>
                      {entry && (
                        <div className="flex w-36 flex-shrink-0 flex-col gap-1">
                          <Label htmlFor={`qty-${material.materialId}`} className="text-xs">Quantity required</Label>
                          <Input
                            id={`qty-${material.materialId}`}
                            type="number"
                            min={1}
                            max={material.quantity}
                            step={1}
                            value={entry.quantity}
                            disabled={isReserving}
                            onChange={(e) => setQuantity(material.materialId, e.target.value)}
                            className={qtyError ? 'border-red-400 focus-visible:ring-red-400' : ''}
                          />
                          {qtyError && <span className="text-[11px] text-red-600">{qtyError}</span>}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            </>
          )}
        </div>

        {selectedList.length > 0 && (
          <div className="mt-2 flex flex-wrap gap-2 rounded-lg border border-orange-200 bg-orange-50 p-3">
            {selectedList.map(({ material, quantity }) => (
              <Badge key={material.materialId} variant="outline" className="gap-1 bg-white border-orange-200 py-1 pl-2 pr-1">
                <Package className="h-3 w-3 text-orange-500" />
                <span className="max-w-[180px] truncate">{material.materialName} × {quantity || 0}</span>
                <button
                  type="button"
                  onClick={() => toggleSelect(material)}
                  className="ml-0.5 rounded-full p-0.5 hover:bg-orange-100"
                  aria-label={`Remove ${material.materialName}`}
                >
                  <X className="h-3 w-3" />
                </button>
              </Badge>
            ))}
          </div>
        )}

        <div className="flex items-center gap-2 border-t pt-3">
          <span className="text-xs text-muted-foreground">
            {selectedList.length > 0
              ? `${selectedList.length} material${selectedList.length === 1 ? '' : 's'} ready to reserve`
              : 'Select one or more materials to reserve.'}
          </span>
          <div className="ml-auto flex items-center gap-2">
            <Button type="button" variant="ghost" onClick={onClose} disabled={isReserving}>
              Cancel
            </Button>
            <Button
              type="button"
              className="bg-orange-500 hover:bg-orange-600 text-white"
              disabled={!canReserve}
              onClick={handleReserve}
            >
              {isReserving ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : <CheckCircle2 className="h-4 w-4 mr-2" />}
              Reserve{selectedList.length > 0 ? ` ${selectedList.length}` : ''} Material{selectedList.length === 1 ? '' : 's'}
            </Button>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
};

interface UnreserveProps {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  materials: TaskMaterial[];
  onUnreserved: (materials: TaskMaterial[]) => void;
}

/** Partially unreserve: enter how much of each reserved material to give back. */
export const MaterialUnreserveDialog: React.FC<UnreserveProps> = ({
  isOpen,
  onClose,
  taskId,
  materials,
  onUnreserved,
}) => {
  const { toast } = useToast();
  const reservable = useMemo(() => materials.filter((m) => m.reservedQuantity > 0), [materials]);
  const [quantities, setQuantities] = useState<Record<string, string>>({});
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setQuantities({});
      setIsSaving(false);
    }
  }, [isOpen]);

  const entries = reservable
    .map((m) => ({ material: m, text: quantities[m.materialId] ?? '' }))
    .filter((e) => e.text.trim() !== '');
  const errorFor = (m: TaskMaterial, text: string): string | null => {
    if (!text.trim()) return null;
    const value = Number(text);
    if (!Number.isInteger(value) || value < 0) return 'Enter a whole number';
    if (value > m.reservedQuantity) return `Only ${m.reservedQuantity} reserved`;
    return null;
  };
  const valid = entries.filter((e) => Number(e.text) > 0);
  const hasErrors = reservable.some((m) => errorFor(m, quantities[m.materialId] ?? '') !== null);
  const canSubmit = valid.length > 0 && !hasErrors && !isSaving;

  const handleSubmit = async () => {
    if (!canSubmit) return;
    setIsSaving(true);
    try {
      const updated = await callTaskMaterials(
        taskId,
        '/unreserve',
        'POST',
        { materials: valid.map((e) => ({ material_id: e.material.materialId, quantity: Number(e.text) })) },
        'Failed to unreserve materials.',
      );
      toast({ title: 'Materials unreserved', description: 'Inventory has been updated.' });
      onUnreserved(updated);
      onClose();
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Failed to unreserve materials.';
      toast({ title: 'Error', description: message, variant: 'destructive' });
    } finally {
      setIsSaving(false);
    }
  };

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && !isSaving && onClose()}>
      <DialogContent
        overlayClassName="z-[130]"
        className="z-[140] max-w-2xl max-h-[85vh] overflow-hidden flex flex-col"
        aria-describedby={undefined}
        onPointerDownOutside={(e) => e.stopPropagation()}
        onInteractOutside={(e) => e.stopPropagation()}
      >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Undo2 className="h-5 w-5 text-orange-500" />
            Unreserve Materials
          </DialogTitle>
          <DialogDescription>
            Enter the quantity to return to inventory for each material. Use the full reserved quantity to unreserve a material completely.
          </DialogDescription>
        </DialogHeader>
        <div className="flex-1 overflow-y-auto space-y-2 pr-1">
          {reservable.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">No reserved quantity to unreserve.</p>
          ) : (
            reservable.map((m) => {
              const text = quantities[m.materialId] ?? '';
              const err = errorFor(m, text);
              return (
                <div key={m.materialId} className="flex items-center gap-3 rounded-lg border p-3">
                  <Package className="h-5 w-5 flex-shrink-0 text-orange-500" />
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-sm font-medium">{m.materialName}</div>
                    <div className="text-xs text-muted-foreground">
                      {m.materialId} · Reserved {m.reservedQuantity}
                      {m.confirmedQuantity > 0 ? ` · Confirmed ${m.confirmedQuantity}` : ''}
                    </div>
                  </div>
                  <div className="flex w-40 flex-shrink-0 flex-col gap-1">
                    <div className="flex items-center gap-1">
                      <Input
                        type="number"
                        min={0}
                        max={m.reservedQuantity}
                        step={1}
                        placeholder="0"
                        value={text}
                        disabled={isSaving}
                        onChange={(e) => setQuantities((q) => ({ ...q, [m.materialId]: e.target.value }))}
                        className={err ? 'border-red-400 focus-visible:ring-red-400' : ''}
                        aria-label={`Quantity of ${m.materialName} to unreserve`}
                      />
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        disabled={isSaving}
                        onClick={() => setQuantities((q) => ({ ...q, [m.materialId]: String(m.reservedQuantity) }))}
                      >
                        All
                      </Button>
                    </div>
                    {err && <span className="text-[11px] text-red-600">{err}</span>}
                  </div>
                </div>
              );
            })
          )}
        </div>
        <div className="flex items-center justify-end gap-2 border-t pt-3">
          <Button type="button" variant="ghost" onClick={onClose} disabled={isSaving}>
            Cancel
          </Button>
          <Button
            type="button"
            className="bg-orange-500 hover:bg-orange-600 text-white"
            disabled={!canSubmit}
            onClick={handleSubmit}
          >
            {isSaving ? <Loader2 className="h-4 w-4 mr-2 animate-spin" /> : <Undo2 className="h-4 w-4 mr-2" />}
            Unreserve
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  );
};

export default MaterialReserveDialog;
