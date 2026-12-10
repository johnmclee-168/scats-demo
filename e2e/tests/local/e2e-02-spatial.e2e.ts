// E2E-02 (FR-04): PostGIS queries through the API. A bounding box returns only the sites inside it;
// /sites/nearest returns sites in distance order.
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { config } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { newRunId } from '../../src/support/ids.js';
import { createNetwork, randomOrigin, type TestNetwork } from '../../src/fixtures/network.js';

interface SitePage {
  items: Array<{ siteId: string; lat: number; lon: number }>;
  nextCursor: string | null;
}

describe('E2E-02 spatial queries', () => {
  const o = randomOrigin();
  // Three sites 0.01 degrees apart along longitude, and one outside the query box.
  const points = [0, 0.01, 0.02, 0.5].map((d) => ({ lat: o.lat, lon: o.lon + d }));
  let net: TestNetwork;
  beforeAll(async () => {
    net = await createNetwork(newRunId(), points);
  });
  afterAll(async () => net?.cleanup());

  it('returns only the sites inside the bounding box', async () => {
    const bbox = [o.lon - 0.005, o.lat - 0.005, o.lon + 0.025, o.lat + 0.005].join(',');
    const res = await request<SitePage>('GET', `${config.siteApiUrl()}/v1/sites?bbox=${bbox}&limit=500`);
    expect(res.status).toBe(200);
    const ours = res.body.items.filter((s) => s.siteId.startsWith(net.regionId));
    expect(ours.map((s) => s.siteId).sort()).toEqual(net.sites.slice(0, 3).map((s) => s.siteId));
  });

  it('orders nearest sites by distance', async () => {
    const res = await request<Array<{ siteId: string }>>(
      'GET',
      `${config.siteApiUrl()}/v1/sites/nearest?lat=${o.lat}&lon=${o.lon + 0.021}&k=3`,
    );
    expect(res.status).toBe(200);
    expect(res.body.map((s) => s.siteId)).toEqual([net.sites[2]!.siteId, net.sites[1]!.siteId, net.sites[0]!.siteId]);
  });
});
