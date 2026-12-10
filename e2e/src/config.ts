/*
 * Central e2e configuration from environment variables, with defaults for the local Docker Compose
 * stack. E2E_TARGET=demo points the same scenarios at the deployed AWS demo.
 */
export type Target = 'local' | 'demo';

const env = (name: string, fallback?: string): string => {
  const value = process.env[name] ?? fallback;
  if (value === undefined) throw new Error(`Missing environment variable ${name}`);
  return value;
};

export const config = {
  target: (process.env.E2E_TARGET ?? 'local') as Target,
  siteApiUrl: () => env('E2E_SITE_API_URL', 'http://localhost:8081'),
  insightsApiUrl: () => env('E2E_INSIGHTS_API_URL', 'http://localhost:8082'),
  simulatorUrl: () => env('E2E_SIMULATOR_URL', 'http://localhost:8083'),
  statusProcessorUrl: () => env('E2E_STATUS_PROCESSOR_URL', 'http://localhost:8084'),
  kafkaBrokers: () => env('E2E_KAFKA_BROKERS', 'localhost:9092').split(','),
  dbUrl: () =>
    env(
      'E2E_DB_URL',
      `postgres://scats_demo:${env('POSTGRES_PASSWORD')}@localhost:5432/scats_demo`,
    ),
  oidcIssuer: () => env('E2E_OIDC_ISSUER', 'http://localhost:8180/realms/scats-demo'),
  oidcClientId: () => env('E2E_OIDC_CLIENT_ID', 'scats-demo-cli'),
  webUrl: () => env('E2E_WEB_URL', 'http://localhost:5173'),
  arcgisStubUrl: () => env('E2E_ARCGIS_STUB_URL', 'http://localhost:8090'),
  awsRegion: () => env('E2E_AWS_REGION', 'ap-southeast-2'),
  password: (user: TestUser) => env(`E2E_${user.toUpperCase()}_PASSWORD`),
};

export type TestUser = 'viewer' | 'operator' | 'admin';

/** True against a deployed target: scenarios needing direct Kafka, database or stub access are skipped. */
export const remoteTarget = (process.env.E2E_TARGET ?? 'local') !== 'local';
