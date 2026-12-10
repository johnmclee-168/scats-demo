// API client: bearer token, problem-details errors, and keyset pagination through every page.
import { describe, expect, it, vi } from 'vitest';
import { ApiError, apiGet } from './client';
import { fetchAllSites, fetchOpenAlerts, fetchRegions } from './sites';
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
