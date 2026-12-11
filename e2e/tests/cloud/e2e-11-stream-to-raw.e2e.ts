// E2E-11 (FR-07): the streaming path works in AWS. The gateway simulator's events go
// Kafka -> bridge -> Kinesis -> Firehose and land in S3 raw/dt=YYYY-MM-DD/hour=HH/ as JSON lines.
import { describe, expect, it } from 'vitest';
import { listKeys, readText } from '../../src/clients/aws.js';
import { eventually } from '../../src/support/eventually.js';
import { cloudEnabled, todayUtc } from './cloud-setup.js';

describe.runIf(cloudEnabled)('E2E-11 stream to raw', () => {
  it('writes recent raw objects under the dt=/hour= prefix', async () => {
    const hour = String(new Date().getUTCHours()).padStart(2, '0');
    const prefix = `raw/dt=${todayUtc()}/hour=${hour}/`;
    const keys = await eventually(() => listKeys(prefix), {
      until: (k) => k.some((o) => Date.now() - o.modified.getTime() < 10 * 60_000),
      timeoutMs: 5 * 60_000,
      intervalMs: 15_000,
      description: `a fresh object under ${prefix}`,
    });
    const newest = keys.sort((a, b) => b.modified.getTime() - a.modified.getTime())[0]!;
    const lines = (await readText(newest.key)).trim().split('\n');
    const first = JSON.parse(lines[0]!);
    expect(['DetectorCount', 'CycleReport', 'Heartbeat', 'ControllerEvent']).toContain(first.eventType);
    expect(first.eventId).toMatch(/^[0-9a-f-]{36}$/);
  });
});
