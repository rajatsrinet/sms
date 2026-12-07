import { PublicClientApplication } from '@azure/msal-browser';
import type { AppConfig } from '../config';

let instance: PublicClientApplication | undefined;

/** Creates the MSAL instance (authorization code flow with PKCE) and finishes a pending redirect. */
export async function initMsal(config: AppConfig): Promise<PublicClientApplication> {
  instance = new PublicClientApplication({
    auth: {
      clientId: config.clientId,
      authority: config.authority,
      knownAuthorities: [new URL(config.authority).host],
      redirectUri: window.location.origin,
      postLogoutRedirectUri: window.location.origin,
    },
    cache: { cacheLocation: 'sessionStorage' },
  });
  await instance.initialize();
  await instance.handleRedirectPromise();
  const accounts = instance.getAllAccounts();
  if (accounts.length > 0 && !instance.getActiveAccount()) {
    instance.setActiveAccount(accounts[0]);
  }
  return instance;
}

export function getMsal(): PublicClientApplication {
  if (!instance) throw new Error('MSAL has not been initialised');
  return instance;
}

/** False while sign-in is not in use (development without Entra). */
export function hasMsal(): boolean {
  return instance !== undefined;
}
