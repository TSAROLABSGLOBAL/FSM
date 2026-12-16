'use client';

import { MsalProvider as MSALProvider } from '@azure/msal-react';
import {
  PublicClientApplication,
  type IPublicClientApplication,
} from '@azure/msal-browser';
import { msalConfig } from '@/lib/msalConfig';
import { ReactNode } from 'react';

type MsalAppInstance = IPublicClientApplication;

let msalInstance: MsalAppInstance | null = null;
let unsupportedMsalInstance: MsalAppInstance | null = null;

function isLocalHost(hostname: string): boolean {
  return (
    hostname === 'localhost' ||
    hostname === '127.0.0.1' ||
    hostname === '[::1]' ||
    hostname === '::1'
  );
}

function canUseBrowserMsalCrypto(): boolean {
  if (typeof window === 'undefined') return true;

  // MSAL Browser requires Web Crypto in a secure context. Browsers allow this
  // on localhost and HTTPS, but not on plain HTTP LAN IPs such as 192.168.x.x.
  return Boolean(
    window.crypto?.subtle &&
      (window.isSecureContext || isLocalHost(window.location.hostname)),
  );
}

function createUnsupportedMsalInstance(): MsalAppInstance {
  if (unsupportedMsalInstance) return unsupportedMsalInstance;

  const message =
    'Microsoft sign-in requires HTTPS or localhost. Use local login on this LAN HTTP address.';
  const unsupported = () => Promise.reject(new Error(message));
  const logger = {
    clone: () => logger,
    error: console.error,
    errorPii: console.error,
    warning: console.warn,
    warningPii: console.warn,
    info: console.info,
    infoPii: console.info,
    verbose: console.debug,
    verbosePii: console.debug,
  };

  unsupportedMsalInstance = {
    initialize: () => Promise.resolve(),
    initializeWrapperLibrary: () => undefined,
    handleRedirectPromise: () => Promise.resolve(null),
    getAllAccounts: () => [],
    getActiveAccount: () => null,
    setActiveAccount: () => undefined,
    getAccountByHomeId: () => null,
    getAccountByLocalId: () => null,
    getAccountByUsername: () => null,
    getLogger: () => logger,
    setLogger: () => undefined,
    addEventCallback: () => 'msal-disabled-on-lan-http',
    removeEventCallback: () => undefined,
    addPerformanceCallback: () => 'msal-disabled-on-lan-http-performance',
    removePerformanceCallback: () => false,
    enableAccountStorageEvents: () => undefined,
    disableAccountStorageEvents: () => undefined,
    acquireTokenSilent: unsupported,
    acquireTokenPopup: unsupported,
    acquireTokenRedirect: unsupported,
    acquireTokenByCode: unsupported,
    loginPopup: unsupported,
    loginRedirect: unsupported,
    logout: () => Promise.resolve(),
    logoutPopup: () => Promise.resolve(),
    logoutRedirect: () => Promise.resolve(),
    ssoSilent: unsupported,
  } as unknown as MsalAppInstance;

  return unsupportedMsalInstance;
}

function getMsalInstance(): MsalAppInstance {
  if (!msalInstance) {
    if (!canUseBrowserMsalCrypto()) {
      msalInstance = createUnsupportedMsalInstance();
      return msalInstance;
    }

    try {
      msalInstance = new PublicClientApplication(msalConfig);
      msalInstance.initialize().catch((error) => {
        console.error('MSAL initialization error:', error);
      });
    } catch (error) {
      console.warn('MSAL disabled for this browser context:', error);
      msalInstance = createUnsupportedMsalInstance();
    }
  }
  return msalInstance;
}

interface MsalProviderProps {
  children: ReactNode;
}

export function MsalProvider({ children }: MsalProviderProps) {
  const instance = getMsalInstance();
  return <MSALProvider instance={instance}>{children}</MSALProvider>;
}
