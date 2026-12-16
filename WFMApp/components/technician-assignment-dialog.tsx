
"use client"

import React, { useState, useEffect } from 'react';
import { Dialog, DialogContent, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Button } from '@/components/ui/button';
import { Badge } from '@/components/ui/badge';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { API_CONFIG } from '@/lib/api';
import { authService } from '@/lib/auth-service';
import { Loader2, AlertCircle } from 'lucide-react';
import { useToast } from '@/components/ui/use-toast';
import { Textarea } from '@/components/ui/textarea';
import { Label } from '@/components/ui/label';

interface TechnicianMatch {
    id: string;
    name: string;
    vendor_name?: string;
    lead_name?: string;
    distance_km?: number;
    skills: string[];
    status: string;
}

interface Vendor {
    id: string;
    name: string;
}

interface Lead {
    id: string;
    name: string;
    managed_technicians: string[];
}

interface AssignmentResponse {
    task_id: string;
    technician_id: string;
    lead_id: string | null;
    assigned_at: string;
    notes?: string;
}

interface Technician {
    id: string;
    name: string;
    status: string;
    skills: string[];
    current_task_count: number;
}

interface Props {
    isOpen: boolean;
    onClose: () => void;
    taskId: string;
    requiredSkills: string[];
    location?: { lat: number; lng: number };
    onAssignSuccess: () => void;
}

/** Normalize an API object so it always has an `id` string field.
 *  Legacy responses may use `_id` (24-char hex) instead of `id`. */
function normalizeId<T extends Record<string, any>>(obj: T, index: number): T & { id: string } {
    const id = obj.id || obj._id || `item_${index}`;
    return { ...obj, id: String(id) };
}

