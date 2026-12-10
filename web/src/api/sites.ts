/*
 * Site API calls used by the UI. Sites are fetched page by page with the keyset cursor until the
 * last page, so the map and the table always show the same, complete set.
 */
import { apiGet, type TokenProvider } from './client';
import type { Alert, Region, Site } from '../model';

interface SitePage {
  items: Site[];
  nextCursor: string | null;
}

export async function fetchAllSites(base: string, token: TokenProvider, regionId?: string, fetchFn?: typeof fetch): Promise<Site[]> {
  const all: Site[] = [];
  let cursor: string | null = null;
  do {
    const params = new URLSearchParams({ limit: '500' });
    if (regionId) params.set('regionId', regionId);
    if (cursor) params.set('cursor', cursor);
    const page: SitePage = await apiGet<SitePage>(base, `/v1/sites?${params}`, token, fetchFn);
    all.push(...page.items);
    cursor = page.nextCursor;
  } while (cursor);
  return all;
}

export function fetchOpenAlerts(base: string, token: TokenProvider, regionId?: string, fetchFn?: typeof fetch): Promise<Alert[]> {
  const params = new URLSearchParams({ state: 'open', limit: '200' });
  if (regionId) params.set('regionId', regionId);
  return apiGet<Alert[]>(base, `/v1/alerts?${params}`, token, fetchFn);
}

export function fetchRegions(base: string, token: TokenProvider, fetchFn?: typeof fetch): Promise<Region[]> {
  return apiGet<Region[]>(base, '/v1/regions', token, fetchFn);
}
