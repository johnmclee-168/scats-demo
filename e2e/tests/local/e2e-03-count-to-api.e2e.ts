// E2E-03 (FR-03, NFR-01): a DetectorCount published to Kafka reaches PostgreSQL through the status
// processor and is served by the Site API within 60 s, as a 1-minute row and in its 15-minute bucket.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { disconnectKafka, publish } from '../../src/clients/kafka.js';
import { eventually } from '../../src/support/eventually.js';
import { minuteStart, newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';
import { detectorCount } from '../../src/fixtures/events.js';

interface CountPoint {
  intervalStart: string;
  intervalSeconds: number;
  volume: number;
  ds: number | null;
}

describe.skipIf(remoteTarget)('E2E-03 detector count to API', () => {
  let net: TestNetwork;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin()]);
  });
  afterAll(async () => {
    await net?.cleanup();
    await disconnectKafka();
  });

  it('serves the 1-minute count and the 15-minute aggregate within 60 s', async () => {
    const site = net.sites[0]!;
    const detector = site.detectors[0]!; // strategic (D1)
    const minute = minuteStart(Date.now() - 60_000);
    const started = Date.now();
    await publish('DetectorCount', [detectorCount(site.siteId, net.regionId, detector, minute, 17, 25.5)]);

    const from = new Date(minute.getTime() - 15 * 60_000).toISOString();
    const counts = await eventually(
      () => request<CountPoint[]>('GET', `${config.siteApiUrl()}/v1/detectors/${detector}/counts?from=${from}`),
      { until: (r) => r.body.length > 0, timeoutMs: 60_000, description: '1-minute count via the API' },
    );
    expect(Date.now() - started).toBeLessThan(60_000);
    expect(counts.body).toHaveLength(1);
    expect(counts.body[0]).toMatchObject({ intervalSeconds: 60, volume: 17 });
    expect(Date.parse(counts.body[0]!.intervalStart)).toBe(minute.getTime());
    expect(counts.body[0]!.ds).toBeCloseTo(0.51, 2); // occupancy 25.5% / default green ratio 0.5

    const bucket = await request<CountPoint[]>('GET', `${config.siteApiUrl()}/v1/detectors/${detector}/counts?from=${from}&interval=900`);
    expect(bucket.body.map((c) => c.volume)).toEqual([17]);
  });
});