export function TechnicianAssignmentDialog({ isOpen, onClose, taskId, requiredSkills, location, onAssignSuccess }: Props) {
    // Optimal Match State
    const [recommendedTechs, setRecommendedTechs] = useState<TechnicianMatch[]>([]);
    const [loadingRecommended, setLoadingRecommended] = useState(false);

    // Manual Assignment State
    const [vendors, setVendors] = useState<Vendor[]>([]);
    const [selectedVendorId, setSelectedVendorId] = useState<string>('');
    const [vendorTechs, setVendorTechs] = useState<Technician[]>([]);
    const [vendorLeads, setVendorLeads] = useState<Lead[]>([]);
    const [loadingVendorData, setLoadingVendorData] = useState(false);

    const [assigningId, setAssigningId] = useState<string | null>(null);
    const [assignmentReason, setAssignmentReason] = useState('');
    const { toast } = useToast();

    useEffect(() => {
        if (isOpen) {
            fetchRecommended();
            fetchVendors();
            setAssignmentReason('');
        }
    }, [isOpen]);

    useEffect(() => {
        if (selectedVendorId) {
            fetchVendorData(selectedVendorId);
        } else {
            setVendorTechs([]);
            setVendorLeads([]);
        }
    }, [selectedVendorId]);

    const fetchRecommended = async () => {
        setLoadingRecommended(true);
        try {
            const authHeaders = authService.getAuthHeaders();
            const params = new URLSearchParams();
            requiredSkills.forEach(s => params.append('skills', s));
            if (location && Number(location.lat) && Number(location.lng)) {
                params.append('lat', location.lat.toString());
                params.append('lng', location.lng.toString());
                // Planners work remotely — widen radius so Chicago-seeded planners still match
                const planningOnly =
                    requiredSkills.length > 0 &&
                    requiredSkills.every(
                        (s) =>
                            ['network_planner', 'planning_manager'].includes(
                                String(s).trim().toLowerCase()
                            )
                    );
                params.append('radius_km', planningOnly ? '5000' : '50');
            }

            const res = await fetch(`${API_CONFIG.VENDOR_SERVICE}/technicians/available?${params.toString()}`, {
                headers: authHeaders,
            });
            if (!res.ok) throw new Error('Failed to fetch recommended technicians');
            const data = await res.json();
            // Normalize to ensure each item has a valid `id`
            const normalized: TechnicianMatch[] = (Array.isArray(data) ? data : []).map(
                (item: any, idx: number) => normalizeId(item, idx)
            );
            setRecommendedTechs(normalized);
        } catch (error) {
            console.error(error);
            toast({ title: 'Error', description: 'Could not fetch recommendations', variant: 'destructive' });
        } finally {
            setLoadingRecommended(false);
        }
    };

    const fetchVendors = async () => {
        try {
            const authHeaders = authService.getAuthHeaders();
            const res = await fetch(`${API_CONFIG.VENDOR_SERVICE}/vendors?limit=100`, {
                headers: authHeaders,
            });
            if (!res.ok) throw new Error('Failed to fetch vendors');
            const data = await res.json();
            // API returns a plain array of VendorResponse objects
            const rawList: any[] = Array.isArray(data) ? data : (data.vendors ?? []);
            const normalized: Vendor[] = rawList.map((v: any, idx: number) => {
                const norm = normalizeId(v, idx);
                return { id: norm.id, name: norm.name || 'Unknown Vendor' };
            });
            setVendors(normalized);
        } catch (error) {
            console.error(error);
        }
    };

    const fetchVendorData = async (vendorId: string) => {
        setLoadingVendorData(true);
        try {
            const authHeaders = authService.getAuthHeaders();
            const [techRes, leadRes] = await Promise.all([
                fetch(`${API_CONFIG.VENDOR_SERVICE}/vendors/${vendorId}/technicians`, {
                    headers: authHeaders,
                }),
                fetch(`${API_CONFIG.VENDOR_SERVICE}/vendors/${vendorId}/leads`, {
                    headers: authHeaders,
                })
            ]);

            if (techRes.ok) {
                const techData = await techRes.json();
                const rawTechs: any[] = Array.isArray(techData) ? techData : [];
                setVendorTechs(rawTechs.map((t: any, idx: number) => normalizeId(t, idx)));
            } else {
                setVendorTechs([]);
            }

            if (leadRes.ok) {
                const leadData = await leadRes.json();
                const rawLeads: any[] = Array.isArray(leadData) ? leadData : [];
                setVendorLeads(rawLeads.map((l: any, idx: number) => normalizeId(l, idx)));
            } else {
                setVendorLeads([]);
            }
        } catch (error) {
            console.error(error);
            toast({ title: 'Error', description: 'Failed to fetch vendor data', variant: 'destructive' });
        } finally {
            setLoadingVendorData(false);
        }
    };

    const handleAssign = async (techId: string) => {
        const reason = assignmentReason.trim();
        if (!reason) {
            toast({
                title: 'Reason required',
                description: 'Enter a reason before assigning or overriding a technician.',
                variant: 'destructive',
            });
            return;
        }

        setAssigningId(techId);
        try {
            const authHeaders = authService.getAuthHeaders();

            // 1. Reserve Technician in Vendor Service
            const vendorRes = await fetch(`${API_CONFIG.VENDOR_SERVICE}/tasks/${taskId}/assign?technician_id=${techId}`, {
                method: 'POST',
                headers: authHeaders,
            });

            if (!vendorRes.ok) {
                const err = await vendorRes.json();
                throw new Error(err.detail || 'Assignment failed in Vendor Service');
            }

            const assignment: AssignmentResponse = await vendorRes.json();
            const leadId = assignment.lead_id;

            // 2. Update Task in Process Service (records assignment audit trail)
            const processRes = await fetch(`${API_CONFIG.PROCESS_SERVICE}/task-instances/${taskId}`, {
                method: 'PUT',
                headers: { ...authHeaders, 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    assigned_technician_id: techId,
                    assigned_lead_id: leadId,
                    status: 'assigned',
                    assignment_reason: reason,
                    assignment_source: 'manual',
                    assignment_actor: 'dispatcher',
                })
            });

            if (!processRes.ok) {
                const errBody = await processRes.json().catch(() => null);
                throw new Error(errBody?.detail || errBody?.title || `Failed to update task (${processRes.status})`);
            }

            toast({ title: 'Success', description: 'Technician assigned successfully' });
            onAssignSuccess();
            onClose();
        } catch (error: any) {
            console.error(error);
            toast({ title: 'Error', description: error.message || 'Failed to assign technician', variant: 'destructive' });
        } finally {
            setAssigningId(null);
        }
    };

    const getLeadForTech = (techId: string) => {
        const lead = vendorLeads.find(l => l.managed_technicians?.includes(techId));
        return lead ? lead.name : '-';
    };

    return (
        <Dialog open={isOpen} onOpenChange={(open) => { if (!open) onClose(); }}>
            <DialogContent
                overlayClassName="z-[130]"
                className="z-[140] max-w-6xl w-full"
                style={{ maxHeight: '92vh', display: 'flex', flexDirection: 'column' }}
            >

                <DialogHeader className="shrink-0">
                    <DialogTitle>Assign Technician</DialogTitle>
                </DialogHeader>

                <div className="overflow-y-auto flex-1 space-y-6 pr-1 pt-2">

                    <div className="space-y-2">
                        <Label htmlFor="assignment-reason">Assignment reason (required)</Label>
                        <Textarea
                            id="assignment-reason"
                            value={assignmentReason}
                            onChange={(e) => setAssignmentReason(e.target.value)}
                            placeholder="Why is this technician being assigned or overridden?"
                            rows={2}
                        />
                    </div>

                    {/* Recommended Section */}
                    <div className="space-y-3">
                        <h3 className="text-lg font-semibold flex items-center gap-2">
                            Recommended Matches
                            {recommendedTechs.length > 0 && <Badge variant="secondary">{recommendedTechs.length}</Badge>}
                        </h3>

                        {loadingRecommended ? (
                            <div className="flex justify-center p-8"><Loader2 className="h-6 w-6 animate-spin" /></div>
                        ) : recommendedTechs.length === 0 ? (
                            <Alert variant="destructive">
                                <AlertCircle className="h-4 w-4" />
                                <AlertTitle>No Matches Found</AlertTitle>
                                <AlertDescription>
                                    No technicians found matching skills and location criteria. Please use manual assignment below.
                                </AlertDescription>
                            </Alert>
                        ) : (
                            <div className="rounded-md border overflow-hidden">
                                <div className="overflow-x-auto">
                                    <table className="w-full text-sm">
                                        <thead className="bg-muted/50">
                                            <tr className="border-b">
                                                <th className="text-left font-medium px-4 py-3 min-w-[140px]">Technician</th>
                                                <th className="text-left font-medium px-4 py-3 min-w-[130px]">Vendor</th>
                                                <th className="text-left font-medium px-4 py-3 min-w-[110px]">Manager</th>
                                                <th className="text-left font-medium px-4 py-3 min-w-[90px]">Distance</th>
                                                <th className="text-left font-medium px-4 py-3 min-w-[140px]">Skills</th>
                                                <th className="text-left font-medium px-4 py-3 min-w-[80px]">Action</th>
                                            </tr>
                                        </thead>
                                        <tbody>
                                            {recommendedTechs.map((tech, idx) => (
                                                <tr key={tech.id || `rec-tech-${idx}`} className="border-b last:border-0 hover:bg-muted/30 transition-colors">
                                                    <td className="px-4 py-3 font-medium whitespace-nowrap">{tech.name}</td>
                                                    <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">{tech.vendor_name || '—'}</td>
                                                    <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">{tech.lead_name || '—'}</td>
                                                    <td className="px-4 py-3 whitespace-nowrap">
                                                        {tech.distance_km != null ? `${tech.distance_km.toFixed(1)} km` : '—'}
                                                    </td>
                                                    <td className="px-4 py-3">
                                                        <div className="flex flex-wrap gap-1">
                                                            {(tech.skills || []).slice(0, 3).map((s, si) => (
                                                                <Badge key={`${tech.id}-skill-${si}`} variant="outline" className="text-[10px] whitespace-nowrap">{s}</Badge>
                                                            ))}
                                                            {(tech.skills || []).length > 3 && (
                                                                <Badge variant="secondary" className="text-[10px]">+{tech.skills.length - 3}</Badge>
                                                            )}
                                                        </div>
                                                    </td>
                                                    <td className="px-4 py-3">
                                                        <Button size="sm" onClick={() => handleAssign(tech.id)} disabled={!!assigningId} className="whitespace-nowrap">
                                                            {assigningId === tech.id ? <Loader2 className="h-4 w-4 animate-spin" /> : 'Assign'}
                                                        </Button>
                                                    </td>
                                                </tr>
                                            ))}
                                        </tbody>
                                    </table>
                                </div>
                            </div>
                        )}
                    </div>

                    <div className="border-t pt-4 space-y-4">
                        <h3 className="text-lg font-semibold">Manual Assignment by Vendor</h3>
                        <div className="w-full max-w-sm">
                            <label className="text-sm text-muted-foreground mb-1 block">Select Vendor</label>
                            <Select value={selectedVendorId} onValueChange={setSelectedVendorId}>
                                <SelectTrigger>
                                    <SelectValue placeholder="Select a vendor..." />
                                </SelectTrigger>
                                <SelectContent>
                                    {vendors.map((v, idx) => (
                                        <SelectItem key={v.id || `vendor-${idx}`} value={v.id}>
                                            {v.name}
                                        </SelectItem>
                                    ))}
                                </SelectContent>
                            </Select>
                        </div>

                        {selectedVendorId && (
                            <div className="space-y-2">
                                {loadingVendorData ? (
                                    <div className="flex justify-center p-8"><Loader2 className="h-6 w-6 animate-spin" /></div>
                                ) : vendorTechs.length === 0 ? (
                                    <div className="text-center p-8 text-muted-foreground bg-gray-50 rounded-lg">No technicians found for this vendor.</div>
                                ) : (
                                    <div className="rounded-md border overflow-hidden">
                                        <div className="overflow-x-auto">
                                            <table className="w-full text-sm">
                                                <thead className="bg-muted/50">
                                                    <tr className="border-b">
                                                        <th className="text-left font-medium px-4 py-3 min-w-[140px]">Technician</th>
                                                        <th className="text-left font-medium px-4 py-3 min-w-[130px]">Manager (Lead)</th>
                                                        <th className="text-left font-medium px-4 py-3 min-w-[90px]">Status</th>
                                                        <th className="text-left font-medium px-4 py-3 min-w-[140px]">Skills</th>
                                                        <th className="text-left font-medium px-4 py-3 min-w-[80px]">Action</th>
                                                    </tr>
                                                </thead>
                                                <tbody>
                                                    {vendorTechs.map((tech, idx) => (
                                                        <tr key={tech.id || `vendor-tech-${idx}`} className={`border-b last:border-0 hover:bg-muted/30 transition-colors ${tech.status !== 'active' ? 'opacity-50' : ''}`}>
                                                            <td className="px-4 py-3 font-medium whitespace-nowrap">{tech.name}</td>
                                                            <td className="px-4 py-3 text-muted-foreground whitespace-nowrap">{getLeadForTech(tech.id)}</td>
                                                            <td className="px-4 py-3">
                                                                <Badge variant={tech.status === 'active' ? 'default' : 'secondary'}>{tech.status}</Badge>
                                                            </td>
                                                            <td className="px-4 py-3">
                                                                <div className="flex flex-wrap gap-1">
                                                                    {(tech.skills || []).slice(0, 3).map((s, si) => (
                                                                        <Badge key={`${tech.id}-skill-${si}`} variant="outline" className="text-[10px] whitespace-nowrap">{s}</Badge>
                                                                    ))}
                                                                    {(tech.skills || []).length > 3 && (
                                                                        <Badge variant="secondary" className="text-[10px]">+{tech.skills.length - 3}</Badge>
                                                                    )}
                                                                </div>
                                                            </td>
                                                            <td className="px-4 py-3">
                                                                <Button
                                                                    size="sm"
                                                                    variant={tech.status === 'active' ? 'default' : 'outline'}
                                                                    onClick={() => handleAssign(tech.id)}
                                                                    disabled={!!assigningId || tech.status !== 'active'}
                                                                    className="whitespace-nowrap"
                                                                >
                                                                    {assigningId === tech.id ? <Loader2 className="h-4 w-4 animate-spin" /> : 'Assign'}
                                                                </Button>
                                                            </td>
                                                        </tr>
                                                    ))}
                                                </tbody>
                                            </table>
                                        </div>
                                    </div>
                                )}
                            </div>
                        )}
                    </div>

                </div>
            </DialogContent>
        </Dialog>
    );
}


