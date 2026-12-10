// E2E-15 (FR-09): stream and file totals reconcile, and an injected mismatch is reported. A copy of
// one region's file with inflated volumes for one site must show up as MISMATCH for that site only.
import { describe, expect, it } from 'vitest';
import { listKeys, putText, readText, runGlueJob } from '../../src/clients/aws.js';
import { runInsight } from '../../src/clients/insights.js';
import { cloudEnabled, todayUtc } from './cloud-setup.js';

describe.runIf(cloudEnabled)('E2E-15 reconciliation detects a mismatch', () => {
  it('flags only the site whose file total was changed', async () => {
    const day = todayUtc();
    const [file] = await listKeys(`landing/region=R02/date=${day}/counts.csv`);
    expect(file).toBeDefined();
    const lines = (await readText(file!.key)).trim().split('\n');
    const tampered = lines.map((l, i) => {
      const cols = l.split(',');
      return i > 0 && cols[1] === 'R02-S010' ? [...cols.slice(0, 5), String(Number(cols[5]) + 50), cols[6]].join(',') : l;
    });
    await putText(file!.key, tampered.join('\n') + '\n');
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const t3 = await runInsight('T3', { date: day, regionId: 'R02' });
    const rows = t3.rows!.map((r) => Object.fromEntries(t3.columns!.map((c, i) => [c, r[i]])));
    expect(rows.find((r) => r.site_id === 'R02-S010')?.status).toBe('MISMATCH');
    expect(rows.filter((r) => r.status === 'MISMATCH').length).toBe(1);
  }, 30 * 60_000);
});
