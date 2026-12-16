import {
    Table,
    TableBody,
    TableCell,
    TableHead,
    TableHeader,
    TableRow,
} from "@/components/ui/table";
import { Button } from "@/components/ui/button";
import {
    DropdownMenu,
    DropdownMenuContent,
    DropdownMenuItem,
    DropdownMenuLabel,
    DropdownMenuSeparator,
    DropdownMenuTrigger
} from "@/components/ui/dropdown-menu";
import { MoreHorizontal, Pencil, Trash2, Users, MapPin, Star } from "lucide-react";
import { Vendor } from "@/lib/vendor-service";

interface VendorTableProps {
    vendors: Vendor[];
    onEdit: (vendor: Vendor) => void;
    onManageUsers: (vendor: Vendor) => void;
    onDelete: (vendor: Vendor) => void;
}

export function VendorTable({ vendors, onEdit, onManageUsers, onDelete }: VendorTableProps) {
    return (
        <div className="rounded-md border">
            <Table>
                <TableHeader>
                    <TableRow>
                        <TableHead>Company Name</TableHead>
                        <TableHead>Contact</TableHead>
                        <TableHead>Location</TableHead>
                        <TableHead>Specializations</TableHead>
                        <TableHead>Rating</TableHead>
                        <TableHead className="text-right">Actions</TableHead>
                    </TableRow>
                </TableHeader>
                <TableBody>
                    {vendors.map((vendor) => (
                        <TableRow key={vendor.id}>
                            <TableCell className="font-medium">
                                <div>{vendor.name}</div>
                                <div className="text-sm text-muted-foreground truncate max-w-[200px]">
                                    {vendor.description}
                                </div>
                            </TableCell>
                            <TableCell>
                                <div className="text-sm">
                                    <div>{vendor.contact_email}</div>
                                    <div className="text-muted-foreground">{vendor.contact_phone}</div>
                                </div>
                            </TableCell>
                            <TableCell>
                                <div className="flex items-center gap-1 text-sm">
                                    <MapPin className="h-3 w-3 text-muted-foreground" />
                                    {vendor.address}
                                </div>
                            </TableCell>
                            <TableCell>
                                <div className="flex flex-wrap gap-1">
                                    {(vendor.specializations || []).slice(0, 3).map((spec, i) => (
                                        <span key={i} className="bg-secondary px-1.5 py-0.5 rounded text-xs select-none">
                                            {spec}
                                        </span>
                                    ))}
                                    {(vendor.specializations || []).length > 3 && (
                                        <span className="text-xs text-muted-foreground pl-1">
                                            +{vendor.specializations.length - 3} more
                                        </span>
                                    )}
                                </div>
                            </TableCell>
                            <TableCell>
                                <div className="flex items-center gap-1">
                                    <Star className="h-3 w-3 fill-yellow-400 text-yellow-400" />
                                    <span className="text-sm">{vendor.rating || 'N/A'}</span>
                                </div>
                            </TableCell>
                            <TableCell className="text-right">
                                <DropdownMenu>
                                    <DropdownMenuTrigger asChild>
                                        <Button variant="ghost" className="h-8 w-8 p-0">
                                            <span className="sr-only">Open menu</span>
                                            <MoreHorizontal className="h-4 w-4" />
                                        </Button>
                                    </DropdownMenuTrigger>
                                    <DropdownMenuContent align="end">
                                        <DropdownMenuLabel>Actions</DropdownMenuLabel>
                                        <DropdownMenuItem onClick={() => onEdit(vendor)}>
                                            <Pencil className="mr-2 h-4 w-4" />
                                            Edit Details
                                        </DropdownMenuItem>
                                        <DropdownMenuItem onClick={() => onManageUsers(vendor)}>
                                            <Users className="mr-2 h-4 w-4" />
                                            Manage Users
                                        </DropdownMenuItem>
                                        <DropdownMenuSeparator />
                                        <DropdownMenuItem onClick={() => onDelete(vendor)} className="text-destructive">
                                            <Trash2 className="mr-2 h-4 w-4" />
                                            Delete Vendor
                                        </DropdownMenuItem>
                                    </DropdownMenuContent>
                                </DropdownMenu>
                            </TableCell>
                        </TableRow>
                    ))}
                </TableBody>
            </Table>
        </div>
    );
}
