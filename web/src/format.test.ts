// Display helpers: ages, times and the detector-counts chart with its text summary.
import { describe, expect, it } from 'vitest';
import { ageText, countsChart, dateTimeOf, timeOf } from './format';
import type { CountPoint } from './model';

const point = (start: string, volume: number, ds: number | null = 0.5): CountPoint => ({
  intervalStart: start,
  intervalSeconds: 900,
  volume,
  occupancyPct: 12.5,
  ds,
  qualityFlag: 'OK',
  rollingAvgVolume: volume,
});

describe('format', () => {
  it('describes how long ago, or never', () => {
    const now = new Date('2026-12-11T03:00:00Z');
    expect(ageText(null, now)).toBe('never');
    expect(ageText('2026-12-11T02:59:48Z', now)).toBe('12 s ago');
    expect(ageText('2026-12-11T02:56:00Z', now)).toBe('4 min ago');
    expect(ageText('2026-12-11T00:00:00Z', now)).toBe('3 h ago');
    expect(ageText('2026-12-11T03:00:05Z', now)).toBe('0 s ago');
  });

  it('formats times and shows a dash when absent', () => {
    expect(timeOf(undefined)).toBe('—');
    expect(dateTimeOf(null)).toBe('—');
    expect(timeOf('2026-12-11T03:00:00Z')).toMatch(/\d/);
    expect(dateTimeOf('2026-12-11T03:00:00Z')).toMatch(/2026/);
  });

  it('draws counts oldest to newest, scaled to the peak, with a text summary', () => {
    const c = countsChart([point('2026-12-11T01:00:00Z', 50), point('2026-12-11T00:45:00Z', 100), point('2026-12-11T01:15:00Z', 0, null)], 200, 100);
    expect(c.points).toBe('0.0,0.0 100.0,50.0 200.0,100.0');
    expect(c.maxVolume).toBe(100);
    expect(c.summary).toContain('3 intervals of 15 min');
    expect(c.summary).toContain('Latest 0 vehicles');
    expect(c.summary).not.toContain('DS');
    expect(c.summary).toContain('Peak 100');
    expect(c.summary).toContain('average 50');
  });

  it('handles a single point and no data', () => {
    expect(countsChart([point('2026-12-11T01:00:00Z', 7)], 200, 100).points).toBe('0.0,0.0');
    expect(countsChart([point('2026-12-11T01:00:00Z', 7)], 200, 100).summary).toContain('DS 0.5');
    expect(countsChart([], 200, 100)).toEqual({ points: '', maxVolume: 0, summary: 'No counts in the last 48 hours.' });
  });
});
