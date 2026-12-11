// NFR-02: Site API p95 under 200 ms at demo load. Opt-in (E2E_PERF=1): concurrent viewers repeat
// the UI's calls (map bbox page, site detail, alerts) for a fixed time; reports p50/p95/p99.
import { describe, expect, it } from 'vitest';
import { config } from '../../src/config.js';
import { tokenFor } from '../../src/clients/auth.js';

const DURATION_MS = Number(process.env.E2E_PERF_SECONDS ?? 30) * 1000;
const WORKERS = Number(process.env.E2E_PERF_WORKERS ?? 10);

function percentile(sorted: number[], p: number): number {
  return sorted[Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length))]!;
}

describe.runIf(process.env.E2E_PERF === '1')('NFR-02 Site API latency', () => {
  it(`keeps p95 under 200 ms with ${WORKERS} concurrent users`, async () => {
    const token = await tokenFor('viewer');
    const base = config.siteApiUrl();
    const paths = ['/v1/sites?bbox=150.9,-33.95,151.25,-33.75&limit=500', '/v1/sites/R01-S001', '/v1/alerts?state=open', '/v1/regions/R02/health'];
    const latencies: number[] = [];
    let errors = 0;
    const end = Date.now() + DURATION_MS;
    await Promise.all(
      Array.from({ length: WORKERS }, async (_, w) => {
        for (let i = w; Date.now() < end; i++) {
          const t0 = performance.now();
          const res = await fetch(`${base}${paths[i % paths.length]}`, { headers: { authorization: `Bearer ${token}` } });
          await res.arrayBuffer();
          latencies.push(performance.now() - t0);
          if (!res.ok) errors++;
          await new Promise((r) => setTimeout(r, 100)); // think time: ~10 req/s per user
        }
      }),
    );
    latencies.sort((a, b) => a - b);
    const report = {
      requests: latencies.length,
      errors,
      p50: percentile(latencies, 50).toFixed(1),
      p95: percentile(latencies, 95).toFixed(1),
      p99: percentile(latencies, 99).toFixed(1),
    };
    console.log('NFR-02', JSON.stringify(report));
    expect(errors).toBe(0);
    expect(Number(report.p95)).toBeLessThan(200);
  }, 120_000);
});
