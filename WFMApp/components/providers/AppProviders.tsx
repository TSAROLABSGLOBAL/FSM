'use client';

import { ReactNode } from 'react';
import { MsalProvider } from '@/components/providers/MsalProvider';
import { AuthProvider } from '@/contexts/auth-context';
import { OfflineProvider } from '@/context/OfflineContext';
import OfflineBadge from '@/components/OfflineBadge';
import { Toaster } from '@/components/ui/toaster';

export function AppProviders({ children }: { children: ReactNode }) {
  return (
    <MsalProvider>
      <AuthProvider>
        <OfflineProvider>
          <OfflineBadge />
          {children}
          <Toaster />
        </OfflineProvider>
      </AuthProvider>
    </MsalProvider>
  );
}
