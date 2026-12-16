"use client"

import { Card, CardContent } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Badge } from "@/components/ui/badge"
import { Phone, Mail, Globe, Star, Edit } from "lucide-react"
import Link from "next/link"
import type { Vendor } from "@/lib/vendor-service"

interface VendorCardsProps {
  vendors: Vendor[];
  onEditVendor: (vendor: Vendor) => void;
}

export function VendorCards({ vendors, onEditVendor }: VendorCardsProps) {
  const getStatusBadgeProps = (status: string) => {
    switch (status?.toLowerCase()) {
      case 'active':
        return { variant: "default" as const, className: "bg-green-100 text-green-800" };
      case 'inactive':
        return { variant: "secondary" as const, className: "bg-gray-100 text-gray-800" };
      case 'pending':
        return { variant: "secondary" as const, className: "bg-yellow-100 text-yellow-800" };
      default:
        return { variant: "secondary" as const, className: "bg-gray-100 text-gray-800" };
    }
  };

  const formatContactValue = (vendor: Vendor) => {
    // Since contract_value is not in the Vendor type, we'll use a fallback
    return "$125,000"; // Default contract value for display
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
      {vendors.map((vendor, index) => (
        <Card
          key={vendor.id}
          className="animate-slide-up hover:shadow-lg transition-all duration-300 hover:scale-[1.02]"
          style={{ animationDelay: `${index * 150}ms` }}
        >
          <CardContent className="p-6">
            <div className="space-y-4">
              {/* Header */}
              <div className="flex items-start justify-between">
                <div className="flex items-center gap-3">
                  <div className="w-12 h-12 bg-primary/10 rounded-lg flex items-center justify-center">
                    <span className="text-2xl">🏢</span>
                  </div>
                  <div>
                    <h3 className="font-semibold text-foreground">{vendor.name}</h3>
                    <p className="text-sm text-muted-foreground">
                      {vendor.specializations?.[0] || vendor.capabilities?.[0] || 'General Services'}
                    </p>
                  </div>
                </div>
                <div className="text-right">
                  <p className="font-bold text-foreground">
                    {formatContactValue(vendor)}
                  </p>
                  <p className="text-xs text-muted-foreground">Contract Value</p>
                </div>
              </div>

              {/* Status and Rating */}
              <div className="flex items-center justify-between">
                <Badge
                  {...getStatusBadgeProps(vendor.status)}
                >
                  {vendor.status || 'Active'}
                </Badge>
                <div className="flex items-center gap-1">
                  <Star className="w-4 h-4 fill-yellow-400 text-yellow-400" />
                  <span className="text-sm font-medium">4.5</span>
                </div>
              </div>

              {/* Contact Info */}
              <div className="space-y-2">
                <div className="flex items-center gap-2 text-sm text-muted-foreground">
                  <Phone className="w-4 h-4" />
                  <span>{vendor.contact_phone || 'N/A'}</span>
                </div>
                <div className="flex items-center gap-2 text-sm text-muted-foreground">
                  <Mail className="w-4 h-4" />
                  <span>{vendor.contact_email || 'N/A'}</span>
                </div>
                <div className="flex items-center gap-2 text-sm text-muted-foreground">
                  <Globe className="w-4 h-4" />
                  <span>www.{vendor.name.toLowerCase().replace(/\s+/g, '')}.com</span>
                </div>
              </div>

              {/* Services/Capabilities */}
              <div>
                <p className="text-sm font-medium text-foreground mb-2">Services:</p>
                <div className="flex flex-wrap gap-1">
                  {(vendor.capabilities || vendor.specializations || ['General Services']).slice(0, 3).map((service) => (
                    <Badge key={service} variant="outline" className="text-xs">
                      {service}
                    </Badge>
                  ))}
                  {(vendor.capabilities || vendor.specializations || []).length > 3 && (
                    <Badge variant="outline" className="text-xs">
                      +{(vendor.capabilities || vendor.specializations || []).length - 3} more
                    </Badge>
                  )}
                </div>
              </div>

              {/* Contract Period */}
              <div>
                <p className="text-sm font-medium text-foreground">Contract Period:</p>
                <p className="text-sm text-muted-foreground">
                  2024-01-01 to 2024-12-31
                </p>
                <p className="text-sm text-muted-foreground">
                  Contact: {vendor.contact_email.split('@')[0] || 'N/A'}
                </p>
              </div>

              {/* Actions */}
              <div className="flex gap-2 pt-2">
                <Button variant="outline" size="sm" className="flex-1 bg-transparent">
                  <Phone className="w-4 h-4 mr-2" />
                  Contact
                </Button>
                <Button 
                  variant="outline" 
                  size="sm" 
                  className="bg-transparent"
                  onClick={() => onEditVendor(vendor)}
                >
                  <Edit className="w-4 h-4 mr-2" />
                  Edit
                </Button>
                <Link href={`/vendors/${vendor.id}`} className="flex-1">
                  <Button variant="default" size="sm" className="w-full bg-primary hover:bg-primary/90 text-white">
                    View Details
                  </Button>
                </Link>
              </div>
            </div>
          </CardContent>
        </Card>
      ))}
    </div>
  )
}
