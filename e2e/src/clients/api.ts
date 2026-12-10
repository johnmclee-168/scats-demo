/*
 * Minimal JSON HTTP client for the Site and Insights APIs. Returns status, headers and parsed body
 * so tests can assert on error responses (problem details) as well as success.
 */
import { tokenFor } from './auth.js';
import type { TestUser } from '../config.js';

export interface ApiResponse<T = unknown> {
  status: number;
  headers: Headers;
  body: T;
}

export interface RequestOptions {
  as?: TestUser | null;
  body?: unknown;
  headers?: Record<string, string>;
}

export async function request<T = unknown>(
  method: string,
  url: string,
  { as = 'viewer', body, headers = {} }: RequestOptions = {},
): Promise<ApiResponse<T>> {
  const h: Record<string, string> = { accept: 'application/json', ...headers };
  if (as) h.authorization = `Bearer ${await tokenFor(as)}`;
  if (body !== undefined) h['content-type'] = 'application/json';
  const res = await fetch(url, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let parsed: unknown = text;
  try {
    parsed = text ? JSON.parse(text) : undefined;
  } catch {
    /* non-JSON body kept as text */
  }
  return { status: res.status, headers: res.headers, body: parsed as T };
}
