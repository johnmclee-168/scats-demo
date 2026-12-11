/*
 * Insights API helper: starts a template query and polls until it finishes (the async contract).
 */
import { config } from '../config.js';
import { request } from './api.js';
import { eventually } from '../support/eventually.js';

export interface QueryResult {
  queryId: string;
  status: string;
  error: string | null;
  columns: string[] | null;
  rows: string[][] | null;
}

export async function runInsight(template: string, params: Record<string, string>, timeoutMs = 120_000): Promise<QueryResult> {
  const started = await request<QueryResult>('POST', `${config.insightsApiUrl()}/v1/insights/queries`, { body: { template, params } });
  if (started.status !== 202) throw new Error(`start ${template} failed: ${started.status} ${JSON.stringify(started.body)}`);
  const done = await eventually(
    () => request<QueryResult>('GET', `${config.insightsApiUrl()}/v1/insights/queries/${started.body.queryId}`),
    { until: (r) => ['SUCCEEDED', 'FAILED'].includes(r.body.status), timeoutMs, intervalMs: 2_000, description: `${template} query` },
  );
  return done.body;
}

export function column(result: QueryResult, name: string): string[] {
  const i = result.columns?.indexOf(name) ?? -1;
  if (i < 0) throw new Error(`no column ${name} in ${result.columns}`);
  return (result.rows ?? []).map((r) => r[i]!);
}
