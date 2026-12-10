// Accessible table view of all sites: the equivalent of the map (WCAG: the map is never the only
// way to get the information). Optional mode filter; status shown as glyph + text + colour.
import { useMemo, useState } from 'react';
import { MODES, type Mode, type Site } from '../model';
import { ModeBadge } from '../components/ModeBadge';

export function SiteTable({ sites }: { sites: Site[] }) {
  const [mode, setMode] = useState<Mode | ''>('');
  const rows = useMemo(
    () => sites.filter((s) => !mode || s.mode === mode).sort((a, b) => a.siteId.localeCompare(b.siteId)),
    [sites, mode],
  );
  return (
    <div className="table-view">
      <label htmlFor="mode-filter">Filter by mode </label>
      <select id="mode-filter" value={mode} onChange={(e) => setMode(e.target.value as Mode | '')}>
        <option value="">All modes</option>
        {MODES.map((m) => (
          <option key={m} value={m}>
            {m}
          </option>
        ))}
      </select>
      <table data-testid="site-table">
        <caption>
          {rows.length} of {sites.length} sites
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
            <tr key={s.siteId} data-site-id={s.siteId}>
              <th scope="row">{s.siteId}</th>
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
