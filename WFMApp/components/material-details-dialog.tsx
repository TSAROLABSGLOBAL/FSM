"use client";

import React, { useEffect, useState } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Badge } from '@/components/ui/badge';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { Loader2, Package } from 'lucide-react';
import {
  materialStatusClass,
  materialStatusLabel,
  parseTaskMaterials,
  type TaskMaterial,
} from './material-reserve-dialog';

interface Props {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  /** 'detail' shows one material's attributes; 'table' lists every reserved material. */
  variant: 'detail' | 'table';
  materials: TaskMaterial[];
  focusMaterialId?: string;
}

const ATTRIBUTES: { label: string; get: (m: TaskMaterial) => string | undefined }[] = [
  { label: 'Material ID', get: (m) => m.materialId },
  { label: 'Material Name', get: (m) => m.materialName },
  { label: 'Pack Size', get: (m) => m.packSize },
  { label: 'Manufacturer', get: (m) => m.manufacturer },
  { label: 'Specifications', get: (m) => m.specifications },
  { label: 'Reserved Qty', get: (m) => String(m.reservedQuantity) },
  { label: 'Confirmed Qty', get: (m) => String(m.confirmedQuantity) },
  { label: 'Available in Inventory', get: (m) => (m.availableQuantity != null ? String(m.availableQuantity) : undefined) },
  { label: 'Status', get: (m) => m.status },
  { label: 'Reservation Number', get: (m) => m.reservationNumber },
];

const dash = (v: string | undefined) => (v && v.trim() ? v : '—');

const MaterialDetailsDialog: React.FC<Props> = ({ isOpen, onClose, taskId, variant, materials, focusMaterialId }) => {
  const [items, setItems] = useState<TaskMaterial[]>(materials);
  const [isLoading, setIsLoading] = useState(false);

  useEffect(() => {
    setItems(materials);
  }, [materials]);

  useEffect(() => {
    if (!isOpen || !taskId) return;
    let cancelled = false;
    (async () => {
      setIsLoading(true);
      try {
        const res = await fetch(
          `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(taskId)}/materials`,
          { headers: authService.getAuthHeaders() },
        );
        if (res.ok && !cancelled) setItems(parseTaskMaterials(await res.json()));
      } catch (e) {
        console.error('Failed to load material details', e);
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, taskId]);

  const focus = items.find((m) => m.materialId === focusMaterialId) ?? items[0];
  const isDetail = variant === 'detail';

  const statusBadge = (status: string) => (
    <Badge variant="outline" className={materialStatusClass(status)}>
      {materialStatusLabel(status)}
    </Badge>
  );

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        // Must stack above TaskDetailsModal (overlay z-[110] / content z-[120]).
        overlayClassName="z-[130]"
        className="z-[140] !max-w-none !flex !flex-col max-h-[85vh] overflow-hidden gap-3"
        style={isDetail ? { width: '40vw', maxWidth: '40vw' } : { width: '70vw', maxWidth: '70vw' }}
        aria-describedby={undefined}
      >
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Package className="h-5 w-5 text-orange-500" />
            {isDetail ? 'Material Details' : 'Reserved Materials Details'}
          </DialogTitle>
          {isDetail && focus && <div className="text-sm text-muted-foreground">{focus.materialId}</div>}
        </DialogHeader>

        <div className="flex-1 overflow-auto">
          {isLoading && items.length === 0 ? (
            <div className="flex items-center justify-center py-12 text-muted-foreground">
              <Loader2 className="h-5 w-5 animate-spin mr-2" />
              Loading material details…
            </div>
          ) : items.length === 0 || (isDetail && !focus) ? (
            <div className="py-12 text-center text-sm text-muted-foreground">No materials are reserved for this task.</div>
          ) : isDetail ? (
            <div className="space-y-2">
              <div className="flex items-start justify-between gap-3">
                <h2 className="text-lg font-bold">{focus!.materialName}</h2>
                {statusBadge(focus!.status)}
              </div>
              {ATTRIBUTES.filter((a) => a.label !== 'Material Name' && a.label !== 'Status').map((attr) => (
                <div key={attr.label} className="flex items-start justify-between gap-3 border-b py-1.5 text-sm">
                  <span className="shrink-0 text-muted-foreground">{attr.label}:</span>
                  <span className="text-right">{dash(attr.get(focus!))}</span>
                </div>
              ))}
            </div>
          ) : (
            <Table>
              <TableHeader>
                <TableRow>
                  {ATTRIBUTES.map((attr) => (
                    <TableHead key={attr.label}>{attr.label}</TableHead>
                  ))}
                </TableRow>
              </TableHeader>
              <TableBody>
                {items.map((m) => (
                  <TableRow key={m.materialId}>
                    {ATTRIBUTES.map((attr) => (
                      <TableCell key={attr.label} className="text-sm">
                        {attr.label === 'Status' ? statusBadge(m.status) : dash(attr.get(m))}
                      </TableCell>
                    ))}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
};

export default MaterialDetailsDialog;
