/*
 * Site API calls used by the UI. Sites are fetched page by page with the keyset cursor until the
 * last page, so the map and the table always show the same, complete set.
 */
import { apiGet, apiSend, type TokenProvider } from './client';
import type { Alert, CountPoint, Note, Region, RegionHealth, Site, SiteDetail, SiteStatus } from '../model';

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

export function fetchSiteDetail(base: string, token: TokenProvider, siteId: string, fetchFn?: typeof fetch): Promise<SiteDetail> {
  return apiGet<SiteDetail>(base, `/v1/sites/${encodeURIComponent(siteId)}`, token, fetchFn);
}

export function fetchSiteStatus(base: string, token: TokenProvider, siteId: string, fetchFn?: typeof fetch): Promise<SiteStatus> {
  return apiGet<SiteStatus>(base, `/v1/sites/${encodeURIComponent(siteId)}/status`, token, fetchFn);
}

/** Counts for one detector over the last `hours` (at most 48, the API's hot window), 15-minute buckets by default. */
export function fetchCounts(
  base: string,
  token: TokenProvider,
  detectorId: string,
  now: Date,
  hours = 48,
  intervalSeconds = 900,
  fetchFn?: typeof fetch,
): Promise<CountPoint[]> {
  const from = new Date(now.getTime() - hours * 3_600_000).toISOString();
  const params = new URLSearchParams({ from, to: now.toISOString(), interval: String(intervalSeconds) });
  return apiGet<CountPoint[]>(base, `/v1/detectors/${encodeURIComponent(detectorId)}/counts?${params}`, token, fetchFn);
}

export function fetchNotes(base: string, token: TokenProvider, siteId: string, fetchFn?: typeof fetch): Promise<Note[]> {
  return apiGet<Note[]>(base, `/v1/sites/${encodeURIComponent(siteId)}/notes`, token, fetchFn);
}

/** Adds an operator note; the same idempotency key replays the original note instead of adding twice. */
export function addNote(base: string, token: TokenProvider, siteId: string, text: string, idempotencyKey: string, fetchFn?: typeof fetch): Promise<Note> {
  return apiSend<Note>('POST', base, `/v1/sites/${encodeURIComponent(siteId)}/notes`, token, { text }, { 'Idempotency-Key': idempotencyKey }, fetchFn);
}

export function fetchRegionHealth(base: string, token: TokenProvider, regionId: string, fetchFn?: typeof fetch): Promise<RegionHealth> {
  return apiGet<RegionHealth>(base, `/v1/regions/${encodeURIComponent(regionId)}/health`, token, fetchFn);
}

/** Acknowledges an alert (idempotent: the first acknowledgement wins). */
export function acknowledgeAlert(base: string, token: TokenProvider, alertId: string, comment: string, fetchFn?: typeof fetch): Promise<Alert> {
  const body = comment.trim() ? { comment: comment.trim() } : {};
  return apiSend<Alert>('PUT', base, `/v1/alerts/${encodeURIComponent(alertId)}/acknowledgement`, token, body, {}, fetchFn);
}
