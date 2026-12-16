import { Configuration, PopupRequest } from '@azure/msal-browser';

const clientId = process.env.NEXT_PUBLIC_AZURE_CLIENT_ID || '';
const tenantId = process.env.NEXT_PUBLIC_AZURE_TENANT_ID || '';

if (!clientId || !tenantId) {
  if (typeof window !== 'undefined') {
    console.warn('MSAL: NEXT_PUBLIC_AZURE_CLIENT_ID or NEXT_PUBLIC_AZURE_TENANT_ID is not set.');
  }
}

// Same pattern as deep-research-tool: no custom onRedirectNavigate, use MSAL default
export const msalConfig: Configuration = {
  auth: {
    clientId,
    authority: tenantId ? `https://login.microsoftonline.com/${tenantId}` : 'https://login.microsoftonline.com/common',
    redirectUri:
      typeof window !== 'undefined'
        ? (process.env.NEXT_PUBLIC_REDIRECT_URI || window.location.origin + '/auth-callback')
        : process.env.NEXT_PUBLIC_REDIRECT_URI || 'http://localhost:3000/auth-callback',
  },
  cache: {
    cacheLocation: 'sessionStorage',
    storeAuthStateInCookie: false,
  },
};

export const loginRequest: PopupRequest = {
  // openid + profile ensure ID token includes name, given_name, family_name (optional claims)
  scopes: ['openid', 'profile', 'User.Read'],
};
