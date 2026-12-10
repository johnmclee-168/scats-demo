// E2E-07 (FR-05, NFR-12): an ArcGIS outage never blocks writes. With the stub down, a site is still
// created (lga null); when the stub recovers, the retry fills in the LGA.
import { afterAll, describe, expect, it } from 'vitest';
import { config, remoteTarget } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { eventually } from '../../src/support/eventually.js';
import { newRunId } from '../../src/support/ids.js';
import { createNetwork, type TestNetwork } from '../../src/fixtures/network.js';

async function stub(mode: 'up' | 'down') {
  const res = await fetch(`${config.arcgisStubUrl()}/__control`, { method: 'POST', body: JSON.stringify({ mode }) });
  expect(res.status).toBe(200);
}

describe.skipIf(remoteTarget)('E2E-07 ArcGIS outage does not block writes', () => {
  let net: TestNetwork | undefined;
  afterAll(async () => {
    await stub('up');
    await net?.cleanup();
  });

  it('creates the site while ArcGIS is down and enriches it after recovery', async () => {
    await stub('down');
    // Inside the stub's synthetic "City of Parramatta" box.
    net = await createNetwork(newRunId(), [{ lat: -33.80 + Math.random() * 0.01, lon: 151.0 + Math.random() * 0.01 }]);
    const url = `${config.siteApiUrl()}/v1/sites/${net.sites[0]!.siteId}`;
    const before = await request<{ site: { lga: string | null } }>('GET', url);
    expect(before.status).toBe(200);
    expect(before.body.site.lga).toBeNull();

    await stub('up');
    const after = await eventually(() => request<{ site: { lga: string | null } }>('GET', url), {
      until: (r) => r.body.site.lga !== null,
      timeoutMs: 60_000,
      intervalMs: 2_000,
      description: 'LGA enrichment after ArcGIS recovery',
    });
    expect(after.body.site.lga).toBe('City of Parramatta');
  });
});
