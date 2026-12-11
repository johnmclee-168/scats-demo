// Main screen: header, region and mode filters (shared by map and table), Map/Table tabs (WAI-ARIA
// tabs pattern, arrow keys), legend, and a side column with region health, the selected site's
// details and notes, and open alerts (live announcements; operators can acknowledge). Ends with
// the mandatory disclaimer footer.
import { lazy, Suspense, useCallback, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import type { AppConfig } from './config';
import { usePolling } from './hooks';
import { acknowledgeAlert, fetchAllSites, fetchOpenAlerts, fetchRegionHealth, fetchRegions } from './api/sites';
import type { TokenProvider } from './api/client';
import { SiteTable } from './views/SiteTable';
import { AlertsPanel } from './components/AlertsPanel';
import { Legend } from './components/ModeBadge';
import { RegionHealthPanel } from './components/RegionHealthPanel';
import { SiteDetailPanel } from './components/SiteDetailPanel';
import { filterByMode, MODES, type ModeFilter } from './model';
import { canOperate } from './auth/roles';

const SiteMap = lazy(() => import('./map/SiteMap'));

export const DISCLAIMER =
  'John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with, endorsed by or connected to Transport for NSW. SCATS is a product of Transport for NSW.';

type Tab = 'map' | 'table';
const TABS: Array<{ id: Tab; label: string }> = [
  { id: 'map', label: 'Map' },
  { id: 'table', label: 'Table' },
];

export interface AppProps {
  config: AppConfig;
  token: TokenProvider;
  userName?: string;
  onSignOut?: () => void;
  pollMs?: number;
}

export function App({ config, token, userName, onSignOut, pollMs = 10_000 }: AppProps) {
  const [tab, setTab] = useState<Tab>('map');
  const [regionId, setRegionId] = useState('');
  const [modeFilter, setModeFilter] = useState<ModeFilter>('');
  const [selectedSiteId, setSelectedSiteId] = useState<string | null>(null);
  const operator = canOperate(token());
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ map: null, table: null });

  const sites = usePolling(() => fetchAllSites(config.siteApiUrl, token, regionId || undefined), pollMs, [regionId]);
  const alerts = usePolling(() => fetchOpenAlerts(config.siteApiUrl, token, regionId || undefined), pollMs, [regionId]);
  const regions = usePolling(() => fetchRegions(config.siteApiUrl, token), pollMs * 6, []);
  const regionIds = (regions.data ?? []).map((r) => r.regionId).join(',');
  const health = usePolling(
    () => Promise.all((regions.data ?? []).map((r) => fetchRegionHealth(config.siteApiUrl, token, r.regionId))),
    pollMs,
    [regionIds],
  );
  const shown = useMemo(() => (sites.data ? filterByMode(sites.data, modeFilter) : undefined), [sites.data, modeFilter]);

  const onAcknowledge = useCallback(
    async (alertId: string, comment: string) => {
      await acknowledgeAlert(config.siteApiUrl, token, alertId, comment);
      alerts.reload();
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [config.siteApiUrl, token, alerts.reload],
  );

  const onTabKey = useCallback((e: KeyboardEvent<HTMLButtonElement>) => {
    if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
    e.preventDefault();
    setTab((current) => {
      const next = current === 'map' ? 'table' : 'map';
      tabRefs.current[next]?.focus();
      return next;
    });
  }, []);

  return (
    <div className="app">
      <a className="skip-link" href="#main">
        Skip to content
      </a>
      <header>
        <h1>John Lee SCATS Demo</h1>
        <p className="subtitle">Synthetic signal network: live operating modes and alerts</p>
        <div className="user">
          {userName && <span>Signed in as {userName}</span>}
          {onSignOut && (
            <button type="button" onClick={onSignOut}>
              Sign out
            </button>
          )}
        </div>
      </header>

      <main id="main" tabIndex={-1}>
        <div className="toolbar">
          <label htmlFor="region-filter">Region </label>
          <select id="region-filter" value={regionId} onChange={(e) => setRegionId(e.target.value)}>
            <option value="">All regions</option>
            {regions.data?.map((r) => (
              <option key={r.regionId} value={r.regionId}>
                {r.name} ({r.linkState === 'UP' ? 'link up' : 'link lost'})
              </option>
            ))}
          </select>
          <label htmlFor="mode-filter">Mode </label>
          <select id="mode-filter" value={modeFilter} onChange={(e) => setModeFilter(e.target.value as ModeFilter)}>
            <option value="">All modes</option>
            <option value="DEGRADED">Degraded only (not MASTERLINK)</option>
            {MODES.map((m) => (
              <option key={m} value={m}>
                {m} only
              </option>
            ))}
          </select>
          {shown && sites.data && (
            <span className="shown-count" aria-live="polite">
              {shown.length} of {sites.data.length} sites shown
            </span>
          )}
          <div role="tablist" aria-label="View">
            {TABS.map((t) => (
              <button
                key={t.id}
                ref={(el) => {
                  tabRefs.current[t.id] = el;
                }}
                role="tab"
                id={`tab-${t.id}`}
                aria-selected={tab === t.id}
                aria-controls={`panel-${t.id}`}
                tabIndex={tab === t.id ? 0 : -1}
                onClick={() => setTab(t.id)}
                onKeyDown={onTabKey}
              >
                {t.label}
              </button>
            ))}
          </div>
        </div>

        {sites.error && <p role="alert">Could not load sites: {sites.error.message}</p>}
        {sites.loading && <p>Loading sites…</p>}

        <div className="content">
          <div className="views">
            <div role="tabpanel" id="panel-map" aria-labelledby="tab-map" hidden={tab !== 'map'}>
              {tab === 'map' && shown && (
                <Suspense fallback={<p>Loading map…</p>}>
                  <SiteMap
                    sites={shown}
                    apiKey={config.arcgisApiKey}
                    boundaryUrl={config.lgaBoundaryLayerUrl}
                    onSelectSite={setSelectedSiteId}
                    selectedSiteId={selectedSiteId}
                  />
                </Suspense>
              )}
            </div>
            <div role="tabpanel" id="panel-table" aria-labelledby="tab-table" hidden={tab !== 'table'}>
              {tab === 'table' && shown && sites.data && (
                <SiteTable sites={shown} total={sites.data.length} selectedSiteId={selectedSiteId ?? undefined} onSelectSite={setSelectedSiteId} />
              )}
            </div>
            <Legend />
          </div>
          <aside className="side" aria-label="Region health, site details and alerts">
            <RegionHealthPanel
              regions={regions.data}
              health={health.data}
              error={health.error}
              now={new Date()}
              selectedRegionId={regionId}
              onSelectRegion={setRegionId}
            />
            {selectedSiteId && (
              <SiteDetailPanel
                siteId={selectedSiteId}
                baseUrl={config.siteApiUrl}
                token={token}
                canOperate={operator}
                onClose={() => setSelectedSiteId(null)}
                pollMs={pollMs}
              />
            )}
            <AlertsPanel
              alerts={alerts.data}
              error={alerts.error}
              canAcknowledge={operator}
              onAcknowledge={onAcknowledge}
              onSelectSite={setSelectedSiteId}
            />
          </aside>
        </div>
      </main>

      <footer>
        <p>{DISCLAIMER}</p>
      </footer>
    </div>
  );
}
