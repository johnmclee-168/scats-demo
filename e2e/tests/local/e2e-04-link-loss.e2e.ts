// E2E-04 (FR-02, FR-12, NFR-12) - the link-loss drill: heartbeats stop -> the site becomes FLEXILINK
// with an open LINK_LOST alert; heartbeats resume -> MASTERLINK and the alert closes with a
// duration. scripts/drill-link-loss runs this same scenario.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { disconnectKafka, publish } from '../../src/clients/kafka.js';
import { eventually } from '../../src/support/eventually.js';
import { newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';
import { heartbeat } from '../../src/fixtures/events.js';

interface Status {
  mode: string;
}
interface Alert {
  type: string;
  openedAt: string;
  closedAt: string | null;
}

describe.skipIf(remoteTarget)('E2E-04 region link loss and recovery', () => {
  let net: TestNetwork;
  let seq = 0;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), [randomOrigin(), randomOrigin()]);
  });
  afterAll(async () => {
    await net?.cleanup();
    await disconnectKafka();
  });

  const beat = () => publish('Heartbeat', net.sites.map((s) => heartbeat(s.siteId, net.regionId, ++seq)));
  const status = (siteId: string) => request<Status>('GET', `${config.siteApiUrl()}/v1/sites/${siteId}/status`);
  const alerts = (siteId: string) => request<Alert[]>('GET', `${config.siteApiUrl()}/v1/alerts?state=all&siteId=${siteId}`);

  it('falls back to FLEXILINK when heartbeats stop and recovers when they resume', async () => {
    await beat();
    const site = net.sites[0]!.siteId;
    // Heartbeats stop: within threshold (30 s) + check interval (5 s) + processing, the site falls back.
    await eventually(() => status(site), { until: (r) => r.body.mode === 'FLEXILINK', timeoutMs: 75_000, intervalMs: 2_000, description: 'FLEXILINK after heartbeats stop' });
    const open = await alerts(site);
    expect(open.body.filter((a) => a.type === 'LINK_LOST' && a.closedAt === null)).toHaveLength(1);
    // Each site falls back in its own transaction, so the region reaches "both sites FLEXILINK,
    // link lost" a moment after the first site does: wait for it rather than read it once.
    const health = await eventually(
      () =>
        request<{ linkState: string; sitesByMode: Record<string, number> }>(
          'GET',
          `${config.siteApiUrl()}/v1/regions/${net.regionId}/health`,
        ),
      {
        until: (r) => r.body.sitesByMode.FLEXILINK === 2 && r.body.linkState === 'LINK_LOST',
        timeoutMs: 20_000,
        intervalMs: 1_000,
        description: 'region health: both sites FLEXILINK, link lost',
      },
    );
    expect(health.body.sitesByMode.FLEXILINK).toBe(2);
    expect(health.body.linkState).toBe('LINK_LOST');

    // Heartbeats resume.
    await eventually(
      async () => {
        await beat();
        return status(site);
      },
      { until: (r) => r.body.mode === 'MASTERLINK', timeoutMs: 30_000, intervalMs: 2_000, description: 'MASTERLINK after heartbeats resume' },
    );
    const closed = (await alerts(site)).body.find((a) => a.type === 'LINK_LOST')!;
    expect(closed.closedAt).not.toBeNull();
    expect(Date.parse(closed.closedAt!) - Date.parse(closed.openedAt)).toBeGreaterThan(0);
  });
});
