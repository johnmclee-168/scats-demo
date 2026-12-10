/*
 * Avro encoding of traffic events in the SERDE_MODE=local wire format shared with the Java
 * services: magic byte 0x00, 4-byte big-endian schema version, Avro binary body. Schemas are read
 * from /schemas/avro, the single source of truth.
 */
import avro from 'avsc';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const schemaDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../schemas/avro');

export type EventName = 'DetectorCount' | 'CycleReport' | 'ControllerEvent' | 'Heartbeat';

export const TOPICS: Record<EventName, string> = {
  DetectorCount: 'scats-demo.detector-count.v1',
  CycleReport: 'scats-demo.cycle-report.v1',
  ControllerEvent: 'scats-demo.controller-event.v1',
  Heartbeat: 'scats-demo.heartbeat.v1',
};

export const LATEST_VERSION: Record<EventName, number> = {
  DetectorCount: 2,
  CycleReport: 1,
  ControllerEvent: 1,
  Heartbeat: 1,
};

const cache = new Map<string, avro.Type>();

export function schemaType(name: EventName, version = LATEST_VERSION[name]): avro.Type {
  const key = `${name}.v${version}`;
  let type = cache.get(key);
  if (!type) {
    const json = JSON.parse(fs.readFileSync(path.join(schemaDir, `${key}.avsc`), 'utf8'));
    type = avro.Type.forSchema(json);
    cache.set(key, type);
  }
  return type;
}

export function encodeEvent(
  name: EventName,
  record: Record<string, unknown>,
  version = LATEST_VERSION[name],
): Buffer {
  const header = Buffer.alloc(5);
  header.writeUInt8(0, 0);
  header.writeInt32BE(version, 1);
  return Buffer.concat([header, schemaType(name, version).toBuffer({ ...record, schemaVersion: version })]);
}

export function decodeEvent(name: EventName, bytes: Buffer): Record<string, unknown> {
  if (bytes.length < 5 || bytes.readUInt8(0) !== 0) throw new Error('invalid local Avro header');
  const version = bytes.readInt32BE(1);
  const writer = schemaType(name, version);
  const reader = schemaType(name);
  const resolver = reader.createResolver(writer);
  return reader.fromBuffer(bytes.subarray(5), resolver) as Record<string, unknown>;
}
