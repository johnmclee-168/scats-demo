// Unit tests for the e2e helpers: eventually, runId fixtures and the Avro wire format.
import { describe, expect, it } from 'vitest';
import { eventually } from './eventually.js';
import { minuteStart, newRunId, testIds } from './ids.js';
import { decodeEvent, encodeEvent, schemaType } from '../clients/avro.js';

describe('eventually', () => {
  it('resolves as soon as the function stops throwing', async () => {
    let calls = 0;
    const value = await eventually(
      () => {
        calls += 1;
        if (calls < 3) throw new Error('not yet');
        return 'done';
      },
      { intervalMs: 1, timeoutMs: 1000 },
    );
    expect(value).toBe('done');
    expect(calls).toBe(3);
  });

  it('waits until the predicate holds', async () => {
    let n = 0;
    const value = await eventually(() => ++n, { until: (v) => v >= 4, intervalMs: 1 });
    expect(value).toBe(4);
  });

  it('times out with the description and the last error', async () => {
    await expect(
      eventually(
        () => {
          throw new Error('boom');
        },
        { timeoutMs: 20, intervalMs: 5, description: 'the thing' },
      ),
    ).rejects.toThrow(/the thing: boom/);
  });

  it('times out with the last value when the predicate never holds', async () => {
    await expect(eventually(() => 1, { until: () => false, timeoutMs: 10, intervalMs: 5 })).rejects.toThrow(
      /last value: 1/,
    );
  });
});

describe('ids', () => {
  it('creates unique, prefixed identifiers', () => {
    const a = newRunId();
    const b = newRunId();
    expect(a).not.toEqual(b);
    const ids = testIds(a);
    expect(ids.site(7)).toBe(`${a}-R-S007`);
    expect(ids.detector(ids.site(7), 2, 1)).toBe(`${a}-R-S007-A2-D1`);
  });

  it('floors to the start of the minute', () => {
    expect(minuteStart(new Date('2026-12-10T09:01:59.999Z')).toISOString()).toBe('2026-12-10T09:01:00.000Z');
    expect(minuteStart(Date.parse('2026-12-10T09:02:00Z')).toISOString()).toBe('2026-12-10T09:02:00.000Z');
  });
});

describe('avro wire format', () => {
  const base = {
    eventId: 'e1',
    siteId: 'R01-S001',
    regionId: 'R01',
    eventTime: 1_765_357_200_000,
    producedAt: 1_765_357_200_005,
  };

  it('writes the 5-byte header and round-trips a v2 DetectorCount', () => {
    const bytes = encodeEvent('DetectorCount', {
      ...base,
      detectorId: 'R01-S001-A1-D1',
      intervalStart: 1_765_357_200_000,
      intervalSeconds: 60,
      volume: 12,
      occupancyPct: 20.5,
      qualityFlag: null,
    });
    expect(bytes[0]).toBe(0);
    expect(bytes.readInt32BE(1)).toBe(2);
    expect(decodeEvent('DetectorCount', bytes)).toMatchObject({ volume: 12, schemaVersion: 2 });
  });

  it('reads v1 data with the v2 schema (backward compatible)', () => {
    const bytes = encodeEvent(
      'DetectorCount',
      { ...base, detectorId: 'd', intervalStart: 0, intervalSeconds: 60, volume: 1, occupancyPct: 1 },
      1,
    );
    expect(decodeEvent('DetectorCount', bytes)).toMatchObject({ volume: 1, qualityFlag: null });
  });

  it('rejects a missing header and caches schemas', () => {
    expect(() => decodeEvent('Heartbeat', Buffer.from([1, 2]))).toThrow(/header/);
    expect(schemaType('Heartbeat')).toBe(schemaType('Heartbeat', 1));
  });
});
