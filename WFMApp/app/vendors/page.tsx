"use client";

import React, { useState, useEffect } from 'react';
import { useRouter } from 'next/navigation';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle, DialogTrigger } from '@/components/ui/dialog';
import { Label } from '@/components/ui/label';
import { Textarea } from '@/components/ui/textarea';
import { Card, CardContent } from '@/components/ui/card';
import { Filter, Plus, RefreshCw, Search, LayoutGrid, List, Upload } from 'lucide-react';
import { ProtectedRoute } from '../../components/protected-route';
import AppShell from "@/components/app-shell";
import { VendorStats } from "@/components/vendor-stats";
import { VendorCards } from "@/components/vendor-cards";
import { VendorTable } from "@/components/vendors/vendor-table";

import { vendorService, type Vendor } from '@/lib/vendor-service';
import { useAuth } from '@/contexts/auth-context';
import { useToast } from '@/hooks/use-toast';
import { ToggleGroup, ToggleGroupItem } from "@/components/ui/toggle-group";

// Add Vendor Dialog Component
const AddVendorDialog = ({
  onSubmit,
  loading,
  onCancel
}: {
  onSubmit: (data: any) => void;
  loading: boolean;
  onCancel: () => void;
}) => {
  const [formData, setFormData] = useState({
    name: '',
    contact_email: '',
    contact_phone: '',
    address: '',
    description: '',
    capabilities: [] as string[],
    rating: 0
  });
  const [capabilityInput, setCapabilityInput] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSubmit(formData);
  };

  const addCapability = () => {
    if (capabilityInput.trim() && !formData.capabilities.includes(capabilityInput.trim())) {
      setFormData({
        ...formData,
        capabilities: [...formData.capabilities, capabilityInput.trim()]
      });
      setCapabilityInput('');
    }
  };

  const removeCapability = (capability: string) => {
    setFormData({
      ...formData,
      capabilities: formData.capabilities.filter(c => c !== capability)
    });
  };

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      addCapability();
    }
  };

  return (
    <DialogContent className="max-w-2xl">
      <DialogHeader>
        <DialogTitle>Add New Vendor</DialogTitle>
        <DialogDescription>
          Add a new vendor to your network
        </DialogDescription>
      </DialogHeader>

      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-2">
            <Label htmlFor="name">Company Name *</Label>
            <Input
              id="name"
              value={formData.name}
              onChange={(e) => setFormData({ ...formData, name: e.target.value })}
              placeholder="Enter company name"
              required
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="contact_email">Contact Email *</Label>
            <Input
              id="contact_email"
              type="email"
              value={formData.contact_email}
              onChange={(e) => setFormData({ ...formData, contact_email: e.target.value })}
              placeholder="contact@company.com"
              required
            />
          </div>
        </div>

        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-2">
            <Label htmlFor="contact_phone">Contact Phone *</Label>
            <Input
              id="contact_phone"
              value={formData.contact_phone}
              onChange={(e) => setFormData({ ...formData, contact_phone: e.target.value })}
              placeholder="+1-555-0123"
              required
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="address">Address *</Label>
            <Input
              id="address"
              value={formData.address}
              onChange={(e) => setFormData({ ...formData, address: e.target.value })}
              placeholder="Company address"
              required
            />
          </div>
        </div>

        <div className="space-y-2">
          <Label htmlFor="description">Description</Label>
          <Textarea
            id="description"
            value={formData.description}
            onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            placeholder="Brief description of the vendor's services..."
            rows={3}
          />
        </div>

        <div className="space-y-2">
          <Label>Specializations (Tags)</Label>
          <div className="flex gap-2">
            <Input
              value={capabilityInput}
              onChange={(e) => setCapabilityInput(e.target.value)}
              onKeyPress={handleKeyPress}
              placeholder="Add specialization..."
              className="flex-1"
            />
            <Button type="button" onClick={addCapability} variant="outline">
              Add
            </Button>
          </div>
          <div className="flex flex-wrap gap-2 mt-2">
            {formData.capabilities.map((capability) => (
              <span
                key={capability}
                className="inline-flex items-center px-2 py-1 rounded-md text-sm bg-secondary text-secondary-foreground cursor-pointer hover:bg-secondary/80"
                onClick={() => removeCapability(capability)}
              >
                {capability} ×
              </span>
            ))}
          </div>
        </div>

        <div className="flex justify-end gap-2 pt-4">
          <Button type="button" variant="outline" onClick={onCancel}>
            Cancel
          </Button>
          <Button type="submit" disabled={loading}>
            {loading ? 'Adding...' : 'Add Vendor'}
          </Button>
        </div>
      </form>
    </DialogContent>
  );
};

