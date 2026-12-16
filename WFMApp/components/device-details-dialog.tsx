"use client";

import React, { useEffect, useState } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { HardDrive, Loader2, MapPin } from 'lucide-react';
import type { AssignedDevice } from './inventory-device-dialog';

interface Props {
  isOpen: boolean;
  onClose: () => void;
  taskId: string;
  /** 'detail' shows a single device's attributes; 'table' lists all devices in a table. */
  variant: 'detail' | 'table';
  /** Devices already known to the caller; used as initial data and fallback. */
  devices: AssignedDevice[];
  /** For the 'detail' variant, the inventory device id to focus. Defaults to the first device. */
  focusDeviceId?: string;
  /**
   * When true, {@code devices} is the complete snapshot (for example a faulty device that is not
   * in the task's assigned-device list) and the dialog does not refetch assigned devices.
   */
  authoritative?: boolean;
}

/** Ordered attribute definitions shared by both the detail and table layouts. */
const ATTRIBUTES: { label: string; get: (d: AssignedDevice) => string | undefined }[] = [
  { label: 'Name', get: (d) => d.name },
  { label: 'Device ID', get: (d) => d.id },
  { label: 'Part Number', get: (d) => d.partNumber },
  { label: 'Serial Number', get: (d) => d.serialNumber },
  { label: 'MAC Id', get: (d) => d.macId },
  { label: 'Asset Tag', get: (d) => d.assetTag },
  { label: 'Manufacturer', get: (d) => d.manufacturer },
  { label: 'Model Number', get: (d) => d.modelNumber },
  { label: 'Category', get: (d) => d.category },
  { label: 'Equipment Type', get: (d) => d.equipmentType },
  { label: 'Resource Status', get: (d) => d.resourceStatus },
  { label: 'Lifecycle Sub State', get: (d) => d.lifecycleSubState },
  { label: 'Fault Reason', get: (d) => d.faultReason },
  { label: 'Notes', get: (d) => d.notes },
  { label: 'Type', get: (d) => d.type },
  { label: 'Latitude', get: (d) => d.latitude != null ? String(d.latitude) : undefined },
  { label: 'Longitude', get: (d) => d.longitude != null ? String(d.longitude) : undefined },
  { label: 'Postal Code', get: (d) => d.postalCode },
  { label: 'Country Code', get: (d) => d.countryCode },
  {
    label: 'Place',
    get: (d) => {
      const place = d.place;
      if (!place || typeof place !== 'object') return undefined;
      const name = typeof place.name === 'string' ? place.name : undefined;
      const id = typeof place.id === 'string' ? place.id : undefined;
      return name && id ? `${name} (${id})` : name || id;
    },
  },
];

/** Attributes shown in the detail Card (location is surfaced in the header + map). */
const DETAIL_ATTRIBUTES = ATTRIBUTES.filter(
  (attr) => attr.label !== 'Latitude' && attr.label !== 'Longitude',
);

/** Shown on the detail card only when the snapshot actually has a value. */
const OPTIONAL_DETAIL_LABELS = new Set([
  'MAC Id',
  'Asset Tag',
  'Lifecycle Sub State',
  'Fault Reason',
  'Notes',
]);

/** Assigned-device table keeps its original columns. */
const TABLE_ATTRIBUTES = ATTRIBUTES.filter((attr) => !OPTIONAL_DETAIL_LABELS.has(attr.label));

/** Map the backend snake_case device payload to the AssignedDevice shape used in the UI. */
function mapDevice(d: any): AssignedDevice {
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
    resourceStatus: d?.resource_status ?? undefined,
    type: d?.['@type'] ?? undefined,
    latitude: Number.isFinite(latitude) ? latitude : undefined,
    longitude: Number.isFinite(longitude) ? longitude : undefined,
    postalCode: d?.postal_code ?? d?.postalCode ?? undefined,
    countryCode: d?.country_code ?? d?.countryCode ?? undefined,
    place: d?.place && typeof d.place === 'object' ? d.place : undefined,
  };
}

const dash = (v: string | undefined) => (v && v.trim() ? v : '—');

