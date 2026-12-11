// E2E-00 smoke (STAGE setup): every service reports healthy and the local identity provider issues
// tokens carrying the demo scopes and roles. Proves the local stack is wired up before any scenario runs.
import { describe, expect, it } from 'vitest';
import { config, remoteTarget } from '../../src/config.js';
import { claims, tokenFor } from '../../src/clients/auth.js';

const services = [
  ['site-api', config.siteApiUrl],
  ['insights-api', config.insightsApiUrl],
  ['simulator', config.simulatorUrl],
  ['status-processor', config.statusProcessorUrl],
] as const;

describe.skipIf(remoteTarget)('E2E-00 local stack smoke', () => {
  it.each(services)('%s is ready', async (_name, url) => {
    const res = await fetch(`${url()}/actuator/health/readiness`);
    expect(res.status).toBe(200);
    expect(await res.json()).toMatchObject({ status: 'UP' });
  });

  it('issues tokens with demo scopes and roles', async () => {
    const c = claims(await tokenFor('operator'));
    expect(String(c.scope)).toContain('notes:write');
    expect((c.realm_access as { roles: string[] }).roles).toEqual(expect.arrayContaining(['operator', 'viewer']));
  });
});
