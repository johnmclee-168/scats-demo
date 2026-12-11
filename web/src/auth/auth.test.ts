// OIDC wiring: authorization code flow with the callback path; the callback is completed and the
// code removed from the URL.
import { describe, expect, it, vi } from 'vitest';
import { CALLBACK_PATH, completeLoginIfCallback, createUserManager } from './auth';
import type { UserManager } from 'oidc-client-ts';

describe('auth', () => {
  it('configures the code flow with the callback URL', () => {
    const um = createUserManager({ siteApiUrl: '', insightsApiUrl: '', oidcAuthority: 'http://idp', oidcClientId: 'web', oidcScope: 'openid' });
    expect(um.settings.response_type).toBe('code');
    expect(um.settings.redirect_uri).toBe(`${window.location.origin}${CALLBACK_PATH}`);
  });

  it('returns the stored user outside the callback, and completes the callback', async () => {
    const um = { getUser: vi.fn(async () => null), signinRedirectCallback: vi.fn(async () => ({ access_token: 't' })) };
    await expect(completeLoginIfCallback(um as unknown as UserManager)).resolves.toBeNull();
    window.history.pushState({}, '', `${CALLBACK_PATH}?code=x&state=y`);
    await expect(completeLoginIfCallback(um as unknown as UserManager)).resolves.toEqual({ access_token: 't' });
    expect(window.location.pathname).toBe('/');
  });
});
