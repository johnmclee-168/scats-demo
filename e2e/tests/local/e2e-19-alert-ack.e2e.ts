// E2E-19 (FR-16, NFR-05): operator acknowledgement of alerts and readable note authors, through the
// public API. A controller-reported FLASH opens a MODE_CHANGE alert; a viewer cannot acknowledge it
// (403); an operator can, with a comment; a second acknowledgement (admin) returns the first one
// unchanged and writes no second audit record; returning to MASTERLINK closes the alert and keeps
// the acknowledgement. Notes carry the author's display name.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { randomUUID } from 'node:crypto';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { closeDb, readOnlyQuery } from '../../src/clients/db.js';
import { disconnectKafka, publish } from '../../src/clients/kafka.js';
import { eventually } from '../../src/support/eventually.js';
import { newRunId } from '../../src/support/ids.js';
import { modeChange } from '../../src/fixtures/events.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';

interface Alert {
  alertId: string;
  type: string;
  detail: string | null;
  closedAt: string | null;
  acknowledgedAt: string | null;
  acknowledgedBy: string | null;
  ackComment: string | null;
}

describe.skipIf(remoteTarget)('E2E-19 alert acknowledgement and note authors', () => {
  let net: TestNetwork;
  let siteId: string;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin()]);
    siteId = net.sites[0]!.siteId;
  });
  afterAll(async () => {
    await net?.cleanup();
    await disconnectKafka();
    await closeDb();
  });

  const alertsOf = async (state: 'open' | 'all') =>
    (await request<Alert[]>('GET', `${config.siteApiUrl()}/v1/alerts?siteId=${siteId}&state=${state}`)).body;

  it('acknowledges once (first wins, audited once) and keeps it after the alert closes', async () => {
    await publish('ControllerEvent', [modeChange(siteId, net.regionId, Date.now(), 'FLASH')]);
    const [alert] = await eventually(() => alertsOf('open'), {
      until: (a) => a.some((x) => x.type === 'MODE_CHANGE'),
      timeoutMs: 60_000,
      description: 'MODE_CHANGE alert for FLASH',
    });
    expect(alert).toMatchObject({ type: 'MODE_CHANGE', detail: 'FLASH', acknowledgedAt: null });
    const url = `${config.siteApiUrl()}/v1/alerts/${alert!.alertId}/acknowledgement`;

    expect((await request('PUT', url, { as: 'viewer', body: { comment: 'x' } })).status).toBe(403);
    expect((await request('PUT', url, { as: null })).status).toBe(401);

    const first = await request<Alert>('PUT', url, { as: 'operator', body: { comment: 'crew dispatched' } });
    expect(first.status).toBe(200);
    expect(first.body).toMatchObject({ acknowledgedBy: 'operator', ackComment: 'crew dispatched', closedAt: null });

    const again = await request<Alert>('PUT', url, { as: 'admin', body: { comment: 'second' } });
    expect(again.status).toBe(200);
    expect(again.body).toMatchObject({ acknowledgedBy: 'operator', ackComment: 'crew dispatched', acknowledgedAt: first.body.acknowledgedAt });

    const audits = await readOnlyQuery<{ n: string }>(
      "SELECT count(*) AS n FROM audit_log WHERE action = 'alert.acknowledge' AND target = $1",
      [`alert:${alert!.alertId}`],
    );
    expect(Number(audits[0]!.n)).toBe(1);

    expect((await request('PUT', `${config.siteApiUrl()}/v1/alerts/${randomUUID()}/acknowledgement`, { as: 'operator' })).status).toBe(404);
    expect((await request('PUT', `${config.siteApiUrl()}/v1/alerts/not-a-uuid/acknowledgement`, { as: 'operator' })).status).toBe(400);

    await publish('ControllerEvent', [modeChange(siteId, net.regionId, Date.now() + 1_000, 'MASTERLINK')]);
    const closed = await eventually(() => alertsOf('all'), {
      until: (a) => a.some((x) => x.alertId === alert!.alertId && x.closedAt !== null),
      timeoutMs: 60_000,
      description: 'alert closed after MASTERLINK',
    });
    expect(closed.find((x) => x.alertId === alert!.alertId)).toMatchObject({ acknowledgedBy: 'operator', ackComment: 'crew dispatched' });
  });

  it('records the display name of the note author', async () => {
    const res = await request<{ authorName: string }>('POST', `${config.siteApiUrl()}/v1/sites/${siteId}/notes`, {
      as: 'operator',
      body: { text: 'checked on site' },
      headers: { 'Idempotency-Key': randomUUID() },
    });
    expect(res.status).toBe(201);
    expect(res.body.authorName).toBe('operator');
  });
});
