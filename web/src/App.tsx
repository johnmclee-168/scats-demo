// Main screen: header, region filter, Map/Table tabs (WAI-ARIA tabs pattern, arrow keys), legend,
// open alerts with live announcements, and the mandatory disclaimer footer.
import { lazy, Suspense, useCallback, useRef, useState, type KeyboardEvent } from 'react';
import type { AppConfig } from './config';
import { usePolling } from './hooks';
import { fetchAllSites, fetchOpenAlerts, fetchRegions } from './api/sites';
import type { TokenProvider } from './api/client';
import { SiteTable } from './views/SiteTable';
import { AlertsPanel } from './components/AlertsPanel';
import { Legend } from './components/ModeBadge';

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
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ map: null, table: null });

  const sites = usePolling(() => fetchAllSites(config.siteApiUrl, token, regionId || undefined), pollMs, [regionId]);
  const alerts = usePolling(() => fetchOpenAlerts(config.siteApiUrl, token, regionId || undefined), pollMs, [regionId]);
  const regions = usePolling(() => fetchRegions(config.siteApiUrl, token), pollMs * 6, []);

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
              {tab === 'map' && sites.data && (
                <Suspense fallback={<p>Loading map…</p>}>
                  <SiteMap sites={sites.data} apiKey={config.arcgisApiKey} boundaryUrl={config.lgaBoundaryLayerUrl} />
                </Suspense>
              )}
            </div>
            <div role="tabpanel" id="panel-table" aria-labelledby="tab-table" hidden={tab !== 'table'}>
              {tab === 'table' && sites.data && <SiteTable sites={sites.data} />}
            </div>
            <Legend />
          </div>
          <AlertsPanel alerts={alerts.data} error={alerts.error} />
        </div>
      </main>

      <footer>
        <p>{DISCLAIMER}</p>
      </footer>
    </div>
  );
}
