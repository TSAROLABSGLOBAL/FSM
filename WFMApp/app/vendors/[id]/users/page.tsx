"use client";

import React, { useState, useEffect } from 'react';
import { useRouter, useParams } from 'next/navigation';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle, SheetFooter } from '@/components/ui/sheet';
import { Label } from '@/components/ui/label';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { Card, CardContent } from '@/components/ui/card';
import { Loader2, Plus, ArrowLeft, Trash2, Pencil, User, ShieldCheck, Mail, Phone, MapPin } from 'lucide-react';
import { ProtectedRoute } from '@/components/protected-route';
import AppShell from "@/components/app-shell";
import { vendorService, type Vendor, type VendorUser } from '@/lib/vendor-service';
import { useToast } from '@/hooks/use-toast';
import Link from 'next/link';

export default function VendorUsersPage() {
    const params = useParams();
    const router = useRouter();
    const { toast } = useToast();
    const vendorId = params.id as string;

    const [vendor, setVendor] = useState<Vendor | null>(null);
    const [users, setUsers] = useState<VendorUser[]>([]);
    const [loading, setLoading] = useState(true);

    // Sheet State
    const [isSheetOpen, setIsSheetOpen] = useState(false);
    const [sheetMode, setSheetMode] = useState<'add' | 'edit'>('add');
    const [currentUser, setCurrentUser] = useState<Partial<VendorUser>>({
        name: '',
        email: '',
        phone: '',
        role: 'user',
        skills: []
    });
    const [saving, setSaving] = useState(false);
    const [skillsInput, setSkillsInput] = useState('');

    useEffect(() => {
        if (vendorId) {
            fetchData();
        }
    }, [vendorId]);

    const fetchData = async () => {
        try {
            setLoading(true);
            const [vendorData, usersData] = await Promise.all([
                vendorService.getVendor(vendorId),
                vendorService.getVendorUsers(vendorId)
            ]);
            setVendor(vendorData);
            setUsers(usersData);
        } catch (error) {
            console.error('Failed to fetch data:', error);
            toast({
                title: "Error",
                description: "Failed to load vendor data",
                variant: "destructive"
            });
            // If vendor not found, redirect?
        } finally {
            setLoading(false);
        }
    };

    const handleOpenAdd = () => {
        setSheetMode('add');
        setCurrentUser({
            name: '',
            email: '',
            phone: '',
            role: 'user',
            skills: []
        });
        setIsSheetOpen(true);
    };

    const handleOpenEdit = (user: VendorUser) => {
        setSheetMode('edit');
        setCurrentUser({
            ...user,
            // Ensure skills is array
            skills: user.skills || []
        });
        setIsSheetOpen(true);
    };

    const handleSave = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!currentUser.name || !currentUser.email) {
            toast({ title: "Validation Error", description: "Name and Email are required", variant: "destructive" });
            return;
        }

        try {
            setSaving(true);
            if (sheetMode === 'add') {
                const addedUser = await vendorService.createVendorUser(vendorId, currentUser);
                setUsers([...users, addedUser]);
                toast({ title: "Success", description: "User added successfully" });
            } else {
                if (!currentUser.id) return;
                const updatedUser = await vendorService.updateVendorUser(currentUser.id, currentUser, currentUser.role || 'user');
                setUsers(users.map(u => u.id === updatedUser.id ? updatedUser : u));
                toast({ title: "Success", description: "User updated successfully" });
            }
            setIsSheetOpen(false);
        } catch (error) {
            console.error('Failed to save user:', error);
            toast({ title: "Error", description: "Failed to save user", variant: "destructive" });
        } finally {
            setSaving(false);
        }
    };

    const handleDelete = async (user: VendorUser) => {
        if (!confirm(`Are you sure you want to delete ${user.name}?`)) return;
        try {
            await vendorService.deleteVendorUser(user.id, user.role);
            setUsers(users.filter(u => u.id !== user.id));
            toast({ title: "User Deleted" });
        } catch (error) {
            console.error('Failed to delete user:', error);
            toast({ title: "Error", description: "Failed to delete user", variant: "destructive" });
        }
    };

    const addSkill = () => {
        if (skillsInput.trim() && currentUser.skills) {
            if (!currentUser.skills.includes(skillsInput.trim())) {
                setCurrentUser({
                    ...currentUser,
                    skills: [...currentUser.skills, skillsInput.trim()]
                });
            }
            setSkillsInput('');
        }
    };

    const removeSkill = (skillToRemove: string) => {
        if (currentUser.skills) {
            setCurrentUser({
                ...currentUser,
                skills: currentUser.skills.filter(s => s !== skillToRemove)
            });
        }
    };

    return (
        <ProtectedRoute>
            <AppShell title="Manage Users" subtitle={vendor ? `For ${vendor.name}` : ""}>
                <div className="max-w-7xl mx-auto space-y-6 mt-4">
                    <div className="flex items-center gap-4 mb-6">
                        <Link href="/vendors">
                            <Button variant="ghost" size="icon">
                                <ArrowLeft className="w-5 h-5" />
                            </Button>
                        </Link>
                        <div className="ml-auto">
                            <Button onClick={handleOpenAdd} className="bg-primary text-primary-foreground hover:bg-primary/90">
                                <Plus className="w-4 h-4 mr-2" />
                                Add User
                            </Button>
                            {/* Could add CSV Import here if needed */}
                        </div>
                    </div>

                    {/* Main Content */}
                    {loading ? (
                        <div className="flex justify-center py-20">
                            <Loader2 className="w-8 h-8 animate-spin text-muted-foreground" />
                        </div>
                    ) : (
                        <div className="border rounded-md bg-card shadow-sm">
                            <Table>
                                <TableHeader>
                                    <TableRow>
                                        <TableHead>User Details</TableHead>
                                        <TableHead>Role</TableHead>
                                        <TableHead>Contact Info</TableHead>
                                        <TableHead>Skills & Capabilities</TableHead>
                                        <TableHead className="text-right">Actions</TableHead>
                                    </TableRow>
                                </TableHeader>
                                <TableBody>
                                    {users.length === 0 ? (
                                        <TableRow>
                                            <TableCell colSpan={5} className="text-center py-12 text-muted-foreground">
                                                No users found. Add a manager or technician to get started.
                                            </TableCell>
                                        </TableRow>
                                    ) : (
                                        users.map((user) => (
                                            <TableRow key={user.id}>
                                                <TableCell className="font-medium">
                                                    <div className="flex items-center gap-3">
                                                        <div className={`w-8 h-8 rounded-full flex items-center justify-center ${user.role === 'manager' ? 'bg-blue-100 text-blue-600' : 'bg-gray-100 text-gray-600'
                                                            }`}>
                                                            {user.role === 'manager' ? <ShieldCheck className="w-4 h-4" /> : <User className="w-4 h-4" />}
                                                        </div>
                                                        <div>
                                                            <div className="font-semibold">{user.name}</div>
                                                            {/* <div className="text-xs text-muted-foreground capitalize">{user.status || 'Active'}</div> */}
                                                        </div>
                                                    </div>
                                                </TableCell>
                                                <TableCell>
                                                    <span className={`px-2.5 py-0.5 rounded-full text-xs font-medium border ${user.role === 'manager'
                                                        ? 'bg-blue-50 text-blue-700 border-blue-200'
                                                        : 'bg-green-50 text-green-700 border-green-200'
                                                        }`}>
                                                        {user.role === 'manager' ? 'Manager (Lead)' : 'Technician'}
                                                    </span>
                                                </TableCell>
                                                <TableCell>
                                                    <div className="space-y-1 text-sm">
                                                        <div className="flex items-center gap-2 text-muted-foreground">
                                                            <Mail className="w-3.5 h-3.5" />
                                                            <span>{user.email}</span>
                                                        </div>
                                                        {user.phone && (
                                                            <div className="flex items-center gap-2 text-muted-foreground">
                                                                <Phone className="w-3.5 h-3.5" />
                                                                <span>{user.phone}</span>
                                                            </div>
                                                        )}
                                                    </div>
                                                </TableCell>
                                                <TableCell>
                                                    <div className="flex flex-wrap gap-1 max-w-[200px]">
                                                        {user.skills && user.skills.length > 0 ? (
                                                            user.skills.slice(0, 3).map((skill, i) => (
                                                                <span key={i} className="px-1.5 py-0.5 bg-secondary text-secondary-foreground text-xs rounded-md">
                                                                    {skill}
                                                                </span>
                                                            ))
                                                        ) : (
                                                            <span className="text-muted-foreground text-xs italic">No skills listed</span>
                                                        )}
                                                        {user.skills && user.skills.length > 3 && (
                                                            <span className="text-xs text-muted-foreground">+{user.skills.length - 3}</span>
                                                        )}
                                                    </div>
                                                </TableCell>
                                                <TableCell className="text-right">
                                                    <div className="flex justify-end gap-2">
                                                        <Button variant="ghost" size="icon" onClick={() => handleOpenEdit(user)}>
                                                            <Pencil className="w-4 h-4 text-muted-foreground hover:text-foreground" />
                                                        </Button>
                                                        <Button variant="ghost" size="icon" onClick={() => handleDelete(user)}>
                                                            <Trash2 className="w-4 h-4 text-destructive/70 hover:text-destructive" />
                                                        </Button>
                                                    </div>
                                                </TableCell>
                                            </TableRow>
                                        ))
                                    )}
                                </TableBody>
                            </Table>
                        </div>
                    )}

                    {/* Sheet for Add/Edit */}
                    <Sheet open={isSheetOpen} onOpenChange={setIsSheetOpen}>
                        <SheetContent className="overflow-y-auto sm:max-w-md w-full">
                            <SheetHeader>
                                <SheetTitle>{sheetMode === 'add' ? 'Add New User' : 'Edit User'}</SheetTitle>
                                <SheetDescription>
                                    {sheetMode === 'add' ? 'Create a new user account for this vendor.' : 'Update existing user details.'}
                                </SheetDescription>
                            </SheetHeader>

                            <form onSubmit={handleSave} className="space-y-6 mt-6">
                                <div className="space-y-4">
                                    <div className="space-y-2">
                                        <Label htmlFor="name">Full Name *</Label>
                                        <Input
                                            id="name"
                                            value={currentUser.name}
                                            onChange={e => setCurrentUser({ ...currentUser, name: e.target.value })}
                                            placeholder="e.g. Jane Doe"
                                            required
                                        />
                                    </div>

                                    <div className="space-y-2">
                                        <Label htmlFor="email">Email Address *</Label>
                                        <Input
                                            id="email"
                                            type="email"
                                            value={currentUser.email}
                                            onChange={e => setCurrentUser({ ...currentUser, email: e.target.value })}
                                            placeholder="jane@company.com"
                                            required
                                        />
                                    </div>

                                    <div className="space-y-2">
                                        <Label htmlFor="phone">Phone Number</Label>
                                        <Input
                                            id="phone"
                                            value={currentUser.phone}
                                            onChange={e => setCurrentUser({ ...currentUser, phone: e.target.value })}
                                            placeholder="+1 (555) 000-0000"
                                        />
                                    </div>

                                    <div className="space-y-2">
                                        <Label htmlFor="role">Role</Label>
                                        <Select
                                            value={currentUser.role}
                                            onValueChange={(val: 'user' | 'manager') => setCurrentUser({ ...currentUser, role: val })}
                                        >
                                            <SelectTrigger>
                                                <SelectValue placeholder="Select role" />
                                            </SelectTrigger>
                                            <SelectContent>
                                                <SelectItem value="user">Technician</SelectItem>
                                                <SelectItem value="manager">Manager (Lead)</SelectItem>
                                            </SelectContent>
                                        </Select>
                                    </div>

                                    {currentUser.role === 'user' && (
                                        <div className="space-y-2">
                                            <Label>Skills</Label>
                                            <div className="flex gap-2">
                                                <Input
                                                    value={skillsInput}
                                                    onChange={e => setSkillsInput(e.target.value)}
                                                    placeholder="Add skill (e.g. Fiber)"
                                                    onKeyDown={e => e.key === 'Enter' && (e.preventDefault(), addSkill())}
                                                />
                                                <Button type="button" onClick={addSkill} variant="secondary">Add</Button>
                                            </div>
                                            <div className="flex flex-wrap gap-2 mt-2">
                                                {currentUser.skills?.map((skill, index) => (
                                                    <span key={index} className="inline-flex items-center px-2 py-1 rounded bg-secondary text-secondary-foreground text-sm">
                                                        {skill}
                                                        <button type="button" onClick={() => removeSkill(skill)} className="ml-1 text-muted-foreground hover:text-foreground">×</button>
                                                    </span>
                                                ))}
                                            </div>
                                        </div>
                                    )}
                                </div>

                                <SheetFooter className="mt-8">
                                    <Button type="button" variant="outline" onClick={() => setIsSheetOpen(false)}>Cancel</Button>
                                    <Button type="submit" disabled={saving}>
                                        {saving && <Loader2 className="w-4 h-4 mr-2 animate-spin" />}
                                        {sheetMode === 'add' ? 'Create Account' : 'Save Changes'}
                                    </Button>
                                </SheetFooter>
                            </form>
                        </SheetContent>
                    </Sheet>

                </div>
            </AppShell>
        </ProtectedRoute>
    );
}