// Edit Vendor Dialog Component
const EditVendorDialog = ({
  vendor,
  onSubmit,
  loading,
  onCancel
}: {
  vendor: Vendor;
  onSubmit: (data: any) => void;
  loading: boolean;
  onCancel: () => void;
}) => {
  const [formData, setFormData] = useState({
    name: vendor.name,
    contact_email: vendor.contact_email,
    contact_phone: vendor.contact_phone,
    address: vendor.address,
    description: vendor.description || '',
    capabilities: vendor.specializations || vendor.capabilities || []
  });
  const [capabilityInput, setCapabilityInput] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSubmit(formData);
  };

  const addCapability = () => {
    if (capabilityInput.trim() && !formData.capabilities.includes(capabilityInput.trim())) {
      setFormData({
        ...formData,
        capabilities: [...formData.capabilities, capabilityInput.trim()]
      });
      setCapabilityInput('');
    }
  };

  const removeCapability = (capability: string) => {
    setFormData({
      ...formData,
      capabilities: formData.capabilities.filter(c => c !== capability)
    });
  };

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      addCapability();
    }
  };

  return (
    <DialogContent className="max-w-2xl">
      <DialogHeader>
        <DialogTitle>Edit Vendor</DialogTitle>
        <DialogDescription>
          Update vendor information and capabilities
        </DialogDescription>
      </DialogHeader>

      <form onSubmit={handleSubmit} className="space-y-4">
        {/* Same form fields as AddVendorDialog, but pre-filled */}
        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-2">
            <Label htmlFor="edit-name">Company Name *</Label>
            <Input
              id="edit-name"
              value={formData.name}
              onChange={(e) => setFormData({ ...formData, name: e.target.value })}
              placeholder="Enter company name"
              required
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="edit-contact_email">Contact Email *</Label>
            <Input
              id="edit-contact_email"
              type="email"
              value={formData.contact_email}
              onChange={(e) => setFormData({ ...formData, contact_email: e.target.value })}
              placeholder="contact@company.com"
              required
            />
          </div>
        </div>

        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-2">
            <Label htmlFor="edit-contact_phone">Contact Phone *</Label>
            <Input
              id="edit-contact_phone"
              value={formData.contact_phone}
              onChange={(e) => setFormData({ ...formData, contact_phone: e.target.value })}
              placeholder="+1-555-0123"
              required
            />
          </div>

          <div className="space-y-2">
            <Label htmlFor="edit-address">Address *</Label>
            <Input
              id="edit-address"
              value={formData.address}
              onChange={(e) => setFormData({ ...formData, address: e.target.value })}
              placeholder="Company address"
              required
            />
          </div>
        </div>

        <div className="space-y-2">
          <Label htmlFor="edit-description">Description</Label>
          <Textarea
            id="edit-description"
            value={formData.description}
            onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            placeholder="Brief description..."
            rows={3}
          />
        </div>

        <div className="space-y-2">
          <Label>Specializations</Label>
          <div className="flex gap-2">
            <Input
              value={capabilityInput}
              onChange={(e) => setCapabilityInput(e.target.value)}
              onKeyPress={handleKeyPress}
              placeholder="Add specialization..."
              className="flex-1"
            />
            <Button type="button" onClick={addCapability} variant="outline">
              Add
            </Button>
          </div>
          <div className="flex flex-wrap gap-2 mt-2">
            {formData.capabilities.map((capability: string) => (
              <span
                key={capability}
                className="inline-flex items-center px-2 py-1 rounded-md text-sm bg-secondary text-secondary-foreground cursor-pointer hover:bg-secondary/80"
                onClick={() => removeCapability(capability)}
              >
                {capability} ×
              </span>
            ))}
          </div>
        </div>

        <div className="flex justify-end gap-2 pt-4">
          <Button type="button" variant="outline" onClick={onCancel}>
            Cancel
          </Button>
          <Button type="submit" disabled={loading}>
            {loading ? 'Updating...' : 'Update Vendor'}
          </Button>
        </div>
      </form>
    </DialogContent>
  );
};

