/*
 * Real tokens for the e2e tests (no auth bypass): locally, the OAuth 2.0 password grant against the
 * Keycloak test client; with E2E_TARGET=demo, Cognito's hosted UI code flow (cognito.ts).
 */
import { config, type TestUser } from '../config.js';
import { cognitoToken } from './cognito.js';

const cache = new Map<TestUser, { token: string; expiresAt: number }>();

export async function tokenFor(user: TestUser): Promise<string> {
  const cached = cache.get(user);
  if (cached && cached.expiresAt > Date.now() + 30_000) return cached.token;
  if (config.target === 'demo') {
    const { token, expiresIn } = await cognitoToken(user);
    cache.set(user, { token, expiresAt: Date.now() + expiresIn * 1000 });
    return token;
  }
  const res = await fetch(`${config.oidcIssuer()}/protocol/openid-connect/token`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'password',
      client_id: config.oidcClientId(),
      username: user,
      password: config.password(user),
      scope: 'openid',
    }),
  });
  if (!res.ok) throw new Error(`token request for ${user} failed: ${res.status} ${await res.text()}`);
  const body = (await res.json()) as { access_token: string; expires_in: number };
  cache.set(user, { token: body.access_token, expiresAt: Date.now() + body.expires_in * 1000 });
  return body.access_token;
}

/** Decodes the payload of a JWT without verifying it (for assertions on claims only). */
export function claims(token: string): Record<string, unknown> {
  const payload = token.split('.')[1];
  if (!payload) throw new Error('not a JWT');
  return JSON.parse(Buffer.from(payload, 'base64url').toString('utf8'));
}
