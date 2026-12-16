'use client';

import { useEffect, useState } from 'react';
import { useMsal } from '@azure/msal-react';
import { useRouter } from 'next/navigation';
import { authService } from '@/lib/auth-service';

function setCookiesAndToken(response: { idToken: string; accessToken?: string }) {
  const secure = process.env.NODE_ENV === 'production' ? '; Secure' : '';
  if (response.idToken) {
    document.cookie = `msal_id_token=${response.idToken}; path=/; max-age=3600; SameSite=Lax${secure}`;
    authService.setToken(response.idToken);
  }
  if (response.accessToken) {
    document.cookie = `msal_access_token=${response.accessToken}; path=/; max-age=3600; SameSite=Lax${secure}`;
  }
}

export default function AuthCallbackPage() {
  const { instance } = useMsal();
  const router = useRouter();
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    instance
      .handleRedirectPromise()
      .then((response) => {
        if (response) {
          setCookiesAndToken(response);
          setTimeout(() => router.push('/dashboard'), 100);
          return;
        }
        // handleRedirectPromise returned null — MSAL may have already consumed
        // the hash. If we still have accounts, treat as success.
        const accounts = instance.getAllAccounts();
        if (accounts.length > 0) {
          instance
            .acquireTokenSilent({ scopes: ['openid', 'profile', 'User.Read'], account: accounts[0] })
            .then((tokenResponse) => setCookiesAndToken(tokenResponse))
            .catch((err) => {
              console.warn('auth-callback: acquireTokenSilent failed, SSO API calls may 401 until next login:', err);
            })
            .finally(() => setTimeout(() => router.push('/dashboard'), 100));
          return;
        }
        router.push('/login');
      })
      .catch((err: any) => {
        if (err.errorCode === 'interaction_in_progress') {
          setTimeout(() => {
            instance
              .handleRedirectPromise()
              .then((response) => {
                if (response?.idToken) {
                  setCookiesAndToken(response);
                  router.push('/dashboard');
                } else {
                  router.push('/login');
                }
              })
              .catch(() => {
                setError('Authentication failed. Please try logging in again.');
                setTimeout(() => router.push('/login'), 2000);
              });
          }, 500);
        } else {
          setError('Authentication failed. Please try logging in again.');
          setTimeout(() => router.push('/login'), 2000);
        }
      });
  }, [instance, router]);

  if (error) {
    return (
      <div className="min-h-screen flex items-center justify-center">
        <div className="text-center">
          <p className="text-red-600 mb-4">{error}</p>
          <p className="text-slate-600">Redirecting to login...</p>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen flex items-center justify-center">
      <div className="text-center">
        <div className="animate-spin rounded-full h-12 w-12 border-b-2 border-slate-900 mx-auto" />
        <p className="mt-4 text-slate-600">Completing sign in...</p>
      </div>
    </div>
  );
}
