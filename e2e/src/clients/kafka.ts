/*
 * Kafka producer for the e2e tests: publishes Avro events (local wire format) keyed by siteId,
 * exactly as the simulator does, so the system is driven through its public topics.
 */
import { Kafka, logLevel, type Producer } from 'kafkajs';
import { config } from '../config.js';
import { encodeEvent, TOPICS, type EventName } from './avro.js';

let producer: Producer | undefined;

async function getProducer(): Promise<Producer> {
  if (!producer) {
    const kafka = new Kafka({ clientId: 'scats-demo-e2e', brokers: config.kafkaBrokers(), logLevel: logLevel.WARN });
    producer = kafka.producer({ allowAutoTopicCreation: false });
    await producer.connect();
  }
  return producer;
}

export async function publish(
  name: EventName,
  records: Array<Record<string, unknown> & { siteId: string }>,
  version?: number,
): Promise<void> {
  const p = await getProducer();
  await p.send({
    topic: TOPICS[name],
    messages: records.map((r) => ({ key: r.siteId, value: encodeEvent(name, r, version) })),
  });
}

export async function disconnectKafka(): Promise<void> {
  await producer?.disconnect();
  producer = undefined;
}
