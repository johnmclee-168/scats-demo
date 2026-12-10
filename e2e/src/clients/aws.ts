/*
 * AWS clients for the opt-in cloud and demo suites (ap-southeast-2 only). Credentials come from the
 * standard AWS chain (SSO profile); nothing is created here - tests use what Terraform deployed.
 * The gateway helper runs shell commands on the region-gateway EC2 through SSM Run Command, because
 * the gateway has no inbound ports.
 */
import { GetObjectCommand, ListObjectsV2Command, PutObjectCommand, S3Client } from '@aws-sdk/client-s3';
import { GetJobRunCommand, GlueClient, StartJobRunCommand } from '@aws-sdk/client-glue';
import { GetCommandInvocationCommand, SendCommandCommand, SSMClient } from '@aws-sdk/client-ssm';
import { gunzipSync } from 'node:zlib';
import { config } from '../config.js';
import { eventually } from '../support/eventually.js';

const env = (name: string): string => {
  const v = process.env[name];
  if (!v) throw new Error(`cloud suite needs ${name} (see e2e/.env.e2e.example)`);
  return v;
};

export const cloud = {
  lakeBucket: () => env('E2E_LAKE_BUCKET'),
  glueJob: () => env('E2E_GLUE_JOB'),
  gatewayInstanceId: () => env('E2E_GATEWAY_INSTANCE_ID'),
};

const region = () => {
  const r = config.awsRegion();
  if (r !== 'ap-southeast-2') throw new Error(`refusing to run outside ap-southeast-2 (got ${r})`);
  return r;
};

export const s3 = () => new S3Client({ region: region() });
export const glue = () => new GlueClient({ region: region() });
export const ssm = () => new SSMClient({ region: region() });

export async function listKeys(prefix: string): Promise<Array<{ key: string; modified: Date }>> {
  const out = await s3().send(new ListObjectsV2Command({ Bucket: cloud.lakeBucket(), Prefix: prefix }));
  return (out.Contents ?? []).map((o) => ({ key: o.Key!, modified: o.LastModified! }));
}

export async function readText(key: string): Promise<string> {
  const out = await s3().send(new GetObjectCommand({ Bucket: cloud.lakeBucket(), Key: key }));
  const bytes = Buffer.from(await out.Body!.transformToByteArray());
  return key.endsWith('.gz') || bytes[0] === 0x1f ? gunzipSync(bytes).toString('utf8') : bytes.toString('utf8');
}

export async function putText(key: string, body: string): Promise<void> {
  await s3().send(new PutObjectCommand({ Bucket: cloud.lakeBucket(), Key: key, Body: body, ContentType: 'text/csv' }));
}

/** Starts the curation job for a day and waits for a terminal state (Flex jobs can queue). */
export async function runGlueJob(date: string, timeoutMs = 15 * 60_000): Promise<string> {
  const run = await glue().send(new StartJobRunCommand({ JobName: cloud.glueJob(), Arguments: { '--DATE': date } }));
  const done = await eventually(
    async () => (await glue().send(new GetJobRunCommand({ JobName: cloud.glueJob(), RunId: run.JobRunId! }))).JobRun!,
    {
      until: (r) => ['SUCCEEDED', 'FAILED', 'ERROR', 'TIMEOUT', 'STOPPED'].includes(r.JobRunState ?? ''),
      timeoutMs,
      intervalMs: 15_000,
      description: `Glue run ${run.JobRunId}`,
    },
  );
  return done.JobRunState!;
}

/** Runs a shell command on the gateway through SSM and returns its stdout. */
export async function onGateway(command: string, timeoutMs = 120_000): Promise<string> {
  const sent = await ssm().send(
    new SendCommandCommand({
      InstanceIds: [cloud.gatewayInstanceId()],
      DocumentName: 'AWS-RunShellScript',
      Parameters: { commands: [command] },
    }),
  );
  const id = sent.Command!.CommandId!;
  const result = await eventually(
    () => ssm().send(new GetCommandInvocationCommand({ CommandId: id, InstanceId: cloud.gatewayInstanceId() })),
    { until: (r) => ['Success', 'Failed', 'Cancelled', 'TimedOut'].includes(r.Status ?? ''), timeoutMs, intervalMs: 3_000, description: 'SSM command' },
  );
  if (result.Status !== 'Success') throw new Error(`gateway command failed: ${result.StandardErrorContent}`);
  return result.StandardOutputContent ?? '';
}
