// E2E-01 (FR-11, NFR-05): OAuth 2.0 scopes and roles are enforced end to end with real Keycloak
// tokens. No token -> 401; viewer posting a note -> 403; operator -> 201.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { randomUUID } from 'node:crypto';
import { config } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';

describe('E2E-01 authentication and authorisation', () => {
  let net: TestNetwork;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin()]);
  });
  afterAll(async () => net?.cleanup());

  it('rejects requests without a token (401)', async () => {
    const res = await request('GET', `${config.siteApiUrl()}/v1/sites`, { as: null });
    expect(res.status).toBe(401);
  });

  it('forbids a viewer from writing notes (403) and allows an operator (201)', async () => {
    const url = `${config.siteApiUrl()}/v1/sites/${net.sites[0]!.siteId}/notes`;
    const body = { text: 'e2e auth check' };
    const viewer = await request('POST', url, { as: 'viewer', body, headers: { 'Idempotency-Key': randomUUID() } });
    expect(viewer.status).toBe(403);
    const operator = await request('POST', url, { as: 'operator', body, headers: { 'Idempotency-Key': randomUUID() } });
    expect(operator.status).toBe(201);
  });

  it('forbids non-admins from creating regions (403)', async () => {
    const res = await request('POST', `${config.siteApiUrl()}/v1/regions`, {
      as: 'operator',
      body: { regionId: `${net.regionId}-X`, name: 'nope' },
    });
    expect(res.status).toBe(403);
  });
});
