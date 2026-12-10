// E2E-14 (FR-08, FR-03, FR-12) - the bad-data drill: a malformed daily file and a stuck detector.
// Bad rows end up in quarantine/ with a reason; the stuck detector is flagged (T2) after curation.
import { describe, expect, it } from 'vitest';
import { listKeys, onGateway, putText, runGlueJob } from '../../src/clients/aws.js';
import { column, runInsight } from '../../src/clients/insights.js';
import { cloudEnabled, todayUtc } from './cloud-setup.js';

describe.runIf(cloudEnabled)('E2E-14 bad data is quarantined, faults are flagged', () => {
  it('quarantines malformed rows and flags a stuck detector', async () => {
    const day = todayUtc();
    const header = 'region_id,site_id,detector_id,interval_start,interval_seconds,volume,occupancy_pct';
    await putText(
      `landing/region=R03/date=${day}/bad-${Date.now()}.csv`,
      `${header}\nR03,R03-S001,R03-S001-A1-D1,not-a-time,900,1,1\nR03,R03-S001,R03-S001-A1-D1,${day}T00:00:00Z,900,-5,10\n`,
    );
    await onGateway(`curl -fsS -X POST -H "X-Control-Token: $(cat /etc/scats-demo/control-token)" "http://localhost:8083/control/detector-fault?detectorId=R03-S002-A1-D1&kind=STUCK&minutes=15"`);
    // 10+ stuck minutes must be produced and delivered before curating.
    await new Promise((r) => setTimeout(r, 13 * 60_000));
    expect(await runGlueJob(day)).toBe('SUCCEEDED');
    const quarantined = await listKeys(`quarantine/dt=${day}/`);
    expect(quarantined.length).toBeGreaterThan(0);
    const t2 = await runInsight('T2', { days: '1', regionId: 'R03' });
    expect(column(t2, 'detector_id')).toContain('R03-S002-A1-D1');
  }, 30 * 60_000);
});
