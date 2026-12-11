// E2E-18 (FR-02, FR-12, FR-13, NFR-01): the full demo story in the cloud. A region link loss on the
// gateway simulator turns all its sites FLEXILINK within 75 s, they recover after the window, and
// the period's counts reach the lake: after a Glue run, T3 reconciles that region for today.
import { describe, expect, it } from 'vitest';
import { config } from '../../src/config.js';
import { request } from '../../src/clients/api.js';
import { onGateway, runGlueJob } from '../../src/clients/aws.js';
import { column, runInsight } from '../../src/clients/insights.js';
import { eventually } from '../../src/support/eventually.js';

interface Health {
  linkState: string;
  sitesByMode: Record<string, number>;
}

describe.runIf(config.target === 'demo')('E2E-18 live drill on AWS', () => {
  it('falls back, recovers and lands in the lake', async () => {
    const health = () => request<Health>('GET', `${config.siteApiUrl()}/v1/regions/R03/health`);
    await onGateway(
      'curl -fsS -X POST -H "X-Control-Token: $(cat /etc/scats-demo/control-token)" "http://localhost:8083/control/link-loss?regionId=R03&seconds=60"',
    );
    await eventually(health, {
      until: (h) => h.body.linkState === 'LINK_LOST' && h.body.sitesByMode.FLEXILINK === 40,
      timeoutMs: 75_000,
      intervalMs: 3_000,
      description: 'R03 link lost',
    });
    await eventually(health, {
      until: (h) => h.body.linkState === 'UP' && h.body.sitesByMode.FLEXILINK === 0,
      timeoutMs: 120_000,
      intervalMs: 5_000,
      description: 'R03 recovered',
    });
    const day = new Date().toISOString().slice(0, 10);
    await onGateway(
      `curl -fsS -X POST -H "X-Control-Token: $(cat /etc/scats-demo/control-token)" "http://localhost:8083/control/daily-files?date=${day}"`,
    );
    await new Promise((r) => setTimeout(r, 2 * 60_000)); // Firehose buffer
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const statuses = column(await runInsight('T3', { date: day, regionId: 'R03' }), 'status');
    expect(statuses.length).toBe(40);
    expect(statuses.filter((s) => s === 'MATCH').length).toBeGreaterThanOrEqual(36);
  }, 30 * 60_000);
});
