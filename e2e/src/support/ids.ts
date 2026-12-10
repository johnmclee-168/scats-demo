/*
 * Test isolation: every run gets a unique runId; regions, sites, detectors and events it creates
 * are prefixed with it, so runs never collide on a shared stack and can run in parallel.
 */
import { randomUUID } from 'node:crypto';

export function newRunId(): string {
  return `T${Date.now().toString(36).toUpperCase()}${randomUUID().slice(0, 4).toUpperCase()}`;
}

export function testIds(runId: string) {
  const region = `${runId}-R`;
  const site = (n: number) => `${region}-S${String(n).padStart(3, '0')}`;
  const approach = (siteId: string, a: number) => `${siteId}-A${a}`;
  const detector = (siteId: string, a: number, d: number) => `${approach(siteId, a)}-D${d}`;
  return { region, site, approach, detector };
}

/** Floor a timestamp to the start of its minute (interval starts are minute-aligned). */
export function minuteStart(at: Date | number): Date {
  const ms = typeof at === 'number' ? at : at.getTime();
  return new Date(Math.floor(ms / 60_000) * 60_000);
}
