/*
 * OpenID Connect login (authorization code + PKCE) with oidc-client-ts. Works with Keycloak locally
 * and Cognito in AWS; only config.json differs. Tokens live in session storage for the tab.
 */
import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts';
import type { AppConfig } from '../config';

export const CALLBACK_PATH = '/callback';

export function createUserManager(cfg: AppConfig): UserManager {
  return new UserManager({
    authority: cfg.oidcAuthority,
    client_id: cfg.oidcClientId,
    redirect_uri: `${window.location.origin}${CALLBACK_PATH}`,
    post_logout_redirect_uri: window.location.origin,
    response_type: 'code',
    scope: cfg.oidcScope,
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
    automaticSilentRenew: true,
  });
}

/** Completes the redirect from the identity provider, then removes the code from the URL. */
export async function completeLoginIfCallback(um: UserManager): Promise<User | null> {
  if (window.location.pathname !== CALLBACK_PATH) return um.getUser();
  const user = await um.signinRedirectCallback();
  window.history.replaceState({}, document.title, '/');
  return user;
}
