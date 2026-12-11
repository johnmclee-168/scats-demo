// Test helpers: axe accessibility scan (colour contrast is checked in Playwright, not jsdom) and
// fixture data.
import axe from 'axe-core';
import type { Alert, Site } from './model';

export async function axeViolations(node: Element): Promise<string[]> {
  const result = await axe.run(node, { rules: { 'color-contrast': { enabled: false } } });
  return result.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical').map((v) => v.id);
}

export function site(id: string, mode: Site['mode'] = 'MASTERLINK', extra: Partial<Site> = {}): Site {
  return {
    siteId: id,
    regionId: id.split('-')[0] ?? 'R01',
    name: `Site ${id}`,
    lat: -33.8,
    lon: 151.0,
    lga: 'City of Parramatta',
    mode,
    modeSince: '2026-12-10T00:00:00Z',
    faultyDetectors: 0,
    openAlerts: 0,
    version: 0,
    ...extra,
  };
}

export function alert(id: string, siteId = 'R02-S001', type = 'LINK_LOST'): Alert {
  return { alertId: id, siteId, type, severity: 'CRITICAL', detail: null, openedAt: '2026-12-10T00:00:00Z', closedAt: null };
}

/** A fetch mock routing by URL substring. */
export function routeFetch(routes: Record<string, unknown>): typeof fetch {
  return (async (input: RequestInfo | URL) => {
    const url = String(input);
    const key = Object.keys(routes).find((k) => url.includes(k));
    if (!key) return new Response('not found', { status: 404 });
    return new Response(JSON.stringify(routes[key]), { status: 200, headers: { 'content-type': 'application/json' } });
  }) as typeof fetch;
}

/** An unsigned JWT-shaped token carrying the given Keycloak realm roles (for UI role checks only). */
export function fakeToken(roles: string[]): string {
  const b64 = (o: unknown) => btoa(JSON.stringify(o)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  return `${b64({ alg: 'none' })}.${b64({ sub: 'u', realm_access: { roles } })}.sig`;
}

export interface FetchCall {
  method: string;
  url: string;
  headers: Record<string, string>;
  body: unknown;
}

/**
 * A fetch mock that sees method, URL, headers and JSON body; `handle` returns [status, body] or
 * undefined (404). Calls are recorded for assertions.
 */
export function apiMock(handle: (c: FetchCall) => [number, unknown] | undefined): { fetch: typeof fetch; calls: FetchCall[] } {
  const calls: FetchCall[] = [];
  const f = (async (input: RequestInfo | URL, init?: RequestInit) => {
    const call: FetchCall = {
      method: init?.method ?? 'GET',
      url: String(input),
      headers: (init?.headers ?? {}) as Record<string, string>,
      body: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
    };
    calls.push(call);
    const r = handle(call);
    if (!r) return new Response('{"detail":"not found"}', { status: 404 });
    return new Response(JSON.stringify(r[1]), { status: r[0], headers: { 'content-type': 'application/json' } });
  }) as typeof fetch;
  return { fetch: f, calls };
}
