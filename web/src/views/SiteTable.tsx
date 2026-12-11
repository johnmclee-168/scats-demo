// Accessible table view of the shown sites: the equivalent of the map (WCAG: the map is never the
// only way to get the information). The mode filter is shared with the map (toolbar); status is
// shown as glyph + text + colour; each site ID opens the site details.
import { useMemo } from 'react';
import type { Site } from '../model';
import { ModeBadge } from '../components/ModeBadge';

export function SiteTable({
  sites,
  total = sites.length,
  selectedSiteId,
  onSelectSite,
}: {
  sites: Site[];
  /** Number of sites before the mode filter, for the caption. */
  total?: number;
  selectedSiteId?: string;
  onSelectSite?: (siteId: string) => void;
}) {
  const rows = useMemo(() => [...sites].sort((a, b) => a.siteId.localeCompare(b.siteId)), [sites]);
  return (
    <div className="table-view">
      <table data-testid="site-table">
        <caption>
          {rows.length} of {total} sites
        </caption>
        <thead>
          <tr>
            <th scope="col">Site</th>
            <th scope="col">Name</th>
            <th scope="col">Region</th>
            <th scope="col">LGA</th>
            <th scope="col">Mode</th>
            <th scope="col">Open alerts</th>
            <th scope="col">Faulty detectors</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((s) => (
            <tr key={s.siteId} data-site-id={s.siteId} aria-current={selectedSiteId === s.siteId ? 'true' : undefined}>
              <th scope="row">
                {onSelectSite ? (
                  <button type="button" className="link-button" onClick={() => onSelectSite(s.siteId)} aria-label={`Show details for ${s.siteId}`}>
                    {s.siteId}
                  </button>
                ) : (
                  s.siteId
                )}
              </th>
              <td>{s.name}</td>
              <td>{s.regionId}</td>
              <td>{s.lga ?? 'Pending'}</td>
              <td data-mode={s.mode}>
                <ModeBadge mode={s.mode} />
              </td>
              <td>{s.openAlerts}</td>
              <td>{s.faultyDetectors}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