// Main component
const VendorsPage = () => {
  const { user, isLoading: authLoading } = useAuth();
  const [vendors, setVendors] = useState<Vendor[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [searchTerm, setSearchTerm] = useState('');

  const router = useRouter();

  // Dialog States
  const [isAddVendorOpen, setIsAddVendorOpen] = useState(false);
  const [addVendorLoading, setAddVendorLoading] = useState(false);

  const [isEditVendorOpen, setIsEditVendorOpen] = useState(false);
  const [editVendorLoading, setEditVendorLoading] = useState(false);
  const [vendorToEdit, setVendorToEdit] = useState<Vendor | null>(null);

  // View State
  const [viewMode, setViewMode] = useState<'grid' | 'table'>('table');

  const { toast } = useToast();

  useEffect(() => {
    if (user && !authLoading) {
      fetchData();
    }
  }, [user, authLoading]);

  useEffect(() => {
    if (!loading && user && !authLoading) {
      const timeoutId = setTimeout(() => {
        fetchData();
      }, 500);
      return () => clearTimeout(timeoutId);
    }
  }, [searchTerm, user, authLoading]);

  const fetchData = async () => {
    try {
      setLoading(true);
      setError(null);

      if (!user) {
        setError('User not authenticated. Please log in to view vendors.');
        setVendors([]);
        return;
      }

      const vendorsData = await vendorService.getVendors({
        page: 1,
        limit: 100,
        search: searchTerm || undefined
      });

      setVendors(vendorsData);

    } catch (err) {
      console.error('Failed to fetch vendors:', err);
      setError(err instanceof Error ? err.message : 'Failed to fetch vendors');
      setVendors([]);
    } finally {
      setLoading(false);
    }
  };

  const handleAddVendor = async (data: any) => {
    setAddVendorLoading(true);
    try {
      if (!user) throw new Error('User not authenticated');

      const newVendor = await vendorService.createVendor({
        ...data,
        tenant_id: "default"
      });

      setVendors(prev => [...prev, newVendor]);
      setIsAddVendorOpen(false);

      toast({
        title: "Success",
        description: "Vendor added successfully",
      });
    } catch (err) {
      console.error('Failed to add vendor:', err);
      toast({
        title: "Error",
        description: err instanceof Error ? err.message : 'Failed to add vendor',
        variant: "destructive",
      });
    } finally {
      setAddVendorLoading(false);
    }
  };

  const handleEditVendor = async (data: any) => {
    if (!vendorToEdit) return;

    setEditVendorLoading(true);
    try {
      const updatedVendor = await vendorService.updateVendor(vendorToEdit.id, data);

      setVendors(prev => prev.map(v => v.id === vendorToEdit.id ? updatedVendor : v));
      setIsEditVendorOpen(false);
      setVendorToEdit(null);

      toast({
        title: "Success",
        description: "Vendor updated successfully",
      });
    } catch (err) {
      console.error('Failed to update vendor:', err);
      toast({
        title: "Error",
        description: err instanceof Error ? err.message : 'Failed to update vendor',
        variant: "destructive",
      });
    } finally {
      setEditVendorLoading(false);
    }
  };

  const handleCSVImport = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    try {
      setLoading(true);
      const rows = await vendorService.parseCSV(file);
      let successCount = 0;

      for (const row of rows) {
        try {
          const vendorData = {
            name: row.name || row.Name || row['Company Name'],
            contact_email: row.contact_email || row.Email || row['Contact Email'],
            contact_phone: row.contact_phone || row.Phone || row['Contact Phone'],
            address: row.address || row.Address,
            description: row.description || row.Description,
            capabilities: row.specializations ? row.specializations.split(';') : [],
            tenant_id: "default",
            rating: parseFloat(row.rating || '0')
          };

          if (vendorData.name && vendorData.contact_email) {
            await vendorService.createVendor(vendorData as any);
            successCount++;
          }
        } catch (err) {
          console.error("Failed to import vendor row", row, err);
        }
      }

      toast({
        title: "Import Complete",
        description: `Successfully imported ${successCount} vendors.`,
      });
      fetchData();
    } catch (error) {
      console.error('Failed to import CSV:', error);
      toast({
        title: "Error",
        description: "Failed to import CSV",
        variant: "destructive"
      });
    } finally {
      setLoading(false);
      e.target.value = '';
    }
  };

  const openEditDialog = (vendor: Vendor) => {
    setVendorToEdit(vendor);
    setIsEditVendorOpen(true);
  };

  const openManageUsersDialog = (vendor: Vendor) => {
    router.push(`/vendors/${vendor.id}/users`);
  };

  const handleDeleteVendor = async (vendor: Vendor) => {
    if (!confirm(`Are you sure you want to delete ${vendor.name}?`)) return;
    try {
      await vendorService.deleteVendor(vendor.id);
      setVendors(prev => prev.filter(v => v.id !== vendor.id));
      toast({ title: "Vendor Deleted" });
    } catch (err) {
      toast({ title: "Error", description: "Failed to delete vendor", variant: "destructive" });
    }
  };

  // Calculate statistics
  const totalVendors = vendors.length;
  const activeTechnicians = vendors.reduce((sum, vendor) => sum + (vendor.technician_count || 0), 0);
  const totalLeads = vendors.reduce((sum, vendor) => sum + (vendor.lead_count || 0), 0);

  // Filter vendors based on search
  const filteredVendors = vendors.filter(vendor =>
    vendor.name.toLowerCase().includes(searchTerm.toLowerCase()) ||
    vendor.contact_email.toLowerCase().includes(searchTerm.toLowerCase()) ||
    (vendor.specializations || []).some(cap => cap.toLowerCase().includes(searchTerm.toLowerCase()))
  );

  if (authLoading) {
    return (
      <ProtectedRoute>
        <AppShell title="Vendor Management">
          <div className="flex-1 flex items-center justify-center min-h-[50vh]">
            <div className="animate-spin rounded-full h-32 w-32 border-b-2 border-gray-900"></div>
          </div>
        </AppShell>
      </ProtectedRoute>
    );
  }

  return (
    <ProtectedRoute>
      <AppShell
        title="Vendor Management"
        subtitle="Manage partner companies, contractors, and technician teams"
      >
        <div className="max-w-7xl mx-auto space-y-8 pb-8">
          <div className="animate-fade-in flex flex-col sm:flex-row justify-end items-start sm:items-center gap-4">
            <div className="flex items-center gap-2">
              <div className="relative">
                <input
                  type="file"
                  accept=".csv"
                  onChange={handleCSVImport}
                  className="absolute inset-0 opacity-0 cursor-pointer w-full h-full z-20"
                  disabled={loading}
                />
                <Button variant="outline" size="sm" disabled={loading} className="relative z-10">
                  <Upload className="w-4 h-4 mr-2" />
                  Import CSV
                </Button>
              </div>

              <Dialog open={isAddVendorOpen} onOpenChange={setIsAddVendorOpen}>
                <DialogTrigger asChild>
                  <Button size="sm" className="bg-black text-white hover:bg-gray-800">
                    <Plus className="w-4 h-4 mr-2" />
                    Add Vendor
                  </Button>
                </DialogTrigger>
                <AddVendorDialog
                  onSubmit={handleAddVendor}
                  loading={addVendorLoading}
                  onCancel={() => setIsAddVendorOpen(false)}
                />
              </Dialog>
            </div>
          </div>

          {/* Statistics */}
          <VendorStats
            totalVendors={totalVendors}
            activeTechnicians={activeTechnicians}
            totalTechnicians={activeTechnicians}
            totalLeads={totalLeads}
          />

          {/* Search and Actions */}
          <div
            className="flex flex-col sm:flex-row items-center justify-between gap-4 animate-fade-in"
            style={{ animationDelay: "200ms" }}
          >
            <div className="flex items-center gap-4 flex-1 w-full sm:w-auto">
              <div className="relative flex-1 max-w-md">
                <Search className="absolute left-3 top-1/2 transform -translate-y-1/2 text-gray-400 h-4 w-4" />
                <Input
                  placeholder="Search vendors..."
                  className="pl-10"
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                />
              </div>
              <Button variant="outline" size="sm" onClick={fetchData} disabled={loading}>
                <RefreshCw className={`w-4 h-4 mr-2 ${loading ? 'animate-spin' : ''}`} />
                Refresh
              </Button>
            </div>

            <div className="flex items-center gap-2">
              <span className="text-sm text-muted-foreground mr-2">View:</span>
              <ToggleGroup type="single" value={viewMode} onValueChange={(val: any) => val && setViewMode(val)}>
                <ToggleGroupItem value="table" aria-label="Table view">
                  <List className="h-4 w-4" />
                </ToggleGroupItem>
                <ToggleGroupItem value="grid" aria-label="Grid view">
                  <LayoutGrid className="h-4 w-4" />
                </ToggleGroupItem>
              </ToggleGroup>
            </div>
          </div>

          {/* Edit Vendor Dialog */}
          <Dialog open={isEditVendorOpen} onOpenChange={setIsEditVendorOpen}>
            {vendorToEdit && (
              <EditVendorDialog
                vendor={vendorToEdit}
                onSubmit={handleEditVendor}
                loading={editVendorLoading}
                onCancel={() => {
                  setIsEditVendorOpen(false);
                  setVendorToEdit(null);
                }}
              />
            )}
          </Dialog>



          {/* Error Display */}
          {error && (
            <Card>
              <CardContent className="py-4">
                <div className="flex items-center gap-2 text-red-600">
                  <RefreshCw className="h-4 w-4" />
                  <span className="font-medium">Error:</span>
                  <span>{error}</span>
                  <Button variant="outline" size="sm" onClick={fetchData}>
                    Retry
                  </Button>
                </div>
              </CardContent>
            </Card>
          )}

          {/* Loading */}
          {loading && (
            <div className="flex justify-center py-12">
              <RefreshCw className="h-8 w-8 animate-spin text-gray-400" />
            </div>
          )}

          {/* Vendor Display */}
          {!loading && !error && (
            <div className="animate-fade-in" style={{ animationDelay: "300ms" }}>
              {vendors.length === 0 ? (
                <div className="text-center py-12 text-muted-foreground">
                  No vendors found. Add one to get started.
                </div>
              ) : viewMode === 'table' ? (
                <VendorTable
                  vendors={filteredVendors}
                  onEdit={openEditDialog}
                  onManageUsers={openManageUsersDialog}
                  onDelete={handleDeleteVendor}
                />
              ) : (
                <VendorCards
                  vendors={filteredVendors}
                  onEditVendor={openEditDialog}
                />
              )}
            </div>
          )}
        </div>
      </AppShell>
    </ProtectedRoute>
  );
};

export default VendorsPage;
