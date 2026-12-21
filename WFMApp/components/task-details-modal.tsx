"use client";

import React, { useState, useEffect, useCallback, useRef } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { Input } from '@/components/ui/input';
import { Textarea } from '@/components/ui/textarea';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { MapPin, Phone, Mail, User, FileText, Calendar, Clock, Upload, CheckCircle, MessageSquare, ExternalLink, Download, Eye, RefreshCw, HardDrive, X, Wrench, Undo2, AlertTriangle, Package, CheckCircle2, RotateCcw } from 'lucide-react';
import { TechnicianAssignmentDialog } from './technician-assignment-dialog';
import InventoryDeviceDialog, {
  type AssignedDevice,
} from './inventory-device-dialog';
import DeviceDetailsDialog from './device-details-dialog';
import FaultyDeviceDialog, { mapFaultyDevice, type FaultyDevice } from './faulty-device-dialog';
import MaterialReserveDialog, {
  MaterialUnreserveDialog,
  callTaskMaterials,
  materialStatusClass,
  materialStatusLabel,
  parseTaskMaterials,
  type TaskMaterial,
} from './material-reserve-dialog';
import MaterialDetailsDialog from './material-details-dialog';
import { TaskVisionPanel } from './task-vision-panel';
import { TaskExternalTestResultsPanel } from './task-external-test-results-panel';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { orderService } from '@/lib/order-service';
import { useToast } from '@/hooks/use-toast';
import { ToastAction } from '@/components/ui/toast';
import { paperlessService, type PaperlessDocument, type PaperlessTag, type PaperlessDocumentType } from '@/lib/paperless-service';

interface TaskDetailsModalProps {
  task: any;
  isOpen: boolean;
  onClose: () => void;
}

interface PlanningDocument {
  id: string;
  filename: string;
  document_type?: string;
  file_size?: number;
  url?: string;
  source?: string;
}

function humanizeProcessKey(key: string | undefined | null): string {
  if (key == null || key === '' || key === 'Unknown Process' || key === 'N/A') return '';
  return String(key)
    .replace(/_/g, ' ')
    .replace(/\w\S*/g, (w) => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase());
}

// The backend returns assigned inventory devices as a list of full device snapshots
// (see the `tasks_devices` table). Map the snake_case payload to AssignedDevice.
function parseAssignedDevices(devices: any): AssignedDevice[] {
  if (!Array.isArray(devices)) return [];
  return devices
    .map((d) => {
      const id = d?.inventory_device_id ?? d?.id ?? '';
      const name = d?.name || id;
      if (!id && !name) return null;
      const latitude = d?.latitude != null ? Number(d.latitude) : undefined;
      const longitude = d?.longitude != null ? Number(d.longitude) : undefined;
      return {
        id,
        name,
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
      } as AssignedDevice;
    })
    .filter((d): d is AssignedDevice => d !== null);
}

// Prefer the explicit location.city; otherwise fall back to parsing the city out of an
// address of the form "…, City, State" (e.g. "123 Main St — Install, Chicago, IL").
function deriveTaskCity(task: any): string | undefined {
  const loc = task?.location;
  if (!loc || typeof loc === 'string') {
    if (typeof loc === 'string') {
      const parts = loc.split(',').map((p: string) => p.trim()).filter(Boolean);
      if (parts.length >= 2) return parts[parts.length - 2];
    }
    return undefined;
  }
  const city = typeof loc.city === 'string' ? loc.city.trim() : '';
  if (city) return city;
  const address = typeof loc.address === 'string' ? loc.address.trim() : '';
  if (!address) return undefined;
  const parts = address.split(',').map((p: string) => p.trim()).filter(Boolean);
  if (parts.length >= 2) return parts[parts.length - 2];
  return undefined;
}