const DeviceDetailsDialog: React.FC<Props> = ({
  isOpen,
  onClose,
  taskId,
  variant,
  devices,
  focusDeviceId,
  authoritative = false,
}) => {
  const [items, setItems] = useState<AssignedDevice[]>(devices);
  const [isLoading, setIsLoading] = useState(false);

  useEffect(() => {
    setItems(devices);
  }, [devices]);

  // Fetch the authoritative device details from the backend whenever the dialog opens.
  useEffect(() => {
    if (authoritative || !isOpen || !taskId) return;
    let cancelled = false;
    (async () => {
      setIsLoading(true);
      try {
        const res = await fetch(
          `${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/devices`,
          { headers: authService.getAuthHeaders() },
        );
        if (res.ok) {
          const data = await res.json();
          if (!cancelled && Array.isArray(data)) {
            setItems(data.map(mapDevice));
          }
        }
      } catch (e) {
        console.error('Failed to load device details', e);
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [authoritative, isOpen, taskId]);

  const focusDevice =
    items.find((d) => d.id === focusDeviceId) ?? items[0];

  const isDetail = variant === 'detail';
  const hasLocation =
    focusDevice?.latitude != null &&
    focusDevice?.longitude != null &&
    Number.isFinite(focusDevice.latitude) &&
    Number.isFinite(focusDevice.longitude);

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && onClose()}>
      <DialogContent
        // Must stack above TaskDetailsModal (overlay z-[110] / content z-[120]).
        overlayClassName="z-[130]"
        className="z-[140] !max-w-none !flex !flex-col max-h-[85vh] overflow-hidden gap-3"
        style={
          isDetail
            ? { width: '72vw', maxWidth: '72vw', height: '70vh' }
            : { width: '60vw', maxWidth: '60vw' }
        }
        aria-describedby={undefined}
      >
        {isDetail ? (
          <>
            <DialogHeader className="pb-3 shrink-0">
              <DialogTitle className="text-xl font-bold flex items-center gap-2">
                <HardDrive className="h-5 w-5 text-orange-500" />
                Device Details
              </DialogTitle>
              {focusDevice && (
                <div className="text-sm text-muted-foreground">{focusDevice.id}</div>
              )}
            </DialogHeader>

            {isLoading && items.length === 0 ? (
              <div className="flex items-center justify-center py-12 text-muted-foreground">
                <Loader2 className="h-5 w-5 animate-spin mr-2" />
                Loading device details…
              </div>
            ) : !focusDevice ? (
              <div className="py-12 text-center text-sm text-muted-foreground">
                No device details available.
              </div>
            ) : (
              <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-hidden">
                {/* Device Header Section */}
                <div className="shrink-0">
                  <div className="flex items-start justify-between flex-wrap gap-3">
                    <div className="min-w-0">
                      <h2 className="text-xl font-bold truncate">{focusDevice.name}</h2>
                      <div className="mt-1 flex flex-wrap items-center gap-3 text-sm text-muted-foreground">
                        <div className="flex items-center space-x-2">
                          <MapPin className="h-4 w-4 shrink-0" />
                          <span>
                            {hasLocation
                              ? `${focusDevice.latitude}, ${focusDevice.longitude}`
                              : 'No location provided'}
                          </span>
                        </div>
                        {focusDevice.postalCode && (
                          <span>Postal: {focusDevice.postalCode}</span>
                        )}
                        {focusDevice.countryCode && (
                          <span>Country: {focusDevice.countryCode}</span>
                        )}
                      </div>
                    </div>
                    {(authoritative || focusDevice.resourceStatus) && (
                      <Badge
                        variant="outline"
                        className={
                          authoritative
                            ? 'px-3 py-1.5 bg-red-50 text-red-700 border-red-200'
                            : 'px-3 py-1.5 bg-green-50 text-green-700 border-green-200'
                        }
                      >
                        {authoritative ? 'Faulty' : focusDevice.resourceStatus}
                      </Badge>
                    )}
                  </div>
                </div>

                {/* Side-by-side Device Information + Map */}
                <div className="grid min-h-0 flex-1 grid-cols-2 gap-4 overflow-hidden">
                  <Card className="flex min-h-0 flex-col overflow-hidden">
                    <CardHeader className="shrink-0 py-3">
                      <CardTitle className="text-base">Device Information</CardTitle>
                    </CardHeader>
                    <CardContent className="min-h-0 flex-1 space-y-2 overflow-hidden pb-4 pt-0">
                      {DETAIL_ATTRIBUTES.filter(
                        (attr) =>
                          attr.label !== 'Name' &&
                          attr.label !== 'Device ID' &&
                          attr.label !== 'Resource Status' &&
                          attr.label !== 'Postal Code' &&
                          attr.label !== 'Country Code' &&
                          !(OPTIONAL_DETAIL_LABELS.has(attr.label) && !attr.get(focusDevice)),
                      ).map((attr) => (
                        <div
                          key={attr.label}
                          className="flex items-center justify-between gap-3 text-sm"
                        >
                          <span className="shrink-0 text-muted-foreground">{attr.label}:</span>
                          <span className="truncate text-right">
                            {dash(attr.get(focusDevice))}
                          </span>
                        </div>
                      ))}
                    </CardContent>
                  </Card>

                  <Card className="flex min-h-0 flex-col overflow-hidden">
                    <CardHeader className="shrink-0 py-3">
                      <CardTitle className="text-base">Map</CardTitle>
                    </CardHeader>
                    <CardContent className="min-h-0 flex-1 p-3 pt-0">
                      <div className="relative h-full overflow-hidden rounded-lg bg-gray-100">
                        {hasLocation ? (
                          <iframe
                            width="100%"
                            height="100%"
                            frameBorder="0"
                            scrolling="no"
                            marginHeight={0}
                            marginWidth={0}
                            src={`https://www.openstreetmap.org/export/embed.html?bbox=${Number(focusDevice.longitude) - 0.01},${Number(focusDevice.latitude) - 0.01},${Number(focusDevice.longitude) + 0.01},${Number(focusDevice.latitude) + 0.01}&layer=mapnik&marker=${focusDevice.latitude},${focusDevice.longitude}`}
                            style={{ border: 0 }}
                            title="Device location map"
                            className="absolute inset-0 h-full w-full"
                          />
                        ) : (
                          <div className="absolute inset-0 flex items-center justify-center bg-slate-100">
                            <div className="absolute top-1/2 left-1/2 z-10 -translate-x-1/2 -translate-y-1/2">
                              <MapPin className="h-8 w-8 animate-bounce text-orange-500 drop-shadow-md" />
                            </div>
                            <div className="absolute bottom-4 left-4 rounded bg-white/80 p-2 text-xs text-gray-500">
                              No location provided
                            </div>
                          </div>
                        )}
                      </div>
                    </CardContent>
                  </Card>
                </div>
              </div>
            )}
          </>
        ) : (
          <>
            <DialogHeader>
              <DialogTitle className="flex items-center gap-2">
                <HardDrive className="h-5 w-5 text-orange-500" />
                Assigned Devices Details
              </DialogTitle>
            </DialogHeader>

            <div className="flex-1 overflow-auto">
              {isLoading && items.length === 0 ? (
                <div className="flex items-center justify-center py-12 text-muted-foreground">
                  <Loader2 className="h-5 w-5 animate-spin mr-2" />
                  Loading device details…
                </div>
              ) : items.length === 0 ? (
                <div className="py-12 text-center text-sm text-muted-foreground">
                  No device details available.
                </div>
              ) : (
                <Table>
                  <TableHeader>
                    <TableRow>
                      {TABLE_ATTRIBUTES.map((attr) => (
                        <TableHead key={attr.label}>{attr.label}</TableHead>
                      ))}
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    {items.map((device) => (
                      <TableRow key={device.id || device.name}>
                        {TABLE_ATTRIBUTES.map((attr) => (
                          <TableCell key={attr.label} className="text-sm">
                            {attr.label === 'Resource Status' && attr.get(device) ? (
                              <Badge
                                variant="outline"
                                className="bg-green-50 text-green-700 border-green-200"
                              >
                                {attr.get(device)}
                              </Badge>
                            ) : (
                              dash(attr.get(device))
                            )}
                          </TableCell>
                        ))}
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
};

export default DeviceDetailsDialog;
