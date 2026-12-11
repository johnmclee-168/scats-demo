/*
 * Demo target: real Cognito tokens through the classic hosted UI (authorization code + PKCE), done
 * headlessly so API tests use exactly what a browser user gets (custom scopes and groups). Passwords
 * are read from SSM SecureString at run time; nothing is stored in the repo.
 */
import { createHash, randomBytes } from 'node:crypto';
import { GetParameterCommand } from '@aws-sdk/client-ssm';
import { ssm } from './aws.js';
import type { TestUser } from '../config.js';

const env = (n: string) => {
  const v = process.env[n];
  if (!v) throw new Error(`demo target needs ${n} (printed by scripts/demo-up)`);
  return v;
};

const REDIRECT = 'http://localhost:65535/callback';
const SCOPES = 'openid scats-demo/sites:read scats-demo/insights:read scats-demo/notes:write';

export async function cognitoPassword(user: TestUser): Promise<string> {
  const out = await ssm().send(
    new GetParameterCommand({ Name: `/scats-demo-demo/auth/${user}-password`, WithDecryption: true }),
  );
  return out.Parameter!.Value!;
}

class Jar {
  private cookies = new Map<string, string>();
  add(res: Response) {
    for (const c of res.headers.getSetCookie()) {
      const [pair] = c.split(';');
      const i = pair!.indexOf('=');
      this.cookies.set(pair!.slice(0, i), pair!.slice(i + 1));
    }
  }
  header() {
    return [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; ');
  }
}

export async function cognitoToken(user: TestUser): Promise<{ token: string; expiresIn: number }> {
  const domain = `https://${env('E2E_COGNITO_DOMAIN')}`;
  const clientId = env('E2E_COGNITO_CLIENT_ID');
  const verifier = randomBytes(32).toString('base64url');
  const challenge = createHash('sha256').update(verifier).digest('base64url');
  const query = new URLSearchParams({
    response_type: 'code',
    client_id: clientId,
    redirect_uri: REDIRECT,
    scope: SCOPES,
    state: randomBytes(8).toString('hex'),
    code_challenge: challenge,
    code_challenge_method: 'S256',
  });
  const jar = new Jar();
  const page = await fetch(`${domain}/login?${query}`, { redirect: 'manual' });
  jar.add(page);
  const html = await page.text();
  const csrf = /name="_csrf" value="([^"]+)"/.exec(html)?.[1];
  if (!csrf) throw new Error('Cognito hosted UI: no CSRF token (is managed login v1 enabled?)');
  const login = await fetch(`${domain}/login?${query}`, {
    method: 'POST',
    redirect: 'manual',
    headers: { 'content-type': 'application/x-www-form-urlencoded', cookie: jar.header() },
    body: new URLSearchParams({ _csrf: csrf, username: user, password: await cognitoPassword(user), signInSubmitButton: 'Sign in' }),
  });
  const location = login.headers.get('location') ?? '';
  const code = new URL(location, domain).searchParams.get('code');
  if (!code) throw new Error(`Cognito login for ${user} failed: ${login.status}`);
  const token = await fetch(`${domain}/oauth2/token`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'authorization_code', client_id: clientId, code, redirect_uri: REDIRECT, code_verifier: verifier }),
  });
  if (!token.ok) throw new Error(`Cognito token exchange failed: ${token.status}`);
  const body = (await token.json()) as { access_token: string; expires_in: number };
  return { token: body.access_token, expiresIn: body.expires_in };
}
