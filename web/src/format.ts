/*
 * Pure display helpers: times in en-AU, "how long ago", and the geometry and text summary of the
 * detector-counts chart (so the chart always has an equivalent text description).
 */
import type { CountPoint } from './model';

export function timeOf(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleTimeString('en-AU') : '—';
}

export function dateTimeOf(iso: string | null | undefined): string {
  return iso ? new Date(iso).toLocaleString('en-AU', { dateStyle: 'medium', timeStyle: 'short' }) : '—';
}

/** "12 s ago", "4 min ago", "3 h ago", or "never" when there is no time. */
export function ageText(iso: string | null | undefined, now: Date): string {
  if (!iso) return 'never';
  const s = Math.max(0, Math.round((now.getTime() - new Date(iso).getTime()) / 1000));
  if (s < 120) return `${s} s ago`;
  if (s < 7200) return `${Math.round(s / 60)} min ago`;
  return `${Math.round(s / 3600)} h ago`;
}

export interface CountsChart {
  /** SVG polyline points for volume, oldest to newest, in a width x height box. */
  points: string;
  maxVolume: number;
  summary: string;
}

/** Line geometry and a text summary (latest, peak, average) for detector counts. */
export function countsChart(counts: CountPoint[], width: number, height: number): CountsChart {
  if (counts.length === 0) {
    return { points: '', maxVolume: 0, summary: 'No counts in the last 48 hours.' };
  }
  const sorted = [...counts].sort((a, b) => a.intervalStart.localeCompare(b.intervalStart));
  const maxVolume = Math.max(1, ...sorted.map((c) => c.volume));
  const step = sorted.length > 1 ? width / (sorted.length - 1) : 0;
  const points = sorted
    .map((c, i) => `${(i * step).toFixed(1)},${(height - (c.volume / maxVolume) * height).toFixed(1)}`)
    .join(' ');
  const latest = sorted[sorted.length - 1]!;
  const peak = sorted.reduce((a, b) => (b.volume > a.volume ? b : a));
  const avg = Math.round(sorted.reduce((a, c) => a + c.volume, 0) / sorted.length);
  const minutes = Math.round(latest.intervalSeconds / 60);
  const summary =
    `${sorted.length} intervals of ${minutes} min. Latest ${latest.volume} vehicles at ${timeOf(latest.intervalStart)}` +
    ` (occupancy ${latest.occupancyPct}%${latest.ds == null ? '' : `, DS ${latest.ds}`}). ` +
    `Peak ${peak.volume} at ${timeOf(peak.intervalStart)}; average ${avg}.`;
  return { points, maxVolume, summary };
}
