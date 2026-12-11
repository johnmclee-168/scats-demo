// Region health, site detail (summary, approaches, counts chart, notes with idempotent retry) and
// alert acknowledgement in the alerts panel; each with an axe scan.
import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { RegionHealthPanel } from './RegionHealthPanel';
import { SiteDetailPanel } from './SiteDetailPanel';
import { AlertsPanel } from './AlertsPanel';
import { alert, apiMock, axeViolations, site, type FetchCall } from '../test-utils';
import type { Region } from '../model';

const NOW = new Date('2026-12-11T03:00:00Z');
const regions: Region[] = [
  { regionId: 'R01', name: 'Parramatta CBD', linkState: 'UP', lastHeartbeatAt: '2026-12-11T02:59:55Z', siteCount: 40 },
  { regionId: 'R02', name: 'Sydney CBD', linkState: 'UP', lastHeartbeatAt: null, siteCount: 40 },
];

describe('RegionHealthPanel', () => {
  it('shows link state, heartbeat age, modes and alerts; selecting a region toggles the filter', async () => {
    const onSelect = vi.fn();
    const health = [
      { regionId: 'R01', linkState: 'UP' as const, lastHeartbeatAt: '2026-12-11T02:59:55Z', sitesByMode: { MASTERLINK: 38, FLASH: 2 }, openAlerts: 2 },
      { regionId: 'R02', linkState: 'LINK_LOST' as const, lastHeartbeatAt: '2026-12-11T02:58:00Z', sitesByMode: { MASTERLINK: 0, FLEXILINK: 40 }, openAlerts: 40 },
    ];
    const { container } = render(<RegionHealthPanel regions={regions} health={health} now={NOW} selectedRegionId="R01" onSelectRegion={onSelect} />);
    const r1 = container.querySelector('tr[data-region-id="R01"]')!;
    expect(r1).toHaveAttribute('aria-current', 'true');
    expect(r1).toHaveTextContent('Up');
    expect(r1).toHaveTextContent('heartbeat 5 s ago');
    expect(r1).toHaveTextContent('● MASTERLINK 38, ◆ FLASH 2');
    const r2 = container.querySelector('tr[data-region-id="R02"]')!;
    expect(r2).toHaveTextContent('LINK LOST');
    expect(r2).toHaveTextContent('▲ FLEXILINK 40');
    await userEvent.click(screen.getByRole('button', { name: /Show only region R02/ }));
    expect(onSelect).toHaveBeenCalledWith('R02');
    await userEvent.click(screen.getByRole('button', { name: /Show only region R01/ }));
    expect(onSelect).toHaveBeenLastCalledWith('');
    expect(await axeViolations(container)).toEqual([]);
  });

  it('shows placeholders before health loads, and errors', () => {
    render(<RegionHealthPanel regions={regions} health={undefined} error={new Error('503')} now={NOW} selectedRegionId="" onSelectRegion={() => {}} />);
    expect(screen.getByRole('alert')).toHaveTextContent('503');
    expect(screen.getAllByText('…').length).toBeGreaterThan(0);
    expect(screen.getAllByText(/heartbeat never/)).toHaveLength(1);
  });

  it('says when a region has no sites', () => {
    render(
      <RegionHealthPanel
        regions={[regions[0]!]}
        health={[{ regionId: 'R01', linkState: 'UP', lastHeartbeatAt: null, sitesByMode: {}, openAlerts: 0 }]}
        now={NOW}
        selectedRegionId=""
        onSelectRegion={() => {}}
      />,
    );
    expect(screen.getByText('no sites')).toBeInTheDocument();
  });
});

function siteApi(opts: { failFirstNote?: boolean } = {}) {
  const notes: unknown[] = [];
  let noteFails = opts.failFirstNote ? 1 : 0;
  return apiMock((c: FetchCall) => {
    if (c.method === 'POST' && c.url.endsWith('/v1/sites/R01-S001/notes')) {
      if (noteFails-- > 0) return [503, { detail: 'try again' }];
      const n = { noteId: 'n1', siteId: 'R01-S001', authorSub: 's', authorName: 'operator', text: (c.body as { text: string }).text, createdAt: '2026-12-11T02:59:00Z' };
      notes.unshift(n);
      return [201, n];
    }
    if (c.url.endsWith('/v1/sites/R01-S001/notes')) return [200, notes];
    if (c.url.endsWith('/v1/sites/R01-S001/status'))
      return [200, { siteId: 'R01-S001', mode: 'FLASH', modeSince: '2026-12-11T02:50:00Z', lastEventTime: '2026-12-11T02:59:00Z', lastHeartbeatAt: '2026-12-11T02:59:58Z', faultyDetectors: 1 }];
    if (c.url.includes('/v1/detectors/'))
      return [200, [{ intervalStart: '2026-12-11T02:45:00Z', intervalSeconds: 900, volume: 42, occupancyPct: 10, ds: 0.4, qualityFlag: 'OK', rollingAvgVolume: 40 }]];
    if (c.url.endsWith('/v1/sites/R01-S001'))
      return [
        200,
        {
          site: site('R01-S001', 'FLASH', { name: 'Church St & Macquarie St', openAlerts: 1 }),
          approaches: [
            { approachId: 'R01-S001-A1', direction: 'N', detectors: [{ detectorId: 'R01-S001-A1-D1', strategic: true }, { detectorId: 'R01-S001-A1-D2', strategic: false }] },
            { approachId: 'R01-S001-A2', direction: 'E', detectors: [{ detectorId: 'R01-S001-A2-D1', strategic: true }] },
          ],
        },
      ];
    return undefined;
  });
}

