// Region health: link state, last heartbeat age, sites per mode and open alerts for every region,
// as a table (status in text, not colour alone). Choosing a region name filters the map and table.
import { MODES, MODE_STYLES, type Region, type RegionHealth } from '../model';
import { ageText } from '../format';

export function RegionHealthPanel({
  regions,
  health,
  error,
  now,
  selectedRegionId,
  onSelectRegion,
}: {
  regions: Region[] | undefined;
  health: RegionHealth[] | undefined;
  error?: Error;
  now: Date;
  selectedRegionId: string;
  onSelectRegion: (regionId: string) => void;
}) {
  const byId = new Map((health ?? []).map((h) => [h.regionId, h]));
  return (
    <section className="panel region-health" aria-labelledby="region-health-heading">
      <h2 id="region-health-heading">Region health</h2>
      {error && <p role="alert">Could not load region health: {error.message}</p>}
      {regions && (
        <table data-testid="region-health">
          <thead>
            <tr>
              <th scope="col">Region</th>
              <th scope="col">Link</th>
              <th scope="col">Sites by mode</th>
              <th scope="col">Alerts</th>
            </tr>
          </thead>
          <tbody>
            {regions.map((r) => {
              const h = byId.get(r.regionId);
              const lost = (h?.linkState ?? r.linkState) === 'LINK_LOST';
              return (
                <tr key={r.regionId} data-region-id={r.regionId} aria-current={selectedRegionId === r.regionId ? 'true' : undefined}>
                  <th scope="row">
                    <button
                      type="button"
                      className="link-button"
                      title={r.name}
                      aria-label={`Show only region ${r.regionId}: ${r.name}`}
                      onClick={() => onSelectRegion(selectedRegionId === r.regionId ? '' : r.regionId)}
                    >
                      {r.regionId}
                    </button>
                  </th>
                  <td className={lost ? 'link-lost' : undefined}>
                    {lost ? 'LINK LOST' : 'Up'}
                    <br />
                    <small>heartbeat {ageText(h?.lastHeartbeatAt ?? r.lastHeartbeatAt, now)}</small>
                  </td>
                  <td>
                    {h
                      ? MODES.filter((m) => (h.sitesByMode[m] ?? 0) > 0)
                          .map((m) => `${MODE_STYLES[m].glyph} ${m} ${h.sitesByMode[m]}`)
                          .join(', ') || 'no sites'
                      : '…'}
                  </td>
                  <td>{h ? h.openAlerts : '…'}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      )}
    </section>
  );
}