const TaskDetailsModal: React.FC<TaskDetailsModalProps> = ({ task, isOpen, onClose }) => {
  const [currentTask, setCurrentTask] = useState<any>(task);
  const [isAssignDialogOpen, setIsAssignDialogOpen] = useState(false);
  const [isDeviceDialogOpen, setIsDeviceDialogOpen] = useState(false);
  const [deviceDetails, setDeviceDetails] = useState<{
    open: boolean;
    variant: 'detail' | 'table';
    focusDeviceId?: string;
    devices?: AssignedDevice[];
    authoritative?: boolean;
  }>({ open: false, variant: 'table' });
  const [isFaultyDialogOpen, setIsFaultyDialogOpen] = useState(false);
  const [faultyDevices, setFaultyDevices] = useState<FaultyDevice[]>([]);
  const [loadingFaultyDevices, setLoadingFaultyDevices] = useState(false);
  const [clearingFaultyId, setClearingFaultyId] = useState<string | null>(null);
  const faultyLoadGen = useRef(0);
  const [taskMaterials, setTaskMaterials] = useState<TaskMaterial[]>([]);
  const [loadingMaterials, setLoadingMaterials] = useState(false);
  const [isMaterialReserveOpen, setIsMaterialReserveOpen] = useState(false);
  const [isMaterialUnreserveOpen, setIsMaterialUnreserveOpen] = useState(false);
  const [materialAction, setMaterialAction] = useState<'unreserve-all' | 'confirm' | 'release' | null>(null);
  const [materialDetails, setMaterialDetails] = useState<{
    open: boolean;
    variant: 'detail' | 'table';
    focusMaterialId?: string;
  }>({ open: false, variant: 'table' });
  const materialLoadGen = useRef(0);
  const [removingDeviceId, setRemovingDeviceId] = useState<string | null>(null);
  const [installingDeviceId, setInstallingDeviceId] = useState<string | null>(null);
  const [isRemovingAllDevices, setIsRemovingAllDevices] = useState(false);
  const [comment, setComment] = useState('');
  const [showFaultyWarehouseReturn, setShowFaultyWarehouseReturn] = useState(false);
  const [faultyReturned, setFaultyReturned] = useState<'no' | 'yes'>('no');
  const [isUploading, setIsUploading] = useState(false);
  const [isCompleting, setIsCompleting] = useState(false);
  const { toast } = useToast();

  // Paperless-ngx state
  const [paperlessConnected, setPaperlessConnected] = useState(false);
  const [paperlessDocs, setPaperlessDocs] = useState<PaperlessDocument[]>([]);
  const [paperlessTags, setPaperlessTags] = useState<PaperlessTag[]>([]);
  const [paperlessDocTypes, setPaperlessDocTypes] = useState<PaperlessDocumentType[]>([]);
  const [loadingPaperless, setLoadingPaperless] = useState(false);
  const [selectedDocType, setSelectedDocType] = useState<string>('');
  const [assignmentEvents, setAssignmentEvents] = useState<any[]>([]);
  const [technicianNameById, setTechnicianNameById] = useState<Record<string, string>>({});

  const formatTechnicianLabel = useCallback(
    (technicianId: string | null | undefined) => {
      if (technicianId == null || String(technicianId).trim() === '') return 'unassigned';
      const id = String(technicianId).trim();
      return technicianNameById[id] || technicianNameById[id.toLowerCase()] || id;
    },
    [technicianNameById],
  );
  const [planningDocument, setPlanningDocument] = useState<PlanningDocument | null>(null);
  const [loadingPlanningDocument, setLoadingPlanningDocument] = useState(false);

  useEffect(() => {
    if (task) {
      setCurrentTask(task);
    }
  }, [task]);

  // Fresh task from process-service (includes process_definition_key backfill + DB truth).
  useEffect(() => {
    if (!isOpen || !task) return;
    const id = task.id || task._id;
    if (!id) return;
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${id}`, {
          headers: authService.getAuthHeaders(),
        });
        if (!res.ok || cancelled) return;
        const updated = await res.json();
        if (!cancelled) setCurrentTask((prev: any) => ({ ...prev, ...updated }));
      } catch {
        /* keep list/nested payload */
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, task?.id, task?._id]);

  const linkedOrderId = currentTask?.order_id || task?.order_id || '';
  useEffect(() => {
    if (!isOpen || !linkedOrderId) {
      setShowFaultyWarehouseReturn(false);
      return;
    }
    let cancelled = false;
    const isReplacement = (process: any) =>
      String(process?.process_id || process?.processId || '').toLowerCase() === 'fiber_equipment_replacement';
    (async () => {
      try {
        const headers = authService.getAuthHeaders();
        const orderRes = await fetch(
          `${API_CONFIG.ORDER_SERVICE}/orders/${encodeURIComponent(linkedOrderId)}`,
          { headers },
        );
        if (!orderRes.ok) throw new Error('order');
        const order = await orderRes.json();
        const linkedIds: string[] = Array.isArray(order?.processes) ? order.processes : [];
        let matches = false;
        if (linkedIds.length > 0) {
          const instances = await Promise.all(
            linkedIds.map(async (id) => {
              const res = await fetch(
                `${API_CONFIG.PROCESS_SERVICE}/process-instances/${encodeURIComponent(id)}`,
                { headers },
              );
              return res.ok ? res.json() : null;
            }),
          );
          matches = instances.some(isReplacement);
        } else {
          const res = await fetch(
            `${API_CONFIG.PROCESS_SERVICE}/orders/${encodeURIComponent(linkedOrderId)}/process-instances`,
            { headers },
          );
          const list = res.ok ? await res.json() : [];
          matches = Array.isArray(list) && list.some(isReplacement);
        }
        if (!cancelled) {
          setShowFaultyWarehouseReturn(matches);
          setFaultyReturned('no');
        }
      } catch {
        if (!cancelled) setShowFaultyWarehouseReturn(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, linkedOrderId]);

  const faultyTaskId = task?.id || task?._id;
  // Optional panes are configured per task definition in task_definition_detail_panes.
  const detailPanes: string[] = Array.isArray(currentTask?.detail_panes)
    ? currentTask.detail_panes
    : Array.isArray(task?.detail_panes)
      ? task.detail_panes
      : [];
  const showInventoryDevices = detailPanes.includes('inventory-device');
  const showFaultyDevices = detailPanes.includes('faulty-device');
  const showReserveMaterials = detailPanes.includes('reserve-material');

  useEffect(() => {
    if (!isOpen || !faultyTaskId || !showReserveMaterials) {
      setTaskMaterials([]);
      setLoadingMaterials(false);
      return;
    }
    const generation = ++materialLoadGen.current;
    let cancelled = false;
    (async () => {
      setLoadingMaterials(true);
      try {
        const res = await fetch(
          `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(faultyTaskId)}/materials`,
          { headers: authService.getAuthHeaders() },
        );
        if (!res.ok || cancelled || generation !== materialLoadGen.current) return;
        const data = await res.json();
        if (!cancelled && generation === materialLoadGen.current) setTaskMaterials(parseTaskMaterials(data));
      } catch (e) {
        console.error('Failed to load task materials', e);
      } finally {
        if (!cancelled && generation === materialLoadGen.current) setLoadingMaterials(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, faultyTaskId, showReserveMaterials]);

  useEffect(() => {
    if (!isOpen || !faultyTaskId || !showFaultyDevices) {
      setFaultyDevices([]);
      setLoadingFaultyDevices(false);
      return;
    }
    const generation = ++faultyLoadGen.current;
    let cancelled = false;
    (async () => {
      setLoadingFaultyDevices(true);
      try {
        const res = await fetch(
          `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(faultyTaskId)}/faulty-devices`,
          { headers: authService.getAuthHeaders() },
        );
        if (!res.ok || cancelled || generation !== faultyLoadGen.current) return;
        const data = await res.json();
        if (!cancelled && generation === faultyLoadGen.current && Array.isArray(data)) {
          setFaultyDevices(data.map(mapFaultyDevice).filter((d): d is FaultyDevice => d !== null));
        }
      } catch (e) {
        console.error('Failed to load faulty devices', e);
      } finally {
        if (!cancelled && generation === faultyLoadGen.current) setLoadingFaultyDevices(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, faultyTaskId, showFaultyDevices]);

  // Resolve technician display name from vendor-service when only an id is present.
  useEffect(() => {
    if (!isOpen || !currentTask?.assigned_technician_id) return;
    if (currentTask.assigned_technician_name || currentTask.technician_name) return;
    const tid = String(currentTask.assigned_technician_id);
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(`${API_CONFIG.VENDOR_SERVICE}/technicians/${tid}`, {
          headers: authService.getAuthHeaders(),
        });
        if (cancelled) return;
        if (!res.ok) {
          setCurrentTask((t: any) =>
            t ? { ...t, assigned_technician_name: `Technician (${tid.slice(-6)})` } : t,
          );
          return;
        }
        const d = await res.json();
        const name = d.name || d.email;
        if (name && !cancelled) {
          setCurrentTask((t: any) => (t ? { ...t, assigned_technician_name: name } : t));
        }
      } catch {
        if (!cancelled) {
          setCurrentTask((t: any) =>
            t ? { ...t, assigned_technician_name: `Technician (${tid.slice(-6)})` } : t,
          );
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, currentTask?.assigned_technician_id, currentTask?.assigned_technician_name, currentTask?.technician_name]);

  useEffect(() => {
    if (!isOpen || !task) return;
    const id = task.id || task._id;
    if (!id) return;
    let cancelled = false;
    (async () => {
      try {
        const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${id}/assignment-events`, {
          headers: authService.getAuthHeaders(),
        });
        if (!res.ok || cancelled) return;
        const data = await res.json();
        if (!cancelled) setAssignmentEvents(Array.isArray(data) ? data : []);
      } catch {
        if (!cancelled) setAssignmentEvents([]);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [isOpen, task?.id, task?._id, isAssignDialogOpen]);

  // Resolve technician ids in assignment history to display names.
  useEffect(() => {
    if (!isOpen) return;
    const ids = new Set<string>();
    for (const evt of assignmentEvents) {
      for (const raw of [evt.from_technician_id, evt.to_technician_id, evt.fromTechnicianId, evt.toTechnicianId]) {
        const id = raw != null ? String(raw).trim() : '';
        if (id) ids.add(id);
      }
    }
    const assignedId = currentTask?.assigned_technician_id
      ? String(currentTask.assigned_technician_id).trim()
      : '';
    if (assignedId) ids.add(assignedId);
    if (ids.size === 0) return;

    const knownName =
      currentTask?.assigned_technician_name || currentTask?.technician_name || null;
    const seed: Record<string, string> = {};
    if (assignedId && knownName) {
      seed[assignedId] = String(knownName);
    }

    let cancelled = false;
    (async () => {
      const resolved: Record<string, string> = { ...seed };
      await Promise.all(
        [...ids].map(async (tid) => {
          if (resolved[tid]) return;
          try {
            const res = await fetch(`${API_CONFIG.VENDOR_SERVICE}/technicians/${tid}`, {
              headers: authService.getAuthHeaders(),
            });
            if (!res.ok) return;
            const d = await res.json();
            const name = d.name || d.email;
            if (name) resolved[tid] = String(name);
          } catch {
            /* ignore per-tech failures */
          }
        }),
      );
      if (cancelled || Object.keys(resolved).length === 0) return;
      setTechnicianNameById((prev) => {
        let changed = false;
        const next = { ...prev };
        for (const [id, name] of Object.entries(resolved)) {
          if (next[id] !== name) {
            next[id] = name;
            changed = true;
          }
        }
        return changed ? next : prev;
      });
    })();
    return () => {
      cancelled = true;
    };
  }, [
    isOpen,
    assignmentEvents,
    currentTask?.assigned_technician_id,
    currentTask?.assigned_technician_name,
    currentTask?.technician_name,
  ]);

  // Check Paperless connection and load documents
  const loadPaperlessDocuments = useCallback(async () => {
    const token = typeof window !== 'undefined' ? localStorage.getItem('paperless_token') : null;
    if (!token) {
      setPaperlessConnected(false);
      return;
    }

    paperlessService.setToken(token);
    setLoadingPaperless(true);

    try {
      const taskId = task?.id || task?._id;
      const orderId = task?.order_id || task?.process_instance_id;
      const taskName = task?.name || task?.title || '';
      const orderName = task?.order_name || task?.process_definition_key || task?.process_name || '';

      // Load tags and document types
      const [tagsRes, typesRes] = await Promise.all([
        paperlessService.getTags().catch(() => ({ results: [] })),
        paperlessService.getDocumentTypes().catch(() => ({ results: [] })),
      ]);

      setPaperlessTags(tagsRes.results ?? []);
      setPaperlessDocTypes(typesRes.results ?? []);
      setPaperlessConnected(true);

      // Get custom field IDs for filtering
      const customFieldsRes = await paperlessService.getCustomFields().catch(() => ({ results: [] }));
      const customFieldRows = customFieldsRes.results ?? [];
      const taskIdFieldId = customFieldRows.find((f) => f.name === 'task_id')?.id;
      const taskNameFieldId = customFieldRows.find((f) => f.name === 'task_name')?.id;

      // Load all documents
      const allDocsRes = await paperlessService.getDocuments();
      const allDocRows = allDocsRes.results ?? [];
      console.log(`Loaded ${allDocRows.length} documents from Paperless`);
      
      // Get order identifiers for filtering
      const orderIdFieldId = customFieldRows.find((f) => f.name === 'order_id')?.id;
      const shortOrderId = orderId ? orderId.substring(0, 8) : '';
      
      // Filter documents that belong to this specific task AND order
      const filteredDocs = allDocRows.filter((doc) => {
        // Check custom fields first (most reliable)
        if (doc.custom_fields && doc.custom_fields.length > 0) {
          // Check task_id custom field - this is the most reliable match
          if (taskIdFieldId) {
            const taskField = doc.custom_fields.find(cf => cf.field === taskIdFieldId);
            if (taskField && taskField.value === taskId) {
              return true;
            }
          }
          // Check both task_id AND order_id custom fields
          if (taskIdFieldId && orderIdFieldId) {
            const taskField = doc.custom_fields.find(cf => cf.field === taskIdFieldId);
            const orderField = doc.custom_fields.find(cf => cf.field === orderIdFieldId);
            if (taskField?.value === taskId && orderField?.value === orderId) {
              return true;
            }
          }
        }
        
        // Fallback: search title - require BOTH task name AND order identifier
        if (doc.title) {
          const hasTaskName = taskName && doc.title.includes(taskName);
          const hasOrderName = orderName && doc.title.includes(orderName);
          const hasOrderId = orderId && doc.title.includes(orderId);
          const hasShortOrderId = shortOrderId && doc.title.includes(shortOrderId);
          const hasTaskId = taskId && doc.title.includes(taskId);
          
          // Match if title contains task name AND some order identifier
          if (hasTaskName && (hasOrderName || hasOrderId || hasShortOrderId)) {
            return true;
          }
          
          // Match by task ID (old format - backward compatibility)
          if (hasTaskId) {
            return true;
          }
          
          // Match by full order ID (old format - backward compatibility)
          if (hasOrderId) {
            return true;
          }
        }
        
        return false;
      });
      
      console.log(`Filtered to ${filteredDocs.length} documents for task: ${taskName}, order: ${orderName}`);
      setPaperlessDocs(filteredDocs);
    } catch (error) {
      console.error('Failed to load Paperless documents:', error);
      setPaperlessConnected(false);
    } finally {
      setLoadingPaperless(false);
    }
  }, [task]);

  useEffect(() => {
    if (isOpen && task) {
      loadPaperlessDocuments();
    }
  }, [isOpen, task, loadPaperlessDocuments]);

  const loadPlanningDocument = useCallback(async () => {
    const taskId = task?.id || task?._id;
    if (!isOpen || !taskId) {
      setPlanningDocument(null);
      return;
    }
    setLoadingPlanningDocument(true);
    try {
      const res = await fetch(`${API_CONFIG.TASK_SERVICE}/api/v1/tasks/${taskId}/planning-document`, {
        headers: authService.getAuthHeaders(),
      });
      if (!res.ok) {
        setPlanningDocument(null);
        return;
      }
      const data = await res.json();
      setPlanningDocument(data.available && data.document ? data.document : null);
    } catch {
      setPlanningDocument(null);
    } finally {
      setLoadingPlanningDocument(false);
    }
  }, [isOpen, task?.id, task?._id]);

  useEffect(() => {
    loadPlanningDocument();
  }, [loadPlanningDocument]);

  if (!currentTask) return null;

  const taskId = currentTask.id || currentTask._id;
  const assignedDevices = parseAssignedDevices(currentTask.devices);

  const refreshTask = async () => {
    try {
      if (!taskId) return;
      const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}`, {
        headers: authService.getAuthHeaders(),
      });
      if (res.ok) {
        const updated = await res.json();
        setCurrentTask(updated);
      }
    } catch (e) {
      console.error("Failed to refresh task", e);
    }
  };


  const handleUpdateDueDate = async (newDate: string) => {
    try {
      const authHeaders = authService.getAuthHeaders();
      const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}`, {
        method: 'PUT',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: JSON.stringify({ due_date: newDate })
      });
      if (res.ok) {
        toast({ title: 'Success', description: 'Due date updated' });
        refreshTask();
      } else {
        toast({ title: 'Error', description: 'Failed to update due date', variant: 'destructive' });
      }
    } catch (e) {
      console.error(e);
      toast({ title: 'Error', description: 'Failed to update due date', variant: 'destructive' });
    }
  };

  const handleAssignSuccess = () => {
    refreshTask();
  };

  const handleDevicesAssigned = (devices: AssignedDevice[]) => {
    if (devices.length === 0) return;
    // Optimistically merge into the local devices list; the refresh reconciles with the server.
    setCurrentTask((t: any) => {
      if (!t) return t;
      const existing: any[] = Array.isArray(t.devices) ? t.devices : [];
      const byId = new Map<string, any>();
      for (const d of existing) byId.set(d?.inventory_device_id ?? d?.id, d);
      for (const d of devices) {
        byId.set(d.id, {
          inventory_device_id: d.id,
          name: d.name,
          part_number: d.partNumber ?? null,
          serial_number: d.serialNumber ?? null,
          manufacturer: d.manufacturer ?? null,
          model_number: d.modelNumber ?? null,
          category: d.category ?? null,
          equipment_type: d.equipmentType ?? null,
          resource_status: d.resourceStatus ?? null,
          '@type': d.type ?? null,
        });
      }
      return { ...t, devices: Array.from(byId.values()) };
    });
    refreshTask();
  };

  const handleClearFaultyDevice = async (deviceId: string) => {
    if (!taskId || !deviceId) return;
    setClearingFaultyId(deviceId);
    try {
      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/task-instances/${encodeURIComponent(taskId)}/faulty-devices/${encodeURIComponent(deviceId)}`,
        { method: 'DELETE', headers: authService.getAuthHeaders() },
      );
      if (!res.ok) {
        const body = await res.json().catch(() => null);
        const detail = typeof body?.detail === 'string' ? body.detail : 'Failed to clear the fault.';
        throw new Error(detail);
      }
      // Ignore a list reload that started before clearFault finished.
      faultyLoadGen.current += 1;
      const data = await res.json().catch(() => null);
      if (Array.isArray(data)) {
        setFaultyDevices(data.map(mapFaultyDevice).filter((d): d is FaultyDevice => d !== null));
      } else {
        setFaultyDevices((prev) => prev.filter((d) => d.id !== deviceId));
      }
      toast({ title: 'Fault cleared', description: 'Device returned to ASSIGNED.' });
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Failed to clear the fault.';
      console.error('Failed to clear faulty device', e);
      toast({ title: 'Error', description: message, variant: 'destructive' });
    } finally {
      setClearingFaultyId(null);
    }
  };

  const applyTaskMaterials = (materials: TaskMaterial[]) => {
    // Ignore a list reload that started before this change finished.
    materialLoadGen.current += 1;
    setLoadingMaterials(false);
    setTaskMaterials(materials);
  };

  const handleMaterialAction = async (action: 'unreserve-all' | 'confirm' | 'release') => {
    if (!taskId) return;
    if (action === 'unreserve-all' && !window.confirm('Unreserve every reserved material on this task?')) return;
    setMaterialAction(action);
    try {
      const materials =
        action === 'unreserve-all'
          ? await callTaskMaterials(taskId, '', 'DELETE', undefined, 'Failed to unreserve materials.')
          : await callTaskMaterials(
              taskId,
              action === 'confirm' ? '/confirm' : '/release',
              'POST',
              undefined,
              action === 'confirm' ? 'Failed to confirm materials.' : 'Failed to release materials.',
            );
      applyTaskMaterials(materials);
      toast({
        title:
          action === 'unreserve-all'
            ? 'Materials unreserved'
            : action === 'confirm'
              ? 'Reservation confirmed'
              : 'Materials released',
        description:
          action === 'release'
            ? 'Confirmed materials are back in Reserved status.'
            : 'Inventory has been updated.',
      });
    } catch (e) {
      const message = e instanceof Error ? e.message : 'Material operation failed.';
      toast({ title: 'Error', description: message, variant: 'destructive' });
    } finally {
      setMaterialAction(null);
    }
  };

  const handleRemoveDevice = async (deviceId: string) => {
    if (!taskId) return;
    setRemovingDeviceId(deviceId);
    try {
      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/devices/${encodeURIComponent(deviceId)}`,
        { method: 'DELETE', headers: authService.getAuthHeaders() },
      );
      if (!res.ok) throw new Error('Delete failed');
      setCurrentTask((t: any) =>
        t
          ? {
              ...t,
              devices: (Array.isArray(t.devices) ? t.devices : []).filter(
                (d: any) => (d?.inventory_device_id ?? d?.id) !== deviceId,
              ),
            }
          : t,
      );
      toast({ title: 'Device removed', description: 'Inventory device unassigned from task' });
      refreshTask();
    } catch (e) {
      console.error('Failed to remove device', e);
      toast({ title: 'Error', description: 'Failed to remove device', variant: 'destructive' });
    } finally {
      setRemovingDeviceId(null);
    }
  };

  const handleRemoveAllDevices = async () => {
    if (!taskId) return;
    setIsRemovingAllDevices(true);
    try {
      const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/devices`, {
        method: 'DELETE',
        headers: authService.getAuthHeaders(),
      });
      if (!res.ok) throw new Error('Delete failed');
      setCurrentTask((t: any) => (t ? { ...t, devices: [] } : t));
      toast({ title: 'Devices removed', description: 'All inventory devices unassigned from task' });
      refreshTask();
    } catch (e) {
      console.error('Failed to remove devices', e);
      toast({ title: 'Error', description: 'Failed to remove devices', variant: 'destructive' });
    } finally {
      setIsRemovingAllDevices(false);
    }
  };

  const isDeviceInstalled = (device: AssignedDevice) =>
    (device.resourceStatus || '').toLowerCase() === 'installed';
  const hasInstalledDevice = assignedDevices.some(isDeviceInstalled);

  // Patch the raw (snake_case) device snapshot on the task so the derived
  // `assignedDevices` list reflects the new resource status / coordinates immediately.
  const applyDeviceUpdate = (deviceId: string, updated: any, fallbackStatus: string) => {
    setCurrentTask((t: any) =>
      t
        ? {
            ...t,
            devices: (Array.isArray(t.devices) ? t.devices : []).map((d: any) =>
              (d?.inventory_device_id ?? d?.id) === deviceId
                ? {
                    ...d,
                    ...(updated && typeof updated === 'object' ? updated : {}),
                    resource_status: updated?.resource_status || fallbackStatus,
                  }
                : d,
            ),
          }
        : t,
    );
  };

  // Toggle a device between installed / uninstalled. `mode` selects the endpoint,
  // the resulting resource status, and the copy shown to the user.
  const runDeviceInstallToggle = async (device: AssignedDevice, mode: 'install' | 'uninstall') => {
    if (!taskId) return;
    setInstallingDeviceId(device.id);
    try {
      const res = await fetch(
        `${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/devices/${encodeURIComponent(device.id)}/${mode}`,
        { method: 'POST', headers: authService.getAuthHeaders() },
      );
      if (!res.ok) throw new Error(`${mode} failed`);
      const updated = await res.json().catch(() => null);
      applyDeviceUpdate(
        device.id,
        updated,
        mode === 'install' ? 'Installed' : 'Reserved',
      );
      toast({
        title: mode === 'install' ? 'Device installed' : 'Device uninstalled',
        description: `${device.name} marked as ${mode === 'install' ? 'installed' : 'uninstalled'}`,
      });
      refreshTask();
    } catch (e) {
      console.error(`Failed to ${mode} device`, e);
      toast({ title: 'Error', description: `Failed to ${mode} device`, variant: 'destructive' });
    } finally {
      setInstallingDeviceId(null);
    }
  };

  // Ask for confirmation via a toast action button (no native window.confirm).
  const confirmDeviceInstallToggle = (device: AssignedDevice, mode: 'install' | 'uninstall') => {
    if (!taskId) return;
    const verb = mode === 'install' ? 'Installed' : 'Uninstalled';
    const { dismiss } = toast({
      title: `Device ${verb}?`,
      description: `Mark "${device.name}" as ${mode === 'install' ? 'installed' : 'uninstalled'}.`,
      action: (
        <ToastAction
          altText={`${verb} ${device.name}`}
          onClick={() => {
            dismiss();
            void runDeviceInstallToggle(device, mode);
          }}
        >
          {verb}
        </ToastAction>
      ),
    });
  };

  const handleInstallDevice = (device: AssignedDevice) => confirmDeviceInstallToggle(device, 'install');
  const handleUninstallDevice = (device: AssignedDevice) => confirmDeviceInstallToggle(device, 'uninstall');

  const handleUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    console.log('handleUpload triggered');
    if (!e.target.files || e.target.files.length === 0) {
      console.log('No files selected');
      return;
    }
    const file = e.target.files[0];
    console.log('File selected:', file.name);
    setIsUploading(true);

    const orderId = currentTask?.order_id || currentTask?.process_instance_id || '';
    const vendorId = currentTask?.vendor_id || '';

    try {
      // Check if Paperless is connected
      const token = localStorage.getItem('paperless_token');
      console.log('Paperless connected:', paperlessConnected, 'Token exists:', !!token);
      
      if (token && paperlessConnected) {
        // Upload to Paperless-ngx
        const docTypeId = selectedDocType ? parseInt(selectedDocType) : undefined;
        console.log('Selected doc type ID:', docTypeId);
        
        // Find the draft tag
        const draftTag = paperlessTags.find(t => t.name === 'lifecycle-draft' || t.slug === 'lifecycle-draft');
        const tagIds = draftTag ? [draftTag.id] : [];
        console.log('Draft tag:', draftTag?.name, 'Tag IDs:', tagIds);

        // Get readable names for document title
        const taskName = currentTask.name || currentTask.title || 'Task Document';
        
        // Get order name - try multiple sources
        let orderName = currentTask.order_name || 
                        currentTask.external_id ||
                        currentTask.process_definition_key ||
                        currentTask.process_name;
        
        // If no order name from task, try fetching order details (non-blocking)
        if (!orderName && orderId) {
          try {
            console.log('Fetching order details for:', orderId);
            const orderDetails = await orderService.getOrderDetails(orderId);
            console.log('Order details response:', orderDetails);
            if (orderDetails && typeof orderDetails === 'object') {
              orderName = orderDetails.external_id || 
                          orderDetails.description ||
                          orderDetails.process_instances?.[0]?.process_definition_key;
            }
          } catch (orderError) {
            console.warn('Could not fetch order details:', orderError);
          }
        }
        
        // Final fallback to short order ID
        if (!orderName && orderId) {
          orderName = `Order-${orderId.substring(0, 8)}`;
        } else if (!orderName) {
          orderName = 'Order';
        }
        
        console.log('Using order name:', orderName);
        
        const docTypeName = paperlessDocTypes.find(dt => dt.id === docTypeId)?.name || '';
        
        // Create base title without version
        const baseTitle = docTypeName ? `${docTypeName} - ${taskName} (${orderName})` : `${taskName} (${orderName})`;
        
        // Count existing documents with same base title to determine version number
        let version = 1;
        try {
          const existingDocs = await paperlessService.getDocuments();
          const matchingDocs = (existingDocs.results ?? []).filter((d) => 
            d.title?.startsWith(baseTitle) || d.title === baseTitle
          );
          if (matchingDocs.length > 0) {
            // Find highest version number
            const versions = matchingDocs.map(d => {
              const match = d.title?.match(/v(\d+)$/);
              return match ? parseInt(match[1]) : 1;
            });
            version = Math.max(...versions) + 1;
          }
          console.log(`Found ${matchingDocs.length} existing documents, new version: ${version}`);
        } catch (e) {
          console.warn('Could not check existing versions:', e);
        }
        
        // Create title with version number
        // Format: "DocType - TaskName (OrderName) v1"
        // Example: "Blueprint - Task 1 (Fiber) (TEST-ORD-1001) v1"
        const title = `${baseTitle} v${version}`;
        console.log('Document title:', title);

        // Try to get custom fields, but continue without them if it fails
        let customFields: Record<number, string | number | boolean> = {};
        try {
          console.log('Getting custom field IDs...');
          const customFieldIds = await paperlessService.ensureCustomFieldsExist();
          console.log('Custom field IDs:', customFieldIds);
          
          // Build custom fields with task_id and order_id for filtering
          if (taskId) {
            customFields[customFieldIds.task_id] = taskId;
          }
          if (orderId) {
            customFields[customFieldIds.order_id] = orderId;
          }
          if (vendorId) {
            customFields[customFieldIds.vendor_id] = vendorId;
          }
          if (taskName) {
            customFields[customFieldIds.task_name] = taskName;
          }
          if (orderName) {
            customFields[customFieldIds.order_name] = orderName;
          }
        } catch (fieldError) {
          console.error('Failed to get custom fields, uploading without them:', fieldError);
        }

        console.log('Uploading document to Paperless...');
        await paperlessService.uploadDocument(file, {
          title,
          document_type: docTypeId,
          tags: tagIds,
        });
        console.log('Upload successful');

        toast({ 
          title: 'Success', 
          description: 'Document uploaded to Paperless-ngx. Processing...',
        });

        // Wait for Paperless to process the document (it processes asynchronously)
        // Poll until we find the document or timeout
        let documentId: number | null = null;
        const maxAttempts = 6;
        const fileName = file.name;
        
        for (let attempt = 0; attempt < maxAttempts; attempt++) {
          await new Promise(resolve => setTimeout(resolve, 2500));
          console.log(`Polling for document (attempt ${attempt + 1}/${maxAttempts})...`);
          
          // Get all documents and look for one matching our upload
          const allDocs = await paperlessService.getDocuments();
          const docRows = allDocs.results ?? [];
          console.log(`Found ${docRows.length} total documents`);

          // Look for document by title (exact or partial match) or by original filename
          const matchingDoc = docRows.find((d) => 
            d.title === title || 
            d.title?.includes(taskName) ||
            d.original_file_name === fileName
          );
          
          if (matchingDoc) {
            documentId = matchingDoc.id;
            console.log('Found document:', documentId, 'Title:', matchingDoc.title);
            break;
          }
        }

        // Apply custom fields if we found the document
        if (documentId && Object.keys(customFields).length > 0) {
          console.log('Applying custom fields to document:', documentId);
          try {
            const customFieldsArray = Object.entries(customFields).map(([fieldId, value]) => ({
              field: parseInt(fieldId),
              value,
            }));
            await paperlessService.updateDocumentCustomFields(documentId, customFieldsArray);
            console.log('Custom fields applied successfully');
          } catch (cfError) {
            console.error('Failed to apply custom fields:', cfError);
          }
        } else if (!documentId) {
          console.log('Document not found after polling, will appear on next refresh');
          toast({
            title: 'Processing',
            description: 'Document uploaded but still processing. Click refresh to check.',
          });
        }
        
        // Reload Paperless documents
        await loadPaperlessDocuments();
      } else {
        // Fallback to original task service upload
        const formData = new FormData();
        formData.append('file', file);

        const authHeaders = authService.getAuthHeaders();
        const { 'Content-Type': _, ...headersWithoutContentType } = authHeaders;
        const res = await fetch(`${API_CONFIG.TASK_SERVICE}/tasks/${taskId}/documents`, {
          method: 'POST',
          headers: headersWithoutContentType,
          body: formData,
        });

        if (!res.ok) throw new Error('Upload failed');

        toast({ title: 'Success', description: 'Document uploaded successfully' });
        refreshTask();
      }

      // Clean up input
      e.target.value = '';
    } catch (error) {
      console.error('Upload error:', error);
      const errorMessage = error instanceof Error ? error.message : 'Failed to upload document';
      toast({ title: 'Error', description: errorMessage, variant: 'destructive' });
    } finally {
      setIsUploading(false);
    }
  };

  const handleConnectPaperless = async () => {
    try {
      const token = typeof window !== 'undefined' ? localStorage.getItem('paperless_token') : null;
      if (token) {
        paperlessService.setToken(token);
        setPaperlessConnected(true);
        loadPaperlessDocuments();
        toast({ title: 'Connected', description: 'Using existing Paperless connection' });
        return;
      }
      const user = typeof sessionStorage !== 'undefined' ? sessionStorage.getItem('paperless_ui_username') : null;
      const pass = typeof sessionStorage !== 'undefined' ? sessionStorage.getItem('paperless_ui_password') : null;
      if (user && pass) {
        await paperlessService.authenticate(user, pass);
        setPaperlessConnected(true);
        loadPaperlessDocuments();
        toast({ title: 'Connected', description: 'Connected to Paperless-ngx' });
        return;
      }
      const envUser = process.env.NEXT_PUBLIC_PAPERLESS_USER || '';
      const envPass = process.env.NEXT_PUBLIC_PAPERLESS_PASSWORD || '';
      if (envUser && envPass) {
        await paperlessService.authenticate(envUser, envPass);
        setPaperlessConnected(true);
        loadPaperlessDocuments();
        toast({ title: 'Connected', description: 'Connected to Paperless-ngx' });
        return;
      }
      // Same path as Documents page: server obtains token via PAPERLESS_ADMIN_* env
      const res = await fetch('/api/paperless-ui/token', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: '{}',
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.token) {
        paperlessService.setToken(data.token);
        if (typeof window !== 'undefined') {
          localStorage.setItem('paperless_token', data.token);
        }
        setPaperlessConnected(true);
        loadPaperlessDocuments();
        toast({ title: 'Connected', description: 'Connected to Paperless-ngx' });
        return;
      }
      toast({
        title: 'Connect from Documents',
        description: 'Open Documents, connect to Paperless there, then return here.',
        variant: 'destructive',
      });
    } catch (error) {
      toast({ title: 'Error', description: 'Failed to connect to Paperless-ngx', variant: 'destructive' });
    }
  };

  const handleViewDocument = async (docId: number) => {
    const url = await paperlessService.getDocumentPreviewUrl(docId);
    window.open(url, '_blank');
  };

  const handleDownloadDocument = async (docId: number) => {
    const url = await paperlessService.getDocumentDownloadUrl(docId);
    window.open(url, '_blank');
  };

  const handleCompleteTask = async () => {
    setIsCompleting(true);
    try {
      const authHeaders = authService.getAuthHeaders();
      // FastAPI expects the dict directly as the body (not wrapped in {output_data: ...})
      const res = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}/complete?notes=${encodeURIComponent(comment)}`, {
        method: 'POST',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: JSON.stringify(
          showFaultyWarehouseReturn
            ? { evidence: { faulty_device_returned_to_warehouse: faultyReturned === 'yes' } }
            : {},
        ),
      });

      if (!res.ok) {
        const errText = await res.text();
        console.error('Complete task failed:', res.status, errText);
        let detail = 'Failed to complete task';
        try {
          const parsed = JSON.parse(errText);
          if (typeof parsed?.detail === 'string' && parsed.detail.trim()) detail = parsed.detail;
        } catch {
          /* keep default */
        }
        throw new Error(detail);
      }

      toast({ title: 'Success', description: 'Task marked as completed' });
      refreshTask();
    } catch (error) {
      console.error(error);
      toast({
        title: 'Error',
        description: error instanceof Error ? error.message : 'Failed to complete task',
        variant: 'destructive',
      });
    } finally {
      setIsCompleting(false);
    }
  };

  // Mock customer data if not present on task
  const customerDetails = currentTask.customer || {
    name: "Customer Name",
    phone: "+1 555-0123",
    email: "customer@example.com"
  };

  // Map task documents to attachments
  const attachments = currentTask.documents && Array.isArray(currentTask.documents)
    ? currentTask.documents.map((doc: any) => ({
      name: doc.name || doc.filename || "Document",
      type: doc.type || "PDF",
      url: doc.url
    }))
    : [];

  const getPriorityColor = (priority: string) => {
    switch (priority?.toLowerCase()) {
      case 'critical': return 'destructive';
      case 'urgent': return 'destructive';
      case 'high': return 'secondary';
      case 'medium': return 'outline';
      case 'low': return 'outline';
      default: return 'outline';
    }
  };

  const openFileNewTab = (url: string) => {
    if (url) window.open(url, '_blank');
  }

  const openTaskFileWithAuth = async (
    url?: string,
    options: { filename?: string; download?: boolean } = {},
  ) => {
    const resolvedUrl = resolveTaskFileUrl(url);
    if (!resolvedUrl) return;
    try {
      const response = await fetch(resolvedUrl, {
        headers: authService.getAuthHeaders(),
      });
      if (!response.ok) {
        throw new Error(`File request failed (${response.status})`);
      }
      const blob = await response.blob();
      const objectUrl = window.URL.createObjectURL(blob);
      if (options.download) {
        const link = document.createElement('a');
        link.href = objectUrl;
        link.download = options.filename || 'planning-document.pdf';
        document.body.appendChild(link);
        link.click();
        link.remove();
      } else {
        window.open(objectUrl, '_blank');
      }
      window.setTimeout(() => window.URL.revokeObjectURL(objectUrl), 60_000);
    } catch (error) {
      console.error('Failed to open planning document:', error);
      toast({
        title: 'Error',
        description: error instanceof Error ? error.message : 'Unable to open planning document',
        variant: 'destructive',
      });
    }
  };

  const resolveTaskFileUrl = (url?: string) => {
    if (!url) return '';
    if (/^https?:\/\//i.test(url)) return url;
    return `${API_CONFIG.TASK_SERVICE}${url.startsWith('/') ? url : `/${url}`}`;
  };

  const formatDate = (dateString: string) => {
    if (!dateString) return 'Not set';
    return new Date(dateString).toLocaleDateString('en-US', {
      year: 'numeric',
      month: 'short',
      day: 'numeric'
    });
  };

  const getTaskLocation = () => {
    if (!currentTask?.location) return null;
    if (typeof currentTask.location === 'string') return null;
    return {
      lat: currentTask.location.lat || currentTask.location.latitude,
      lng: currentTask.location.lng || currentTask.location.longitude
    };
  };

  const location = getTaskLocation();
  const hasLocation = location && location.lat && location.lng;
  const isAssigned = !!currentTask.assigned_technician_id;
  const hasNestedDialogOpen =
    isDeviceDialogOpen ||
    isAssignDialogOpen ||
    deviceDetails.open ||
    isFaultyDialogOpen ||
    isMaterialReserveOpen ||
    isMaterialUnreserveOpen ||
    materialDetails.open;
  const isTaskCompleted = currentTask.status === 'completed';
  const reservedMaterialQty = taskMaterials.reduce((sum, m) => sum + m.reservedQuantity, 0);
  const confirmedMaterialQty = taskMaterials.reduce((sum, m) => sum + m.confirmedQuantity, 0);

  // Nested dialogs (assign device / technician / device details) portal to <body>.
  // Without this guard, Radix treats their focus/clicks as "outside" and closes Task Details,
  // which unmounts the nested popup before it can be seen.
  const handleTaskDialogOpenChange = (open: boolean) => {
    if (!open && hasNestedDialogOpen) return;
    if (!open) onClose();
  };

  return (
    <Dialog open={isOpen} onOpenChange={handleTaskDialogOpenChange}>
      <DialogContent
        overlayClassName="z-[110]"
        className="z-[120] max-w-7xl sm:max-w-[90vw] max-h-[90vh] overflow-y-auto"
        aria-describedby={undefined}
        onPointerDownOutside={(e) => {
          if (hasNestedDialogOpen) e.preventDefault();
        }}
        onInteractOutside={(e) => {
          if (hasNestedDialogOpen) e.preventDefault();
        }}
        onFocusOutside={(e) => {
          if (hasNestedDialogOpen) e.preventDefault();
        }}
      >
          <DialogHeader className="pb-4">
            <DialogTitle className="text-2xl font-bold">Task Details</DialogTitle>
            <div className="text-sm text-muted-foreground">{taskId}</div>
          </DialogHeader>

          {/* Task Header Section */}
          <div className="mb-6">
            <div className="flex items-start justify-between flex-wrap gap-4 mb-4">
              <div>
                <h2 className="text-2xl font-bold mb-2">{currentTask.name}</h2>
                <div className="flex flex-wrap items-center gap-4 text-sm text-muted-foreground">
                  <div className="flex items-center space-x-2">
                    <MapPin className="h-4 w-4" />
                    <span>
                      {hasLocation ? `${location.lat}, ${location.lng}` : (typeof currentTask.location === 'string' ? currentTask.location : 'No location provided')}
                    </span>
                  </div>
                  <div className="flex items-center space-x-2">
                    <Calendar className="h-4 w-4" />
                    <span>Due: {formatDate(currentTask.due_date || currentTask.scheduled_end)}</span>
                  </div>
                  {currentTask.duration && (
                    <div className="flex items-center space-x-2">
                      <Clock className="h-4 w-4" />
                      <span>Estimated: {currentTask.duration} mins</span>
                    </div>
                  )}
                </div>
              </div>
              <div className="flex gap-2">
                <Badge variant={getPriorityColor(currentTask.priority || 'medium')} className="text-lg px-4 py-2">
                  {(currentTask.priority || 'medium').toUpperCase()}
                </Badge>
                <Badge variant={currentTask.status === 'completed' ? 'default' : (currentTask.status === 'pending' ? 'secondary' : 'secondary')} className={`text-lg px-4 py-2 ${currentTask.status === 'pending' ? 'bg-orange-100 text-orange-800 hover:bg-orange-200' : ''}`}>
                  {currentTask.status === 'assigned' ? 'Assigned' : currentTask.status === 'in_progress' ? 'In progress' : (currentTask.status || '').replace('_', ' ')}
                </Badge>
              </div>
            </div>
          </div>


          {/* Main Content Grid */}
          <div className="grid grid-cols-1 xl:grid-cols-3 gap-6">
            {/* Left Column - Task Info and Map */}
            <div className="xl:col-span-2 space-y-6">
              {/* Task Information */}
              <Card>
                <CardHeader className="pb-4">
                  <CardTitle className="text-xl">Task Information</CardTitle>
                </CardHeader>
                <CardContent className="space-y-3">
                  <div className="flex justify-between items-center">
                    <span className="text-muted-foreground">Status:</span>
                    <Badge variant={currentTask.status === 'pending' ? 'secondary' : 'outline'} className={currentTask.status === 'pending' ? "bg-orange-100 text-orange-800 hover:bg-orange-200" : "text-sm"}>
                      {currentTask.status === 'assigned' ? 'Assigned' : currentTask.status === 'in_progress' ? 'In progress' : (currentTask.status || '').replace('_', ' ')}
                    </Badge>
                  </div>
                  <div className="flex justify-between items-center">
                    <span className="text-muted-foreground">Type:</span>
                    <span className="text-sm">{(currentTask.type || currentTask.task_type) === 'user_task' ? 'Task' : (currentTask.type || currentTask.task_type || '—')}</span>
                  </div>
                  <div className="flex justify-between items-center">
                    <span className="text-muted-foreground">Process:</span>
                    <span className="text-sm">
                      {humanizeProcessKey(
                        currentTask.process_definition_key || currentTask.process_id,
                      ) || '—'}
                    </span>
                  </div>
                  <div className="flex justify-between items-center">
                    <span className="text-muted-foreground">Technician:</span>
                    <span className="text-sm font-medium">
                      {currentTask.assigned_technician_name ||
                        currentTask.technician_name ||
                        (currentTask.assigned_technician_id ? 'Loading…' : 'Unassigned')}
                    </span>
                  </div>
                  {assignmentEvents.length > 0 ? (
                    <div className="pt-2 border-t space-y-2">
                      <span className="text-muted-foreground text-sm">Assignment history</span>
                      <ul className="space-y-1.5 text-xs">
                        {assignmentEvents.slice(0, 5).map((evt) => (
                          <li key={evt._id || evt.id} className="rounded bg-muted/40 px-2 py-1.5">
                            <div className="font-medium capitalize">{evt.source || 'manual'}</div>
                            <div className="text-muted-foreground">
                              {formatTechnicianLabel(evt.from_technician_id || evt.fromTechnicianId)} →{' '}
                              {formatTechnicianLabel(evt.to_technician_id || evt.toTechnicianId)}
                            </div>
                            {evt.reason ? <div>{evt.reason}</div> : null}
                            {evt.created_at ? (
                              <div className="text-muted-foreground">
                                {new Date(evt.created_at).toLocaleString()}
                              </div>
                            ) : null}
                          </li>
                        ))}
                      </ul>
                    </div>
                  ) : null}
                  <div className="flex justify-between items-start gap-4">
                    <span className="text-muted-foreground whitespace-nowrap">
                      Device{assignedDevices.length > 1 ? `s (${assignedDevices.length})` : ''}:
                    </span>
                    {assignedDevices.length > 0 ? (
                      <div className="flex flex-col items-end gap-1 text-sm font-medium">
                        {assignedDevices.map((device) => (
                          <button
                            key={device.id || device.name}
                            type="button"
                            onClick={() =>
                              setDeviceDetails({ open: true, variant: 'detail', focusDeviceId: device.id })
                            }
                            className="flex items-center gap-1.5 text-right text-orange-600 hover:text-orange-700 hover:underline"
                            title="View device details"
                          >
                            <HardDrive className="h-3.5 w-3.5 flex-shrink-0 text-orange-500" />
                            {device.name}
                          </button>
                        ))}
                      </div>
                    ) : (
                      <span className="text-sm text-muted-foreground">None assigned</span>
                    )}
                  </div>
                  {showReserveMaterials && (
                    <div className="flex justify-between items-start gap-4">
                      <span className="text-muted-foreground whitespace-nowrap">
                        Material{taskMaterials.length > 1 ? `s (${taskMaterials.length})` : ''}:
                      </span>
                      {taskMaterials.length > 0 ? (
                        <div className="flex flex-col items-end gap-1 text-sm font-medium">
                          {taskMaterials.map((material) => (
                            <button
                              key={material.materialId}
                              type="button"
                              onClick={() =>
                                setMaterialDetails({
                                  open: true,
                                  variant: 'detail',
                                  focusMaterialId: material.materialId,
                                })
                              }
                              className="flex items-center gap-1.5 text-right text-orange-600 hover:text-orange-700 hover:underline"
                              title="View material details"
                            >
                              <Package className="h-3.5 w-3.5 flex-shrink-0 text-orange-500" />
                              {material.materialName} × {material.reservedQuantity + material.confirmedQuantity}
                            </button>
                          ))}
                        </div>
                      ) : (
                        <span className="text-sm text-muted-foreground">
                          {loadingMaterials ? 'Loading…' : 'None reserved'}
                        </span>
                      )}
                    </div>
                  )}
                  <div className="flex justify-between items-center gap-4">
                    <span className="text-muted-foreground">Planning Document:</span>
                    {planningDocument?.url ? (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-7 px-2 text-sm font-medium"
                        onClick={() => openTaskFileWithAuth(planningDocument.url)}
                      >
                        <FileText className="h-4 w-4 mr-1" />
                        View
                      </Button>
                    ) : (
                      <span className="text-sm">—</span>
                    )}
                  </div>
                </CardContent>
              </Card>

              {/* Map Section */}
              <Card>
                <CardContent className="p-6">
                  <div className="bg-gray-100 rounded-lg h-64 flex items-center justify-center relative overflow-hidden">
                    {hasLocation ? (
                      <iframe
                        width="100%"
                        height="100%"
                        frameBorder="0"
                        scrolling="no"
                        marginHeight={0}
                        marginWidth={0}
                        src={`https://www.openstreetmap.org/export/embed.html?bbox=${Number(location.lng) - 0.01},${Number(location.lat) - 0.01},${Number(location.lng) + 0.01},${Number(location.lat) + 0.01}&layer=mapnik&marker=${location.lat},${location.lng}`}
                        style={{ border: 0 }}
                      ></iframe>
                    ) : (
                      <div className="absolute inset-0 flex items-center justify-center">
                        <div className="relative w-full h-full bg-slate-100">
                          <div className="absolute top-1/2 left-1/2 transform -translate-x-1/2 -translate-y-1/2 z-10">
                            <MapPin className="h-8 w-8 text-orange-500 drop-shadow-md animate-bounce" />
                          </div>
                          <div className="absolute bottom-4 left-4 bg-white/80 p-2 rounded text-xs text-gray-500">
                            {currentTask.location ? 'Map data unavailable' : 'No location provided'}
                          </div>
                        </div>
                      </div>
                    )}
                  </div>
                </CardContent>
              </Card>

              <TaskVisionPanel
                taskId={taskId}
                taskDefinitionId={currentTask?.task_definition_id ?? currentTask?.taskDefinitionId}
                isOpen={isOpen}
                taskLocation={
                  hasLocation
                    ? { latitude: Number(location.lat), longitude: Number(location.lng) }
                    : undefined
                }
              />

              <TaskExternalTestResultsPanel taskId={taskId} isOpen={isOpen} />
            </div>

            {/* Right Column - Attachments, Completion, Action */}
            <div className="space-y-6">
              {/* Attachments Section */}
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center justify-between">
                    <span>Attachments & Work Evidence</span>
                    {paperlessConnected && (
                      <Badge variant="outline" className="bg-green-50 text-green-700 border-green-200">
                        <CheckCircle className="w-3 h-3 mr-1" />
                        Connected
                      </Badge>
                    )}
                  </CardTitle>
                </CardHeader>
                <CardContent className="p-6">
                  <Tabs defaultValue="attachments" className="w-full">
                    <TabsList className="mb-6 mt-0">
                      <TabsTrigger value="attachments" className="px-6 py-2">
                        Attachments ({attachments.length + paperlessDocs.length + (planningDocument ? 1 : 0)})
                      </TabsTrigger>
                      <TabsTrigger value="photos" className="px-6 py-2">Photos</TabsTrigger>
                    </TabsList>

                    <TabsContent value="attachments">
                      {planningDocument && (
                        <div className="mb-4">
                          <div className="text-xs text-muted-foreground uppercase tracking-wide mb-2 flex items-center gap-2">
                            <FileText className="h-3 w-3" />
                            Planning Document
                          </div>
                          <div className="border rounded-lg p-3 flex items-center justify-between hover:bg-gray-50 transition-colors gap-2">
                            <div className="flex items-center space-x-3 min-w-0 flex-1">
                              <FileText className="h-8 w-8 text-orange-500 flex-shrink-0" />
                              <div className="min-w-0">
                                <div className="font-medium text-sm truncate" title={planningDocument.filename}>
                                  {planningDocument.filename}
                                </div>
                                <div className="text-xs text-muted-foreground flex items-center gap-2 flex-wrap">
                                  <span>Approved PDF</span>
                                  {planningDocument.source && <span>{planningDocument.source}</span>}
                                </div>
                              </div>
                            </div>
                            <div className="flex gap-1 flex-shrink-0">
                              {planningDocument.url && (
                                <>
                                  <Button variant="ghost" size="sm" onClick={() => openTaskFileWithAuth(planningDocument.url)}>
                                    <Eye className="h-4 w-4" />
                                  </Button>
                                  <Button
                                    variant="ghost"
                                    size="sm"
                                    onClick={() => openTaskFileWithAuth(planningDocument.url, {
                                      download: true,
                                      filename: planningDocument.filename,
                                    })}
                                  >
                                    <Download className="h-4 w-4" />
                                  </Button>
                                </>
                              )}
                            </div>
                          </div>
                        </div>
                      )}

                      {/* Linked documents from external document service */}
                      {paperlessDocs.length > 0 && (
                        <div className="mb-4">
                          <div className="text-xs text-muted-foreground uppercase tracking-wide mb-2 flex items-center gap-2">
                            <FileText className="h-3 w-3" />
                            Linked Documents
                          </div>
                          <div className="grid grid-cols-1 gap-3">
                            {paperlessDocs.map((doc) => {
                              const docType = paperlessDocTypes.find((t) => t.id === doc.document_type);
                              const tagIds = Array.isArray(doc.tags) ? doc.tags : [];
                              const lifecycleTag = paperlessTags.find(
                                (t) => tagIds.includes(t.id) && t.name.startsWith('lifecycle-')
                              );
                              return (
                                <div
                                  key={doc.id}
                                  className="border rounded-lg p-3 flex items-center justify-between hover:bg-gray-50 transition-colors gap-2"
                                >
                                  <div className="flex items-center space-x-3 min-w-0 flex-1">
                                    <FileText className="h-8 w-8 text-blue-500 flex-shrink-0" />
                                    <div className="min-w-0">
                                      <div className="font-medium text-sm truncate" title={doc.title}>{doc.title}</div>
                                      <div className="text-xs text-muted-foreground flex items-center gap-2 flex-wrap">
                                        {docType && <span>{docType.name}</span>}
                                        {lifecycleTag && (
                                          <Badge 
                                            variant="secondary" 
                                            className="text-xs py-0"
                                            style={{ backgroundColor: lifecycleTag.color, color: lifecycleTag.text_color }}
                                          >
                                            {lifecycleTag.name.replace('lifecycle-', '')}
                                          </Badge>
                                        )}
                                      </div>
                                    </div>
                                  </div>
                                  <div className="flex gap-1 flex-shrink-0">
                                    <Button variant="ghost" size="sm" onClick={() => handleViewDocument(doc.id)}>
                                      <Eye className="h-4 w-4" />
                                    </Button>
                                    <Button variant="ghost" size="sm" onClick={() => handleDownloadDocument(doc.id)}>
                                      <Download className="h-4 w-4" />
                                    </Button>
                                  </div>
                                </div>
                              );
                            })}
                          </div>
                        </div>
                      )}

                      {/* Legacy Task Attachments */}
                      {attachments.length > 0 && (
                        <div className="mb-4">
                          <div className="text-xs text-muted-foreground uppercase tracking-wide mb-2">
                            Task Attachments
                          </div>
                          <div className="grid grid-cols-1 gap-3">
                            {attachments.map((attachment: any, index: number) => (
                              <div
                                key={index}
                                className="border rounded-lg p-3 flex items-center space-x-3 hover:bg-gray-50 cursor-pointer transition-colors"
                                onClick={() => openFileNewTab(attachment.url)}
                              >
                                <FileText className="h-8 w-8 text-orange-500" />
                                <div>
                                  <div className="font-medium text-sm">{attachment.name}</div>
                                  <div className="text-xs text-muted-foreground">{attachment.type}</div>
                                </div>
                              </div>
                            ))}
                          </div>
                        </div>
                      )}

                      {attachments.length === 0 && paperlessDocs.length === 0 && !planningDocument && (
                        <div className="text-center text-gray-500 py-6">No attachments</div>
                      )}

                      {/* Upload Section - Available for all non-completed tasks */}
                      {currentTask.status !== 'completed' && (
                        <div className="mt-4 pt-4 border-t space-y-3">
                          {!paperlessConnected && (
                            <div className="flex items-center justify-between p-3 bg-yellow-50 rounded-lg border border-yellow-200">
                              <span className="text-sm text-yellow-800">Connect to the document management service</span>
                              <Button size="sm" variant="outline" onClick={handleConnectPaperless}>
                                Connect
                              </Button>
                            </div>
                          )}

                          {paperlessConnected && paperlessDocTypes.length > 0 && (
                            <div className="flex items-center gap-2">
                              <span className="text-sm text-muted-foreground">Document Type:</span>
                              <Select value={selectedDocType} onValueChange={setSelectedDocType}>
                                <SelectTrigger className="w-[180px]">
                                  <SelectValue placeholder="Select type" />
                                </SelectTrigger>
                                <SelectContent>
                                  {paperlessDocTypes.map((type) => (
                                    <SelectItem key={type.id} value={type.id.toString()}>
                                      {type.name}
                                    </SelectItem>
                                  ))}
                                </SelectContent>
                              </Select>
                            </div>
                          )}

                          <div className="flex items-center gap-3">
                            <label className="cursor-pointer bg-white border border-gray-300 hover:bg-gray-50 text-gray-700 font-medium py-2 px-4 rounded inline-flex items-center">
                              <Upload className="h-4 w-4 mr-2" />
                              <span>Upload Document</span>
                              <input type="file" className="hidden" onChange={handleUpload} disabled={isUploading} />
                            </label>
                            {isUploading && (
                              <span className="text-sm text-gray-500 flex items-center gap-2">
                                <RefreshCw className="h-4 w-4 animate-spin" />
                                Uploading to {paperlessConnected ? 'document service' : 'task service'}...
                              </span>
                            )}
                            {paperlessConnected && (
                              <Button
                                variant="ghost"
                                size="sm"
                                onClick={() => {
                                  loadPaperlessDocuments();
                                  loadPlanningDocument();
                                }}
                                disabled={loadingPaperless || loadingPlanningDocument}
                              >
                                <RefreshCw className={`h-4 w-4 ${loadingPaperless || loadingPlanningDocument ? 'animate-spin' : ''}`} />
                              </Button>
                            )}
                          </div>
                        </div>
                      )}
                    </TabsContent>

                    <TabsContent value="photos">
                      {/* Show photo-type documents from external document service */}
                      {paperlessDocs.filter(d => {
                        const docType = paperlessDocTypes.find(t => t.id === d.document_type);
                        return docType?.name === 'Photo';
                      }).length > 0 ? (
                        <div className="grid grid-cols-2 gap-3">
                          {paperlessDocs.filter(d => {
                            const docType = paperlessDocTypes.find(t => t.id === d.document_type);
                            return docType?.name === 'Photo';
                          }).map((doc) => (
                            <div
                              key={doc.id}
                              className="border rounded-lg p-3 flex items-center space-x-3 hover:bg-gray-50 cursor-pointer"
                              onClick={() => handleViewDocument(doc.id)}
                            >
                              <FileText className="h-8 w-8 text-green-500" />
                              <div className="text-sm truncate">{doc.title}</div>
                            </div>
                          ))}
                        </div>
                      ) : (
                        <div className="text-center text-gray-500 py-6">No photos or videos</div>
                      )}
                    </TabsContent>
                  </Tabs>
                </CardContent>
              </Card>

              {/* Task Completion Section */}
              {isAssigned && currentTask.status !== 'completed' && (
                <Card>
                  <CardHeader>
                    <CardTitle>Task Completion</CardTitle>
                  </CardHeader>
                  <CardContent>
                    <div className="space-y-4">
                      <div>
                        <label className="block text-sm font-medium mb-1">Completion Notes</label>
                        <Textarea
                          placeholder="Enter details about the work performed..."
                          value={comment}
                          onChange={(e) => setComment(e.target.value)}
                          rows={4}
                        />
                      </div>
                      {showFaultyWarehouseReturn && (
                        <fieldset className="space-y-2">
                          <legend className="text-sm font-medium">Is Faulty Device returned to Warehouse?</legend>
                          <div className="flex gap-6">
                            {(['yes', 'no'] as const).map((option) => (
                              <label key={option} className="flex items-center gap-2 text-sm cursor-pointer">
                                <input
                                  type="radio"
                                  name="faulty-device-returned"
                                  value={option}
                                  checked={faultyReturned === option}
                                  onChange={() => setFaultyReturned(option)}
                                />
                                {option === 'yes' ? 'Yes' : 'No'}
                              </label>
                            ))}
                          </div>
                        </fieldset>
                      )}
                      <Button
                        onClick={handleCompleteTask}
                        className="w-full bg-green-600 hover:bg-green-700 text-white"
                        disabled={isCompleting}
                      >
                        {isCompleting ? 'Completing...' : (
                          <>
                            <CheckCircle className="mr-2 h-4 w-4" />
                            Complete Task
                          </>
                        )}
                      </Button>
                    </div>
                  </CardContent>
                </Card>
              )}

              {(() => {
                // Planning docs are app-visible only when the filename stem ends with _approved.
                const planning =
                  currentTask?.output_data?.planning
                  || currentTask?.outputData?.planning
                  || null;
                if (!planning || typeof planning !== 'object') return null;
                const planFilename =
                  planning?.documentFilename
                  || planning?.document_filename
                  || null;
                const stem = String(planFilename || '')
                  .split(/[/\\]/)
                  .pop()
                  ?.replace(/\.[^.]+$/, '')
                  || '';
                if (!stem.toLowerCase().endsWith('_approved')) return null;
                const planUrl =
                  planning?.documentUrl
                  || planning?.document_url
                  || planning?.planRef
                  || planning?.plan_ref
                  || null;
                if (!planUrl && !planFilename && !planning.planRef && !planning.bomRef) return null;
                return (
                  <Card>
                    <CardHeader>
                      <CardTitle>Planning documents</CardTitle>
                    </CardHeader>
                    <CardContent className="space-y-2 text-sm">
                      <div>
                        <div className="text-muted-foreground mb-1">Plan / BoM refs</div>
                        <div>
                          {[planning.planRef || planning.plan_ref, planning.bomRef || planning.bom_ref]
                            .filter(Boolean)
                            .join(' · ') || '—'}
                        </div>
                      </div>
                      {(planFilename || planUrl) && (
                        <div>
                          <div className="text-muted-foreground mb-1">Validated document</div>
                          {planUrl ? (
                            <a
                              href={String(planUrl)}
                              target="_blank"
                              rel="noreferrer"
                              className="text-blue-600 underline break-all"
                            >
                              {planFilename || String(planUrl)}
                            </a>
                          ) : (
                            <div>{planFilename}</div>
                          )}
                          {planning.nomenclatureValid === false || planning.nomenclature_valid === false ? (
                            <div className="text-amber-600 mt-1">Nomenclature validation failed</div>
                          ) : null}
                        </div>
                      )}
                      {(planning.documentProvider || planning.document_provider) && (
                        <div className="text-muted-foreground">
                          Provider: {planning.documentProvider || planning.document_provider}
                        </div>
                      )}
                    </CardContent>
                  </Card>
                );
              })()}

              {(() => {
                const evidence =
                  currentTask?.output_data?.evidence
                  || currentTask?.outputData?.evidence
                  || null;
                if (!evidence || typeof evidence !== 'object') return null;
                const serials = evidence.installed_serials || evidence.installedSerials || [];
                const materials = evidence.materials_used || evidence.materialsUsed || [];
                const tests = evidence.test_results || evidence.testResults || [];
                const ack = evidence.customer_acknowledgement || evidence.customerAcknowledgement;
                const faultyReturned =
                  evidence.faulty_device_returned_to_warehouse
                  ?? evidence.faultyDeviceReturnedToWarehouse;
                return (
                  <Card>
                    <CardHeader>
                      <CardTitle>Field evidence</CardTitle>
                    </CardHeader>
                    <CardContent className="space-y-3 text-sm">
                      <div>
                        <div className="text-muted-foreground mb-1">Installed serials</div>
                        <div>{Array.isArray(serials) && serials.length ? serials.join(', ') : '—'}</div>
                      </div>
                      <div>
                        <div className="text-muted-foreground mb-1">Materials used</div>
                        {Array.isArray(materials) && materials.length ? (
                          <ul className="list-disc pl-5 space-y-0.5">
                            {materials.map((m: any, i: number) => (
                              <li key={i}>
                                {(m.part_number || m.partNumber || 'item')} × {(m.quantity ?? 1)} {m.unit || 'ea'}
                              </li>
                            ))}
                          </ul>
                        ) : (
                          <div>—</div>
                        )}
                      </div>
                      <div>
                        <div className="text-muted-foreground mb-1">Test results</div>
                        {Array.isArray(tests) && tests.length ? (
                          <ul className="list-disc pl-5 space-y-0.5">
                            {tests.map((t: any, i: number) => (
                              <li key={i}>
                                {t.name}: {t.value ?? '—'} ({t.passed === false ? 'fail' : t.passed === true ? 'pass' : 'n/a'})
                              </li>
                            ))}
                          </ul>
                        ) : (
                          <div>—</div>
                        )}
                      </div>
                      <div>
                        <div className="text-muted-foreground mb-1">Customer acknowledgement</div>
                        <div>
                          {ack?.name
                            ? `${ack.name}${ack.signed_at || ack.signedAt ? ` · ${new Date(ack.signed_at || ack.signedAt).toLocaleString()}` : ''}`
                            : '—'}
                        </div>
                      </div>
                      {faultyReturned !== undefined && faultyReturned !== null && (
                        <div>
                          <div className="text-muted-foreground mb-1">Is Faulty Device returned to Warehouse?</div>
                          <div>{faultyReturned === true || faultyReturned === 'true' || faultyReturned === 'yes' ? 'Yes' : 'No'}</div>
                        </div>
                      )}
                    </CardContent>
                  </Card>
                );
              })()}

              {/* Faulty Devices Section */}
              {showFaultyDevices && (
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <AlertTriangle className="h-5 w-5 text-red-500" />
                    Faulty Device(s)
                    {faultyDevices.length > 0 && (
                      <Badge variant="outline" className="ml-1">{faultyDevices.length}</Badge>
                    )}
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  {loadingFaultyDevices ? (
                    <div className="flex items-center text-sm text-muted-foreground">
                      <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                      Loading faulty devices…
                    </div>
                  ) : faultyDevices.length > 0 ? (
                    <div className="space-y-3">
                      <div className="space-y-2">
                        {faultyDevices.map((device) => {
                          const isClearing = clearingFaultyId === device.id;
                          return (
                            <div
                              key={device.id}
                              className="flex items-center gap-3 rounded-lg border bg-red-50 border-red-200 p-3"
                            >
                              <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-white">
                                <AlertTriangle className="h-5 w-5 text-red-500" />
                              </div>
                              <div className="min-w-0 flex-1">
                                <button
                                  type="button"
                                  onClick={() =>
                                    setDeviceDetails({
                                      open: true,
                                      variant: 'detail',
                                      focusDeviceId: device.id,
                                      devices: [device],
                                      authoritative: true,
                                    })
                                  }
                                  className="flex items-center gap-1.5 text-left text-sm font-medium text-orange-600 hover:text-orange-700 hover:underline"
                                  title="View device details"
                                >
                                  <HardDrive className="h-3.5 w-3.5 flex-shrink-0 text-orange-500" />
                                  <span className="truncate">{device.name}</span>
                                </button>
                                <div className="text-xs text-muted-foreground truncate">
                                  {device.faultReason}
                                  {device.serialNumber ? ` · SN ${device.serialNumber}` : ''}
                                </div>
                              </div>
                              {currentTask.status !== 'completed' && (
                                <Button
                                  type="button"
                                  variant="ghost"
                                  size="sm"
                                  className="text-red-600 hover:text-red-700 hover:bg-red-100"
                                  onClick={(e) => {
                                    e.preventDefault();
                                    e.stopPropagation();
                                    void handleClearFaultyDevice(device.id);
                                  }}
                                  disabled={isClearing}
                                  aria-label={`Remove faulty device ${device.name}`}
                                  title="Clear fault and return the device to ASSIGNED"
                                >
                                  {isClearing ? <RefreshCw className="h-4 w-4 animate-spin" /> : <X className="h-4 w-4" />}
                                </Button>
                              )}
                            </div>
                          );
                        })}
                      </div>
                      {currentTask.status !== 'completed' && (
                        <Button
                          variant="outline"
                          className="w-full"
                          onClick={(e) => {
                            e.stopPropagation();
                            setIsFaultyDialogOpen(true);
                          }}
                        >
                          <AlertTriangle className="h-4 w-4 mr-2" />
                          Mark Device(s) Faulty
                        </Button>
                      )}
                    </div>
                  ) : (
                    <div className="space-y-3">
                      <p className="text-sm text-muted-foreground">No devices have been marked faulty on this task.</p>
                      {currentTask.status !== 'completed' && (
                        <Button
                          variant="outline"
                          className="w-full"
                          onClick={(e) => {
                            e.stopPropagation();
                            setIsFaultyDialogOpen(true);
                          }}
                        >
                          <AlertTriangle className="h-4 w-4 mr-2" />
                          Mark Device(s) Faulty
                        </Button>
                      )}
                    </div>
                  )}
                </CardContent>
              </Card>
              )}

              {/* Inventory Device Section */}
              {showInventoryDevices && (
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <HardDrive className="h-5 w-5 text-orange-500" />
                    Inventory Devices
                    {assignedDevices.length > 0 && (
                      <Badge variant="outline" className="ml-1">{assignedDevices.length}</Badge>
                    )}
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  {assignedDevices.length > 0 ? (
                    <div className="space-y-3">
                      <div className="space-y-2">
                        {assignedDevices.map((device) => {
                          const isRemoving = removingDeviceId === device.id;
                          const isTogglingInstall = installingDeviceId === device.id;
                          const installed = isDeviceInstalled(device);
                          return (
                            <div
                              key={device.id || device.name}
                              className="flex items-center gap-3 rounded-lg border bg-orange-50 border-orange-200 p-3"
                            >
                              <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-white">
                                <HardDrive className="h-5 w-5 text-orange-500" />
                              </div>
                              <div className="min-w-0 flex-1">
                                <div className="font-medium text-sm truncate">{device.name}</div>
                                <div className="text-xs text-muted-foreground truncate flex items-center gap-1.5">
                                  {device.id && <span>ID: {device.id}</span>}
                                  {device.resourceStatus && (
                                    <Badge
                                      variant="outline"
                                      className={`py-0 text-[10px] ${installed ? 'bg-green-50 text-green-700 border-green-200' : 'bg-amber-50 text-amber-700 border-amber-200'}`}
                                    >
                                      {device.resourceStatus}
                                    </Badge>
                                  )}
                                </div>
                              </div>
                              {currentTask.status !== 'completed' && (
                                <div className="flex flex-shrink-0 items-center gap-1">
                                  <Button
                                    variant="outline"
                                    size="sm"
                                    className={installed
                                      ? 'text-amber-700 border-amber-300 hover:bg-amber-50 hover:text-amber-800'
                                      : 'text-green-700 border-green-300 hover:bg-green-50 hover:text-green-800'}
                                    onClick={() =>
                                      installed ? handleUninstallDevice(device) : handleInstallDevice(device)
                                    }
                                    disabled={isTogglingInstall || isRemoving || isRemovingAllDevices || installingDeviceId !== null}
                                    aria-label={`${installed ? 'Uninstall' : 'Install'} ${device.name}`}
                                  >
                                    {isTogglingInstall ? (
                                      <RefreshCw className="h-4 w-4 animate-spin" />
                                    ) : installed ? (
                                      <>
                                        <Undo2 className="h-4 w-4 mr-1" />
                                        Uninstall
                                      </>
                                    ) : (
                                      <>
                                        <Wrench className="h-4 w-4 mr-1" />
                                        Install
                                      </>
                                    )}
                                  </Button>
                                  {/* Disable Unassign when the device is Installed. */}
                                  <Button
                                    variant="ghost"
                                    size="sm"
                                    className="text-red-600 hover:text-red-700 hover:bg-red-100"
                                    onClick={() => handleRemoveDevice(device.id)}
                                    disabled={installed || isRemoving || isRemovingAllDevices || isTogglingInstall}
                                    aria-label={`Unassign ${device.name}`}
                                    title={installed ? 'Unassign is unavailable while the device is installed' : undefined}
                                  >
                                    {isRemoving ? <RefreshCw className="h-4 w-4 animate-spin" /> : <X className="h-4 w-4" />}
                                  </Button>
                                </div>
                              )}
                            </div>
                          );
                        })}
                      </div>
                      <Button
                        variant="outline"
                        size="sm"
                        className="w-full"
                        onClick={() => setDeviceDetails({ open: true, variant: 'table' })}
                      >
                        <Eye className="h-4 w-4 mr-2" />
                        Show Devices Details
                      </Button>
                      {currentTask.status !== 'completed' && (
                        <div className="flex gap-2">
                          <Button
                            variant="outline"
                            size="sm"
                            className="flex-1"
                            onClick={(e) => {
                              e.stopPropagation();
                              setIsDeviceDialogOpen(true);
                            }}
                          >
                            <HardDrive className="h-4 w-4 mr-2" />
                            Add Devices
                          </Button>
                          <Button
                            variant="ghost"
                            size="sm"
                            className="text-red-600 hover:text-red-700 hover:bg-red-50"
                            onClick={handleRemoveAllDevices}
                            disabled={isRemovingAllDevices || removingDeviceId !== null || hasInstalledDevice}
                            title={
                              hasInstalledDevice
                                ? 'Remove All is unavailable while any device is installed'
                                : undefined
                            }
                          >
                            {isRemovingAllDevices ? (
                              <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                            ) : (
                              <X className="h-4 w-4 mr-2" />
                            )}
                            Remove All
                          </Button>
                        </div>
                      )}
                    </div>
                  ) : (
                    <div className="space-y-3">
                      <p className="text-sm text-muted-foreground">No inventory devices are assigned to this task.</p>
                      {currentTask.status !== 'completed' && (
                        <Button
                          variant="outline"
                          className="w-full"
                          onClick={(e) => {
                            e.stopPropagation();
                            setIsDeviceDialogOpen(true);
                          }}
                        >
                          <HardDrive className="h-4 w-4 mr-2" />
                          Assign Devices
                        </Button>
                      )}
                    </div>
                  )}
                </CardContent>
              </Card>
              )}

              {/* Reserve Materials Section */}
              {showReserveMaterials && (
              <Card>
                <CardHeader>
                  <CardTitle className="flex items-center gap-2">
                    <Package className="h-5 w-5 text-orange-500" />
                    Reserve Materials
                    {taskMaterials.length > 0 && (
                      <Badge variant="outline" className="ml-1">{taskMaterials.length}</Badge>
                    )}
                  </CardTitle>
                </CardHeader>
                <CardContent>
                  {loadingMaterials && taskMaterials.length === 0 ? (
                    <div className="flex items-center text-sm text-muted-foreground">
                      <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                      Loading materials…
                    </div>
                  ) : (
                    <div className="space-y-3">
                      {taskMaterials.length > 0 ? (
                        <div className="space-y-2">
                          {taskMaterials.map((material) => (
                            <div
                              key={material.materialId}
                              className="flex items-center gap-3 rounded-lg border bg-orange-50 border-orange-200 p-3"
                            >
                              <div className="flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-md bg-white">
                                <Package className="h-5 w-5 text-orange-500" />
                              </div>
                              <div className="min-w-0 flex-1">
                                <button
                                  type="button"
                                  className="block max-w-full truncate text-left text-sm font-medium text-orange-600 hover:text-orange-700 hover:underline"
                                  onClick={() =>
                                    setMaterialDetails({ open: true, variant: 'detail', focusMaterialId: material.materialId })
                                  }
                                  title="View material details"
                                >
                                  {material.materialName}
                                </button>
                                <div className="text-xs text-muted-foreground truncate">
                                  {[
                                    `ID: ${material.materialId}`,
                                    material.packSize,
                                    `Reserved: ${material.reservedQuantity}`,
                                    material.confirmedQuantity > 0 ? `Confirmed: ${material.confirmedQuantity}` : null,
                                  ].filter(Boolean).join(' · ')}
                                </div>
                              </div>
                              <Badge variant="outline" className={`py-0 text-[10px] ${materialStatusClass(material.status)}`}>
                                {materialStatusLabel(material.status)}
                              </Badge>
                            </div>
                          ))}
                        </div>
                      ) : (
                        <p className="text-sm text-muted-foreground">No materials are reserved for this task.</p>
                      )}

                      {taskMaterials.length > 0 && (
                        <Button
                          variant="outline"
                          size="sm"
                          className="w-full"
                          onClick={() => setMaterialDetails({ open: true, variant: 'table' })}
                        >
                          <Eye className="h-4 w-4 mr-2" />
                          Show Material(s) Details
                        </Button>
                      )}

                      <div className="grid grid-cols-2 gap-2">
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={(e) => {
                            e.stopPropagation();
                            setIsMaterialReserveOpen(true);
                          }}
                          disabled={isTaskCompleted || materialAction !== null}
                        >
                          <Package className="h-4 w-4 mr-2" />
                          {taskMaterials.length > 0 ? 'Add Materials' : 'Search & Reserve'}
                        </Button>
                        <Button
                          variant="outline"
                          size="sm"
                          onClick={() => setIsMaterialUnreserveOpen(true)}
                          disabled={isTaskCompleted || materialAction !== null || reservedMaterialQty === 0}
                        >
                          <Undo2 className="h-4 w-4 mr-2" />
                          Unreserve
                        </Button>
                        <Button
                          variant="ghost"
                          size="sm"
                          className="text-red-600 hover:text-red-700 hover:bg-red-50"
                          onClick={() => handleMaterialAction('unreserve-all')}
                          disabled={isTaskCompleted || materialAction !== null || reservedMaterialQty === 0}
                        >
                          {materialAction === 'unreserve-all' ? (
                            <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                          ) : (
                            <X className="h-4 w-4 mr-2" />
                          )}
                          Unreserve All
                        </Button>
                        <Button
                          size="sm"
                          className="bg-green-600 hover:bg-green-700 text-white"
                          onClick={() => handleMaterialAction('confirm')}
                          disabled={isTaskCompleted || materialAction !== null || reservedMaterialQty === 0}
                          title="Confirm the reservation of all reserved materials"
                        >
                          {materialAction === 'confirm' ? (
                            <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                          ) : (
                            <CheckCircle2 className="h-4 w-4 mr-2" />
                          )}
                          Confirm
                        </Button>
                        {confirmedMaterialQty > 0 && (
                          <Button
                            variant="outline"
                            size="sm"
                            className="col-span-2 text-amber-700 border-amber-300 hover:bg-amber-50 hover:text-amber-800"
                            onClick={() => handleMaterialAction('release')}
                            disabled={isTaskCompleted || materialAction !== null}
                            title="Roll confirmed materials back to Reserved"
                          >
                            {materialAction === 'release' ? (
                              <RefreshCw className="h-4 w-4 mr-2 animate-spin" />
                            ) : (
                              <RotateCcw className="h-4 w-4 mr-2" />
                            )}
                            Release
                          </Button>
                        )}
                      </div>
                    </div>
                  )}
                </CardContent>
              </Card>
              )}
              {currentTask.status !== 'completed' && (
                <div className="pt-2">
                  <Button
                    className="w-full bg-orange-500 hover:bg-orange-600 text-white py-6 text-lg font-semibold"
                    onClick={() => setIsAssignDialogOpen(true)}
                  >
                    {currentTask.assigned_technician_id ? 'Reassign Technician' : 'Assign Technician'}
                  </Button>
                </div>
              )}
            </div>
          </div>

          {/* Keep nested dialogs inside this Dialog tree so Radix treats them as stacked, not "outside". */}
          <TechnicianAssignmentDialog
            isOpen={isAssignDialogOpen}
            onClose={() => setIsAssignDialogOpen(false)}
            taskId={taskId}
            requiredSkills={currentTask.required_skills || []}
            location={location || undefined}
            onAssignSuccess={handleAssignSuccess}
          />

          {showInventoryDevices && (
            <InventoryDeviceDialog
              isOpen={isDeviceDialogOpen}
              onClose={() => setIsDeviceDialogOpen(false)}
              taskId={taskId}
              currentDevices={assignedDevices}
              defaultCity={deriveTaskCity(currentTask)}
              onAssigned={handleDevicesAssigned}
            />
          )}

          {showFaultyDevices && (
            <FaultyDeviceDialog
              isOpen={isFaultyDialogOpen}
              onClose={() => setIsFaultyDialogOpen(false)}
              taskId={taskId}
              currentDeviceIds={faultyDevices.map((d) => d.id)}
              onMarked={(device) => setFaultyDevices((prev) => [...prev.filter((d) => d.id !== device.id), device])}
            />
          )}

          {showReserveMaterials && (
            <>
              <MaterialReserveDialog
                isOpen={isMaterialReserveOpen}
                onClose={() => setIsMaterialReserveOpen(false)}
                taskId={taskId}
                currentMaterials={taskMaterials}
                onReserved={applyTaskMaterials}
                defaultCity={deriveTaskCity(currentTask)}
              />
              <MaterialUnreserveDialog
                isOpen={isMaterialUnreserveOpen}
                onClose={() => setIsMaterialUnreserveOpen(false)}
                taskId={taskId}
                materials={taskMaterials}
                onUnreserved={applyTaskMaterials}
              />
              <MaterialDetailsDialog
                isOpen={materialDetails.open}
                onClose={() => setMaterialDetails((s) => ({ ...s, open: false }))}
                taskId={taskId}
                variant={materialDetails.variant}
                focusMaterialId={materialDetails.focusMaterialId}
                materials={taskMaterials}
              />
            </>
          )}

          <DeviceDetailsDialog
            isOpen={deviceDetails.open}
            onClose={() => setDeviceDetails((s) => ({ ...s, open: false, authoritative: false, devices: undefined }))}
            taskId={taskId}
            variant={deviceDetails.variant}
            focusDeviceId={deviceDetails.focusDeviceId}
            devices={deviceDetails.authoritative ? (deviceDetails.devices ?? []) : assignedDevices}
            authoritative={deviceDetails.authoritative}
          />
        </DialogContent>
      </Dialog>
  );
};

export default TaskDetailsModal;
