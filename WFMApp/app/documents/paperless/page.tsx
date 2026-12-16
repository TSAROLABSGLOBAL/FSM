"use client";

import React, { useRef, useState, useEffect } from 'react';
import Link from 'next/link';
import { ArrowLeft, Loader2 } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { ProtectedRoute } from '@/components/protected-route';
import AppShell from '@/components/app-shell';

const PAPERLESS_UI_SESSION_USER = 'paperless_ui_username';
const PAPERLESS_UI_SESSION_PASS = 'paperless_ui_password';

/**
 * Paperless-ngx UI via in-app proxy.
 * If user chose "Use for Open Paperless" when connecting on Documents, we establish a session
 * server-side first so the iframe loads the dashboard directly (no second login).
 */
export default function PaperlessProxyPage() {
  const iframeRef = useRef<HTMLIFrameElement>(null);
  const [iframeSrc, setIframeSrc] = useState<string | null>(null);
  const [sessionError, setSessionError] = useState<string | null>(null);

  useEffect(() => {
    if (typeof sessionStorage === 'undefined') {
      setIframeSrc('/api/paperless-ui/');
      return;
    }
    const username = sessionStorage.getItem(PAPERLESS_UI_SESSION_USER);
    const password = sessionStorage.getItem(PAPERLESS_UI_SESSION_PASS);

    if (!username || !password) {
      setIframeSrc('/api/paperless-ui/');
      return;
    }

    const establishSession = async () => {
      try {
        const res = await fetch('/api/paperless-ui/session', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ username, password }),
          credentials: 'include',
        });
        const data = await res.json().catch(() => ({}));
        if (res.ok && data.success) {
          setIframeSrc('/api/paperless-ui/');
        } else {
          setSessionError('Could not sign in with saved credentials. You may need to connect again from Documents.');
          setIframeSrc('/api/paperless-ui/');
        }
      } catch {
        setSessionError('Could not reach Paperless. Showing login.');
        setIframeSrc('/api/paperless-ui/');
      }
    };

    establishSession();
  }, []);

  return (
    <ProtectedRoute>
      <AppShell>
        <div className="flex flex-col h-[calc(100vh-4rem)]">
          <div className="flex items-center gap-2 py-2 px-4 border-b bg-muted/30 shrink-0">
            <Button variant="ghost" size="sm" asChild>
              <Link href="/documents">
                <ArrowLeft className="w-4 h-4 mr-1" />
                Back to Documents
              </Link>
            </Button>
            {sessionError && (
              <span className="text-sm text-amber-600">{sessionError}</span>
            )}
          </div>
          {iframeSrc === null ? (
            <div className="flex-1 flex items-center justify-center gap-2 text-muted-foreground">
              <Loader2 className="w-5 h-5 animate-spin" />
              <span>Opening Paperless…</span>
            </div>
          ) : (
            <iframe
              ref={iframeRef}
              src={iframeSrc}
              title="Paperless-ngx"
              className="w-full flex-1 min-h-0 border-0"
              sandbox="allow-same-origin allow-scripts allow-forms allow-popups"
            />
          )}
        </div>
      </AppShell>
    </ProtectedRoute>
  );
}
