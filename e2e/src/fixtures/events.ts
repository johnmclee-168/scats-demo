/*
 * Builders for field events in the Avro record shape (timestamps as epoch millis), with fresh
 * UUID event ids, so tests drive the system through the same Kafka topics as the simulator.
 */
import { randomUUID } from 'node:crypto';

export function detectorCount(siteId: string, regionId: string, detectorId: string, minute: Date, volume: number, occupancyPct: number, eventId = randomUUID()) {
  const start = minute.getTime();
  return {
    eventId,
    siteId,
    regionId,
    eventTime: start + 60_000,
    producedAt: Date.now(),
    detectorId,
    intervalStart: start,
    intervalSeconds: 60,
    volume,
    occupancyPct,
    qualityFlag: null,
  };
}

export function heartbeat(siteId: string, regionId: string, sequence: number) {
  const now = Date.now();
  return { eventId: randomUUID(), siteId, regionId, eventTime: now, producedAt: now, sequence };
}

export function modeChange(siteId: string, regionId: string, eventTime: number, modeAfter: string, eventId = randomUUID()) {
  return {
    eventId,
    siteId,
    regionId,
    eventTime,
    producedAt: Date.now(),
    type: 'MODE_CHANGE',
    modeBefore: null,
    modeAfter,
    detail: null,
  };
}
