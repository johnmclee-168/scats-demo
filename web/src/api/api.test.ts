// API client: bearer token, problem-details errors, and keyset pagination through every page.
import { describe, expect, it, vi } from 'vitest';
import { ApiError, apiGet, apiSend } from './client';
import { acknowledgeAlert, addNote, fetchAllSites, fetchCounts, fetchOpenAlerts, fetchRegions } from './sites';
import { site } from '../test-utils';

describe('apiGet', () => {
  it('sends the bearer token and parses JSON', async () => {
    const f = vi.fn(async () => new Response('{"ok":true}', { status: 200 }));
    await expect(apiGet('http://x', '/p', () => 'tok', f as unknown as typeof fetch)).resolves.toEqual({ ok: true });
    expect(f).toHaveBeenCalledWith('http://x/p', { headers: { accept: 'application/json', authorization: 'Bearer tok' } });
  });

  it('turns problem details and non-JSON errors into ApiError', async () => {
    const problem = async () => new Response('{"detail":"bad box"}', { status: 400 });
    await expect(apiGet('', '/p', () => undefined, problem as unknown as typeof fetch)).rejects.toThrow('400: bad box');
    const text = async () => new Response('oops', { status: 502, statusText: 'Bad Gateway' });
    const err = await apiGet<unknown>('', '/p', () => undefined, text as unknown as typeof fetch).then(
      () => undefined,
      (e: unknown) => e as ApiError,
    );
    expect(err).toBeInstanceOf(ApiError);
    expect(err?.status).toBe(502);
  });
});

describe('site calls', () => {
  it('follows nextCursor until the last page', async () => {
    const pages = [
      { items: [site('R01-S001')], nextCursor: 'c1' },
      { items: [site('R01-S002')], nextCursor: null },
    ];
    const urls: string[] = [];
    const f = async (u: RequestInfo | URL) => {
      urls.push(String(u));
      return new Response(JSON.stringify(pages.shift()), { status: 200 });
    };
    const all = await fetchAllSites('http://x', () => 't', 'R01', f as typeof fetch);
    expect(all.map((s) => s.siteId)).toEqual(['R01-S001', 'R01-S002']);
    expect(urls[0]).toContain('regionId=R01');
    expect(urls[1]).toContain('cursor=c1');
  });

  it('requests open alerts and regions', async () => {
    const urls: string[] = [];
    const f = async (u: RequestInfo | URL) => {
      urls.push(String(u));
      return new Response('[]', { status: 200 });
    };
    await fetchOpenAlerts('http://x', () => 't', 'R02', f as typeof fetch);
    await fetchRegions('http://x', () => 't', f as typeof fetch);
    expect(urls).toEqual(['http://x/v1/alerts?state=open&limit=200&regionId=R02', 'http://x/v1/regions']);
  });
});

describe('writes', () => {
  it('apiSend sends the method, JSON body, token and extra headers, and maps problem details', async () => {
    const f = vi.fn(async () => new Response('{"id":1}', { status: 201 }));
    await apiSend('POST', 'http://x', '/p', () => 'tok', { a: 1 }, { 'Idempotency-Key': 'k-1' }, f as unknown as typeof fetch);
    expect(f).toHaveBeenCalledWith('http://x/p', {
      method: 'POST',
      headers: { accept: 'application/json', 'content-type': 'application/json', 'Idempotency-Key': 'k-1', authorization: 'Bearer tok' },
      body: '{"a":1}',
    });
    const denied = async () => new Response('{"title":"Forbidden"}', { status: 403 });
    await expect(apiSend('PUT', '', '/p', () => undefined, {}, {}, denied as unknown as typeof fetch)).rejects.toThrow('403: Forbidden');
  });

  it('acknowledges with a trimmed comment or an empty body; notes carry the idempotency key', async () => {
    const bodies: unknown[] = [];
    const headers: Array<Record<string, string>> = [];
    const f = async (_u: RequestInfo | URL, init?: RequestInit) => {
      bodies.push(JSON.parse(String(init?.body)));
      headers.push(init?.headers as Record<string, string>);
      return new Response('{}', { status: 200 });
    };
    await acknowledgeAlert('http://x', () => 't', 'a1', '  on it ', f as typeof fetch);
    await acknowledgeAlert('http://x', () => 't', 'a1', '   ', f as typeof fetch);
    await addNote('http://x', () => 't', 'R01-S001', 'hello', 'key-123', f as typeof fetch);
    expect(bodies).toEqual([{ comment: 'on it' }, {}, { text: 'hello' }]);
    expect(headers[2]!['Idempotency-Key']).toBe('key-123');
  });

  it('asks for the last 48 hours of counts in 15-minute buckets', async () => {
    const urls: string[] = [];
    const f = async (u: RequestInfo | URL) => {
      urls.push(String(u));
      return new Response('[]', { status: 200 });
    };
    await fetchCounts('http://x', () => 't', 'R01-S001-A1-D1', new Date('2026-12-11T00:00:00Z'), undefined, undefined, f as typeof fetch);
    expect(urls[0]).toBe('http://x/v1/detectors/R01-S001-A1-D1/counts?from=2026-12-09T00%3A00%3A00.000Z&to=2026-12-11T00%3A00%3A00.000Z&interval=900');
  });
});
