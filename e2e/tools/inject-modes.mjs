#!/usr/bin/env node
/*
 * Publishes controller MODE_CHANGE events to Kafka for a list of sites, in the same Avro wire format
 * and topic the simulator uses (encoding shared with the e2e suites via src/clients/avro.ts). Used by
 * demo_signal_injection.sh to show FLEXILINK / ISOLATED / FLASH on the map during a local demo.
 *
 *   node tools/inject-modes.mjs <MODE> <siteId:regionId> [...]
 *   E2E_KAFKA_BROKERS (default localhost:9092)
 *
 * Synthetic events only; the status processor applies them through its normal idempotent path.
 */
import { randomUUID } from 'node:crypto';
import kafkajs from 'kafkajs';
import { encodeEvent, TOPICS } from '../src/clients/avro.ts';

const MODES = ['MASTERLINK', 'FLEXILINK', 'ISOLATED', 'FLASH'];
const [mode, ...targets] = process.argv.slice(2);
if (!MODES.includes(mode) || targets.length === 0) {
  console.error(`usage: inject-modes.mjs <${MODES.join('|')}> <siteId:regionId> [...]`);
  process.exit(2);
}

const kafka = new kafkajs.Kafka({
  clientId: 'scats-demo-injector',
  brokers: (process.env.E2E_KAFKA_BROKERS ?? 'localhost:9092').split(','),
  logLevel: kafkajs.logLevel.WARN,
});
const producer = kafka.producer({ allowAutoTopicCreation: false });
await producer.connect();
try {
  const now = Date.now();
  await producer.send({
    topic: TOPICS.ControllerEvent,
    messages: targets.map((t) => {
      const [siteId, regionId] = t.split(':');
      const event = {
        eventId: randomUUID(),
        siteId,
        regionId,
        eventTime: now,
        producedAt: now,
        type: 'MODE_CHANGE',
        modeBefore: null,
        modeAfter: mode,
        detail: 'demo injection (demo_signal_injection.sh)',
      };
      return { key: siteId, value: encodeEvent('ControllerEvent', event) };
    }),
  });
  console.log(`published ${targets.length} MODE_CHANGE -> ${mode}`);
} finally {
  await producer.disconnect();
}