describe('SiteDetailPanel', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('shows the site, approaches, counts chart with a text summary, and no note form for viewers', async () => {
    const api = siteApi();
    vi.stubGlobal('fetch', api.fetch);
    const onClose = vi.fn();
    const { container } = render(<SiteDetailPanel siteId="R01-S001" baseUrl="http://api" token={() => 't'} canOperate={false} onClose={onClose} now={() => NOW} />);
    expect(await screen.findByRole('heading', { name: 'R01-S001: Church St & Macquarie St' })).toHaveFocus();
    expect(screen.getByText('FLASH')).toBeInTheDocument();
    expect(await screen.findByText('2 s ago')).toBeInTheDocument();
    expect(screen.getByText('D1 (strategic), D2')).toBeInTheDocument();
    expect(await screen.findByText(/Latest 42 vehicles/)).toBeInTheDocument();
    expect(api.calls.some((c) => c.url.includes('/v1/detectors/R01-S001-A1-D1/counts?from=2026-12-09T03%3A00%3A00.000Z'))).toBe(true);
    expect(await screen.findByText('No notes yet.')).toBeInTheDocument();
    expect(screen.queryByLabelText('New note')).not.toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText('Detector'), 'R01-S001-A2-D1');
    await waitFor(() => expect(api.calls.some((c) => c.url.includes('/v1/detectors/R01-S001-A2-D1/counts'))).toBe(true));
    await userEvent.click(screen.getByRole('button', { name: 'Close details for R01-S001' }));
    expect(onClose).toHaveBeenCalled();
    expect(await axeViolations(container)).toEqual([]);
  });

  it('lets an operator add a note, retrying with the same Idempotency-Key after a failure', async () => {
    const api = siteApi({ failFirstNote: true });
    vi.stubGlobal('fetch', api.fetch);
    render(<SiteDetailPanel siteId="R01-S001" baseUrl="http://api" token={() => 't'} canOperate onClose={() => {}} now={() => NOW} />);
    const box = await screen.findByLabelText('New note');
    await userEvent.click(screen.getByRole('button', { name: 'Add note' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Enter a note first.');
    await userEvent.type(box, 'Crew on site, lamp replaced');
    await userEvent.click(screen.getByRole('button', { name: 'Add note' }));
    expect(await screen.findByText(/Could not add the note: 503: try again/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Add note' }));
    const list = await screen.findByTestId('site-notes');
    expect(within(list).getByText('Crew on site, lamp replaced')).toBeInTheDocument();
    expect(within(list).getByText(/operator,/)).toBeInTheDocument();
    expect(box).toHaveValue('');
    const posts = api.calls.filter((c) => c.method === 'POST');
    expect(posts).toHaveLength(2);
    expect(posts[0]!.headers['Idempotency-Key']).toBe(posts[1]!.headers['Idempotency-Key']);
    expect(posts[0]!.body).toEqual({ text: 'Crew on site, lamp replaced' });
  });
});

describe('AlertsPanel acknowledgement', () => {
  const acked = { ...alert('a2', 'R01-S003', 'MODE_CHANGE'), acknowledgedAt: '2026-12-11T02:59:00Z', acknowledgedBy: 'operator', ackComment: 'crew on site' };

  it('shows acknowledgements and unacknowledged count; no buttons for viewers', () => {
    render(<AlertsPanel alerts={[alert('a1'), acked]} />);
    expect(screen.getByRole('heading', { name: 'Open alerts (2, 1 unacknowledged)' })).toBeInTheDocument();
    expect(screen.getByText(/Acknowledged by operator at .*: crew on site/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Acknowledge/ })).not.toBeInTheDocument();
  });

  it('lets an operator acknowledge with a comment, cancel, and see errors', async () => {
    const onAck = vi.fn().mockRejectedValueOnce(new Error('403: forbidden')).mockResolvedValue(undefined);
    const onSelect = vi.fn();
    const { container } = render(<AlertsPanel alerts={[alert('a1', 'R02-S001', 'LINK_LOST'), acked]} canAcknowledge onAcknowledge={onAck} onSelectSite={onSelect} />);
    await userEvent.click(screen.getByRole('button', { name: 'Show details for R02-S001' }));
    expect(onSelect).toHaveBeenCalledWith('R02-S001');
    await userEvent.click(screen.getByRole('button', { name: 'Acknowledge LINK_LOST at R02-S001' }));
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    await userEvent.click(screen.getByRole('button', { name: 'Acknowledge LINK_LOST at R02-S001' }));
    const comment = screen.getByLabelText('Comment (optional)');
    expect(comment).toHaveFocus();
    await userEvent.type(comment, 'checking');
    expect(await axeViolations(container)).toEqual([]);
    await userEvent.click(screen.getByRole('button', { name: 'Confirm acknowledge' }));
    expect(await screen.findByText('Could not acknowledge: 403: forbidden')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Confirm acknowledge' }));
    await waitFor(() => expect(screen.queryByLabelText('Comment (optional)')).not.toBeInTheDocument());
    expect(onAck).toHaveBeenLastCalledWith('a1', 'checking');
  });
});
