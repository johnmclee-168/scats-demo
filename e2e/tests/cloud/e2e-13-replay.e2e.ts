// E2E-13 (FR-12, NFR-04) - the replay drill: rewind the bridge's Kafka offsets by 2 hours, re-send
// to Kinesis, curate again, and the curated totals for today do not change (no double counting).
import { describe, expect, it } from 'vitest';
import { onGateway, runGlueJob } from '../../src/clients/aws.js';
import { column, runInsight } from '../../src/clients/insights.js';
import { cloudEnabled, todayUtc } from './cloud-setup.js';

const total = async (day: string) =>
  column(await runInsight('T3', { date: day }), 'stream_volume').reduce((a, v) => a + Number(v ?? 0), 0);

describe.runIf(cloudEnabled)('E2E-13 replay without double counting', () => {
  it('keeps totals unchanged after re-sending two hours of events', async () => {
    const day = todayUtc();
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const before = await total(day);
    await onGateway('/opt/scats-demo/replay-bridge.sh 2');
    // Firehose buffers up to 60 s; give the re-sent events time to land before curating again.
    await new Promise((r) => setTimeout(r, 3 * 60_000));
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const after = await total(day);
    expect(after).toBeGreaterThanOrEqual(before); // new minutes may have arrived meanwhile...
    expect(after - before).toBeLessThan(before * 0.05); // ...but nothing was counted twice
  });
});
