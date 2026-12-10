// E2E-06 (FR-11, NFR-04, NFR-05): safe writes. The same Idempotency-Key twice -> one note and one
// audit record; a stale If-Match version on a site update -> 412 (decision: 412, not 409; see CLAUDE.md).
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { randomUUID } from 'node:crypto';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { readOnlyQuery, closeDb } from '../../src/clients/db.js';
import { newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';

describe('E2E-06 idempotent notes and optimistic locking', () => {
  let net: TestNetwork;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin()]);
  });
  afterAll(async () => {
    await net?.cleanup();
    await closeDb();
  });

  it('replays a note write with the same Idempotency-Key', async () => {
    const url = `${config.siteApiUrl()}/v1/sites/${net.sites[0]!.siteId}/notes`;
    const opts = { as: 'operator' as const, body: { text: 'loop D1 replaced' }, headers: { 'Idempotency-Key': randomUUID() } };
    const first = await request<{ noteId: string }>('POST', url, opts);
    const second = await request<{ noteId: string }>('POST', url, opts);
    expect(first.status).toBe(201);
    expect(second.status).toBe(200);
    expect(second.body.noteId).toBe(first.body.noteId);
    const notes = await request<unknown[]>('GET', url);
    expect(notes.body).toHaveLength(1);
    if (remoteTarget) return; // the audit-log check reads the database, which is private in AWS
    const audit = await readOnlyQuery<{ n: string }>(
      "SELECT count(*) AS n FROM audit_log WHERE action = 'note.create' AND detail->>'noteId' = $1",
      [first.body.noteId],
    );
    expect(Number(audit[0]!.n)).toBe(1);
  });

  it('rejects a stale If-Match version', async () => {
    const url = `${config.siteApiUrl()}/v1/sites/${net.sites[0]!.siteId}`;
    const current = await request('GET', url);
    const etag = current.headers.get('etag')!;
    const ok = await request('PATCH', url, { as: 'admin', body: { name: 'renamed' }, headers: { 'If-Match': etag } });
    expect(ok.status).toBe(200);
    const stale = await request('PATCH', url, { as: 'admin', body: { name: 'again' }, headers: { 'If-Match': etag } });
    expect(stale.status).toBe(412);
    const missing = await request('PATCH', url, { as: 'admin', body: { name: 'again' } });
    expect(missing.status).toBe(428);
  });
});
