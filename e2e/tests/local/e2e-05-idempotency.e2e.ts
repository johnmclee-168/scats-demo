// E2E-05 (NFR-04, ADR-008): duplicates and late events never corrupt state. The same eventId twice
// is counted once; an older MODE_CHANGE arriving after a newer one does not overwrite the mode.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { randomUUID } from 'node:crypto';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { disconnectKafka, publish } from '../../src/clients/kafka.js';
import { closeDb, readOnlyQuery } from '../../src/clients/db.js';
import { eventually } from '../../src/support/eventually.js';
import { minuteStart, newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';
import { detectorCount, modeChange } from '../../src/fixtures/events.js';

describe.skipIf(remoteTarget)('E2E-05 duplicates and late events', () => {
  let net: TestNetwork;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin()]);
  });
  afterAll(async () => {
    await net?.cleanup();
    await disconnectKafka();
    await closeDb();
  });

  const processed = async (eventId: string) =>
    (await readOnlyQuery('SELECT 1 FROM processed_event WHERE event_id = $1', [eventId])).length === 1;

  it('counts a duplicated event once in the 15-minute aggregate', async () => {
    const site = net.sites[0]!;
    const detector = site.detectors[0]!;
    // Two distinct minutes in the same 15-minute bucket; the first is sent twice.
    const base = Math.floor((Date.now() - 20 * 60_000) / 900_000) * 900_000;
    const dupId = randomUUID();
    const first = detectorCount(site.siteId, net.regionId, detector, minuteStart(base), 10, 10, dupId);
    const second = detectorCount(site.siteId, net.regionId, detector, minuteStart(base + 60_000), 7, 10);
    await publish('DetectorCount', [first, first, second]);
    await eventually(() => processed(second.eventId), { until: Boolean, timeoutMs: 60_000, description: 'second count processed' });

    const res = await request<Array<{ volume: number }>>(
      'GET',
      `${config.siteApiUrl()}/v1/detectors/${detector}/counts?from=${new Date(base).toISOString()}&interval=900`,
    );
    expect(res.body.map((r) => r.volume)).toEqual([17]);
  });

  it('ignores an older MODE_CHANGE that arrives after a newer one', async () => {
    const siteId = net.sites[0]!.siteId;
    const now = Date.now();
    const newer = modeChange(siteId, net.regionId, now, 'ISOLATED');
    const older = modeChange(siteId, net.regionId, now - 60_000, 'FLASH');
    await publish('ControllerEvent', [newer]);
    await publish('ControllerEvent', [older]);
    await eventually(() => processed(older.eventId), { until: Boolean, timeoutMs: 60_000, description: 'late event processed' });
    const status = await request<{ mode: string }>('GET', `${config.siteApiUrl()}/v1/sites/${siteId}/status`);
    expect(status.body.mode).toBe('ISOLATED');
  });
});
