import React, { useState, useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Label } from '@/components/ui/label';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import { vendorService, type Vendor, type VendorUser } from '@/lib/vendor-service';
import { Loader2, Plus, Upload, Trash2, User, ShieldCheck } from 'lucide-react';
import { useToast } from '@/hooks/use-toast';
import { Card, CardContent } from '@/components/ui/card';

interface VendorUsersDialogProps {
    vendor: Vendor;
}

export function VendorUsersDialog({ vendor }: VendorUsersDialogProps) {
    const [users, setUsers] = useState<VendorUser[]>([]);
    const [loading, setLoading] = useState(true);
    const [isAddingUser, setIsAddingUser] = useState(false);
    const [newUserLoading, setNewUserLoading] = useState(false);
    const { toast } = useToast();

    const [newUser, setNewUser] = useState<Partial<VendorUser>>({
        name: '',
        email: '',
        phone: '',
        role: 'user', // default to technician
        skills: []
    });
    const [skillsInput, setSkillsInput] = useState('');

    useEffect(() => {
        fetchUsers();
    }, [vendor.id]);

    const fetchUsers = async () => {
        try {
            setLoading(true);
            const data = await vendorService.getVendorUsers(vendor.id);
            setUsers(data);
        } catch (error) {
            console.error('Failed to fetch users:', error);
            toast({
                title: "Error",
                description: "Failed to load vendor users",
                variant: "destructive"
            });
        } finally {
            setLoading(false);
        }
    };

    const handleAddUser = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!newUser.name || !newUser.email) return;

        try {
            setNewUserLoading(true);
            const addedUser = await vendorService.createVendorUser(vendor.id, newUser);
            setUsers([...users, addedUser]);
            setIsAddingUser(false);
            setNewUser({ name: '', email: '', phone: '', role: 'user', skills: [] });
            toast({
                title: "Success",
                description: "User added successfully",
            });
        } catch (error) {
            console.error('Failed to add user:', error);
            toast({
                title: "Error",
                description: "Failed to add user",
                variant: "destructive"
            });
        } finally {
            setNewUserLoading(false);
        }
    };

    const handleCSVUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
        const file = e.target.files?.[0];
        if (!file) return;

        try {
            setLoading(true);
            const rows = await vendorService.parseCSV(file);

            let successCount = 0;
            let failCount = 0;

            for (const row of rows) {
                try {
                    // Map CSV fields to VendorUser fields if needed, or assume headers match
                    // Expected CSV headers: name, email, phone, role, skills (comma separated)
                    const userData: Partial<VendorUser> = {
                        name: row.name || row.Name,
                        email: row.email || row.Email,
                        phone: row.phone || row.Phone || row['Mobile Number'],
                        role: (row.role?.toLowerCase() === 'manager' || row.type?.toLowerCase() === 'manager') ? 'manager' : 'user',
                        skills: row.skills ? row.skills.split(';').map((s: string) => s.trim()) : []
                    };

                    if (userData.name && userData.email) {
                        await vendorService.createVendorUser(vendor.id, userData);
                        successCount++;
                    }
                } catch (err) {
                    console.error("Failed to import row", row, err);
                    failCount++;
                }
            }

            toast({
                title: "Import Complete",
                description: `Successfully imported ${successCount} users. ${failCount > 0 ? `${failCount} failed.` : ''}`,
            });
            fetchUsers();
        } catch (error) {
            console.error('Failed to parse CSV:', error);
            toast({
                title: "Error",
                description: "Failed to parse CSV file",
                variant: "destructive"
            });
        } finally {
            setLoading(false);
            // Reset file input
            e.target.value = '';
        }
    };

    const addSkill = () => {
        if (skillsInput.trim() && newUser.skills) {
            if (!newUser.skills.includes(skillsInput.trim())) {
                setNewUser({
                    ...newUser,
                    skills: [...newUser.skills, skillsInput.trim()]
                });
            }
            setSkillsInput('');
        }
    };

    return (
        <DialogContent className="max-w-4xl max-h-[80vh] overflow-y-auto">
            <DialogHeader>
                <DialogTitle>Manage Users for {vendor.name}</DialogTitle>
                <DialogDescription>
                    Onboard technicians and managers for this vendor.
                </DialogDescription>
            </DialogHeader>

            <div className="space-y-6">
                {/* Actions */}
                <div className="flex justify-between items-center">
                    <div className="flex items-center gap-2">
                        <h3 className="text-lg font-semibold">Users</h3>
                        <span className="bg-secondary text-secondary-foreground px-2 py-0.5 rounded-full text-xs">
                            {users.length}
                        </span>
                    </div>
                    <div className="flex gap-2">
                        <div className="relative">
                            <input
                                type="file"
                                accept=".csv"
                                onChange={handleCSVUpload}
                                className="absolute inset-0 opacity-0 cursor-pointer"
                                disabled={loading}
                            />
                            <Button variant="outline" size="sm" disabled={loading}>
                                <Upload className="w-4 h-4 mr-2" />
                                Import CSV
                            </Button>
                        </div>
                        <Button size="sm" onClick={() => setIsAddingUser(!isAddingUser)} disabled={loading}>
                            <Plus className="w-4 h-4 mr-2" />
                            Add User
                        </Button>
                    </div>
                </div>

                {/* Add User Form */}
                {isAddingUser && (
                    <Card className="bg-secondary/20">
                        <CardContent className="pt-6">
                            <form onSubmit={handleAddUser} className="space-y-4">
                                <div className="grid grid-cols-2 gap-4">
                                    <div className="space-y-2">
                                        <Label htmlFor="userName">Name *</Label>
                                        <Input
                                            id="userName"
                                            value={newUser.name}
                                            onChange={(e) => setNewUser({ ...newUser, name: e.target.value })}
                                            required
                                            placeholder="John Doe"
                                        />
                                    </div>
                                    <div className="space-y-2">
                                        <Label htmlFor="userEmail">Email *</Label>
                                        <Input
                                            id="userEmail"
                                            type="email"
                                            value={newUser.email}
                                            onChange={(e) => setNewUser({ ...newUser, email: e.target.value })}
                                            required
                                            placeholder="john@example.com"
                                        />
                                    </div>
                                </div>
                                <div className="grid grid-cols-2 gap-4">
                                    <div className="space-y-2">
                                        <Label htmlFor="userPhone">Phone</Label>
                                        <Input
                                            id="userPhone"
                                            value={newUser.phone}
                                            onChange={(e) => setNewUser({ ...newUser, phone: e.target.value })}
                                            placeholder="+1234567890"
                                        />
                                    </div>
                                    <div className="space-y-2">
                                        <Label htmlFor="userRole">Role</Label>
                                        <Select
                                            value={newUser.role}
                                            onValueChange={(val: 'manager' | 'user') => setNewUser({ ...newUser, role: val })}
                                        >
                                            <SelectTrigger>
                                                <SelectValue placeholder="Select role" />
                                            </SelectTrigger>
                                            <SelectContent>
                                                <SelectItem value="user">User (Technician)</SelectItem>
                                                <SelectItem value="manager">Manager (Lead)</SelectItem>
                                            </SelectContent>
                                        </Select>
                                    </div>
                                </div>

                                {newUser.role === 'user' && (
                                    <div className="space-y-2">
                                        <Label>Skills</Label>
                                        <div className="flex gap-2">
                                            <Input
                                                value={skillsInput}
                                                onChange={(e) => setSkillsInput(e.target.value)}
                                                placeholder="Add skill (e.g. Fiber)"
                                                onKeyDown={(e) => e.key === 'Enter' && (e.preventDefault(), addSkill())}
                                            />
                                            <Button type="button" variant="secondary" onClick={addSkill}>Add</Button>
                                        </div>
                                        <div className="flex flex-wrap gap-2 mt-2">
                                            {newUser.skills?.map(skill => (
                                                <span key={skill} className="bg-primary/10 text-primary px-2 py-1 rounded-md text-sm">
                                                    {skill}
                                                </span>
                                            ))}
                                        </div>
                                    </div>
                                )}

                                <div className="flex justify-end gap-2">
                                    <Button type="button" variant="ghost" onClick={() => setIsAddingUser(false)}>Cancel</Button>
                                    <Button type="submit" disabled={newUserLoading}>
                                        {newUserLoading ? <Loader2 className="w-4 h-4 animate-spin" /> : 'Create User'}
                                    </Button>
                                </div>
                            </form>
                        </CardContent>
                    </Card>
                )}

                {/* Users Table */}
                <div className="border rounded-md">
                    <Table>
                        <TableHeader>
                            <TableRow>
                                <TableHead>Name</TableHead>
                                <TableHead>Role</TableHead>
                                <TableHead>Contact</TableHead>
                                <TableHead>Skills</TableHead>
                                <TableHead className="text-right">Actions</TableHead>
                            </TableRow>
                        </TableHeader>
                        <TableBody>
                            {loading ? (
                                <TableRow>
                                    <TableCell colSpan={5} className="text-center py-8">
                                        <Loader2 className="w-6 h-6 animate-spin mx-auto text-muted-foreground" />
                                    </TableCell>
                                </TableRow>
                            ) : users.length === 0 ? (
                                <TableRow>
                                    <TableCell colSpan={5} className="text-center py-8 text-muted-foreground">
                                        No users found. Add one to get started.
                                    </TableCell>
                                </TableRow>
                            ) : (
                                users.map((user) => (
                                    <TableRow key={user.id}>
                                        <TableCell className="font-medium">
                                            <div className="flex items-center gap-2">
                                                {user.role === 'manager' ? <ShieldCheck className="w-4 h-4 text-blue-500" /> : <User className="w-4 h-4 text-gray-500" />}
                                                {user.name}
                                            </div>
                                        </TableCell>
                                        <TableCell>
                                            <span className={`px-2 py-1 rounded-full text-xs ${user.role === 'manager'
                                                    ? 'bg-blue-100 text-blue-800 dark:bg-blue-900/30 dark:text-blue-300'
                                                    : 'bg-green-100 text-green-800 dark:bg-green-900/30 dark:text-green-300'
                                                }`}>
                                                {user.role === 'manager' ? 'Manager' : 'User'}
                                            </span>
                                        </TableCell>
                                        <TableCell>
                                            <div className="text-sm">
                                                <div>{user.email}</div>
                                                <div className="text-muted-foreground">{user.phone}</div>
                                            </div>
                                        </TableCell>
                                        <TableCell>
                                            <div className="flex flex-wrap gap-1">
                                                {user.skills?.map((skill, i) => (
                                                    <span key={i} className="bg-secondary px-1.5 py-0.5 rounded text-xs">
                                                        {skill}
                                                    </span>
                                                ))}
                                            </div>
                                        </TableCell>
                                        <TableCell className="text-right">
                                            <Button variant="ghost" size="icon" className="text-destructive hover:text-destructive/90">
                                                <Trash2 className="w-4 h-4" />
                                            </Button>
                                        </TableCell>
                                    </TableRow>
                                ))
                            )}
                        </TableBody>
                    </Table>
                </div>
            </div>
        </DialogContent>
    );
}
