// E2E-12 (FR-08, FR-10): the batch path. The gateway simulator writes today's daily files to
// landing/, the Glue job curates and reconciles them, and the Insights API (Athena engine) returns
// T3 for today with most sites matching (the stream can trail the file by the Firehose buffer).
import { describe, expect, it } from 'vitest';
import { listKeys, onGateway, runGlueJob } from '../../src/clients/aws.js';
import { column, runInsight } from '../../src/clients/insights.js';
import { cloudEnabled, todayUtc } from './cloud-setup.js';

describe.runIf(cloudEnabled)('E2E-12 batch path to Athena', () => {
  it('curates, reconciles and serves T3 for today', async () => {
    const day = todayUtc();
    await onGateway(`curl -fsS -X POST -H "X-Control-Token: $(cat /etc/scats-demo/control-token)" "http://localhost:8083/control/daily-files?date=${day}"`);
    expect((await listKeys(`landing/region=R01/date=${day}/`)).length).toBe(1);
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const t3 = await runInsight('T3', { date: day });
    expect(t3.status).toBe('SUCCEEDED');
    const statuses = column(t3, 'status');
    expect(statuses.length).toBeGreaterThanOrEqual(100);
    expect(statuses.filter((s) => s === 'MATCH').length / statuses.length).toBeGreaterThan(0.9);
  });
});
