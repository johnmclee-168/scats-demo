/*
 * Test data through the public API only: creates a runId-prefixed region with sites (admin token)
 * and removes it afterwards (deleting the region cascades to its sites). Coordinates default to a
 * random spot far from the seeded network, so parallel runs never overlap.
 */
import { config } from '../config.js';
import { request } from '../clients/api.js';
import { testIds } from '../support/ids.js';

export interface TestSite {
  siteId: string;
  lat: number;
  lon: number;
  detectors: string[];
}

export interface TestNetwork {
  regionId: string;
  sites: TestSite[];
  cleanup: () => Promise<void>;
}

/** A random origin in western NSW (no seeded sites there), unique per run. */
export function randomOrigin(): { lat: number; lon: number } {
  return { lat: -31 - Math.random() * 2, lon: 145 + Math.random() * 3 };
}

export async function createNetwork(
  runId: string,
  points: Array<{ lat: number; lon: number }>,
  detectorsPerApproach = 1,
): Promise<TestNetwork> {
  const ids = testIds(runId);
  const base = config.siteApiUrl();
  const region = await request('POST', `${base}/v1/regions`, {
    as: 'admin',
    body: { regionId: ids.region, name: `e2e ${runId}` },
  });
  if (region.status !== 201) throw new Error(`create region failed: ${region.status} ${JSON.stringify(region.body)}`);
  const sites: TestSite[] = [];
  for (const [i, p] of points.entries()) {
    const siteId = ids.site(i + 1);
    const approaches = [1, 2].map((a) => ({
      approachId: ids.approach(siteId, a),
      direction: a === 1 ? 'N' : 'S',
      detectors: Array.from({ length: detectorsPerApproach }, (_, d) => ({
        detectorId: ids.detector(siteId, a, d + 1),
        strategic: d === 0,
      })),
    }));
    const res = await request('POST', `${base}/v1/sites`, {
      as: 'admin',
      body: { siteId, regionId: ids.region, name: `e2e site ${i + 1}`, lat: p.lat, lon: p.lon, approaches },
    });
    if (res.status !== 201) throw new Error(`create site failed: ${res.status} ${JSON.stringify(res.body)}`);
    sites.push({ siteId, ...p, detectors: approaches.flatMap((a) => a.detectors.map((d) => d.detectorId)) });
  }
  return {
    regionId: ids.region,
    sites,
    cleanup: async () => {
      await request('DELETE', `${base}/v1/regions/${ids.region}`, { as: 'admin' });
    },
  };
}
