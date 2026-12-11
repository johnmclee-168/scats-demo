// App: loads sites/alerts/regions, keyboard tabs (arrow keys), region filter, disclaimer, sign out,
// and no serious accessibility violations. The ArcGIS map is replaced by a stub in jsdom.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { App } from './App';
import { Login } from './Login';
import { apiMock, axeViolations, alert, fakeToken, routeFetch, site } from './test-utils';
import type { AppConfig } from './config';

vi.mock('./map/SiteMap', () => ({
  default: ({ sites }: { sites: unknown[] }) => <div data-testid="site-map" data-site-count={sites.length} />,
}));

const config: AppConfig = { siteApiUrl: 'http://api', insightsApiUrl: 'http://ins', oidcAuthority: 'a', oidcClientId: 'b', oidcScope: 'c' };

describe('App', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      routeFetch({
        '/health': { regionId: 'R02', linkState: 'LINK_LOST', lastHeartbeatAt: null, sitesByMode: { FLEXILINK: 1 }, openAlerts: 1 },
        '/v1/sites': { items: [site('R01-S001'), site('R02-S001', 'FLEXILINK')], nextCursor: null },
        '/v1/alerts': [alert('a1')],
        '/v1/regions': [{ regionId: 'R02', name: 'Sydney CBD', linkState: 'LINK_LOST', lastHeartbeatAt: null, siteCount: 40 }],
      }),
    );
  });
  afterEach(() => vi.unstubAllGlobals());

  it('shows the map, then the same sites in the table via the keyboard', async () => {
    const { container } = render(<App config={config} token={() => 't'} userName="viewer" onSignOut={() => {}} />);
    expect(await screen.findByTestId('site-map')).toHaveAttribute('data-site-count', '2');
    const mapTab = screen.getByRole('tab', { name: 'Map' });
    mapTab.focus();
    await userEvent.keyboard('{ArrowRight}');
    expect(screen.getByRole('tab', { name: 'Table' })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tab', { name: 'Table' })).toHaveFocus();
    expect(await screen.findByText('2 of 2 sites')).toBeInTheDocument();
    await userEvent.keyboard('{ArrowLeft}');
    expect(mapTab).toHaveAttribute('aria-selected', 'true');
    await userEvent.keyboard('{Enter}');
    expect(screen.getByText(/not affiliated with, endorsed by or connected to Transport for NSW/)).toBeInTheDocument();
    expect(await axeViolations(container)).toEqual([]);
  });

  it('filters by region and shows link state in the region list', async () => {
    render(<App config={config} token={() => 't'} />);
    const select = await screen.findByLabelText('Region');
    await waitFor(() => expect(screen.getByRole('option', { name: /Sydney CBD \(link lost\)/ })).toBeInTheDocument());
    await userEvent.selectOptions(select, 'R02');
    expect(select).toHaveValue('R02');
    await userEvent.click(screen.getByRole('tab', { name: 'Table' }));
    expect(await screen.findByText('Open alerts (1, 1 unacknowledged)')).toBeInTheDocument();
  });

  it('filters map and table to degraded sites with the shared mode filter', async () => {
    render(<App config={config} token={() => 't'} />);
    expect(await screen.findByTestId('site-map')).toHaveAttribute('data-site-count', '2');
    await userEvent.selectOptions(screen.getByLabelText('Mode'), 'DEGRADED');
    expect(screen.getByTestId('site-map')).toHaveAttribute('data-site-count', '1');
    expect(screen.getByText('1 of 2 sites shown')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Table' }));
    expect(screen.getByText('1 of 2 sites')).toBeInTheDocument();
  });

  it('shows region health and filters by a region chosen there', async () => {
    render(<App config={config} token={() => 't'} />);
    const row = await screen.findByRole('button', { name: /Show only region R02/ });
    await waitFor(() => expect(screen.getByTestId('region-health')).toHaveTextContent('LINK LOST'));
    expect(screen.getByTestId('region-health')).toHaveTextContent('▲ FLEXILINK 1');
    await userEvent.click(row);
    expect(screen.getByLabelText('Region')).toHaveValue('R02');
  });

  it('lets an operator open a site from an alert and acknowledge the alert', async () => {
    let acknowledged = false;
    const api = apiMock((c) => {
      if (c.method === 'PUT' && c.url.endsWith('/v1/alerts/a1/acknowledgement')) {
        acknowledged = true;
        return [200, { ...alert('a1'), acknowledgedAt: '2026-12-11T03:00:00Z', acknowledgedBy: 'operator', ackComment: 'on it' }];
      }
      if (c.url.includes('/v1/alerts'))
        return [200, [acknowledged ? { ...alert('a1'), acknowledgedAt: '2026-12-11T03:00:00Z', acknowledgedBy: 'operator', ackComment: 'on it' } : alert('a1')]];
      if (c.url.includes('/health')) return [200, { regionId: 'R02', linkState: 'UP', lastHeartbeatAt: null, sitesByMode: {}, openAlerts: 1 }];
      if (c.url.includes('/v1/regions')) return [200, []];
      if (c.url.endsWith('/v1/sites/R02-S001')) return [200, { site: site('R02-S001', 'FLEXILINK'), approaches: [] }];
      if (c.url.includes('/v1/sites/R02-S001/')) return [200, c.url.endsWith('/notes') ? [] : { lastHeartbeatAt: null, faultyDetectors: 0 }];
      if (c.url.includes('/v1/sites')) return [200, { items: [site('R02-S001', 'FLEXILINK')], nextCursor: null }];
      return undefined;
    });
    vi.stubGlobal('fetch', api.fetch);
    render(<App config={config} token={() => fakeToken(['operator'])} />);
    await userEvent.click(await screen.findByRole('button', { name: 'Show details for R02-S001' }));
    expect(await screen.findByRole('heading', { name: 'R02-S001: Site R02-S001' })).toBeInTheDocument();
    expect(screen.getByLabelText('New note')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Acknowledge LINK_LOST at R02-S001' }));
    await userEvent.type(screen.getByLabelText('Comment (optional)'), 'on it');
    await userEvent.click(screen.getByRole('button', { name: 'Confirm acknowledge' }));
    expect(await screen.findByText(/Acknowledged by operator at .*: on it/)).toBeInTheDocument();
    expect(api.calls.find((c) => c.method === 'PUT')?.body).toEqual({ comment: 'on it' });
    await userEvent.click(screen.getByRole('button', { name: 'Close details for R02-S001' }));
    expect(screen.queryByTestId('site-detail')).not.toBeInTheDocument();
  });

  it('reports a failed site load', async () => {
    vi.stubGlobal('fetch', routeFetch({}));
    render(<App config={config} token={() => undefined} />);
    expect(await screen.findByText(/Could not load sites: 404/)).toBeInTheDocument();
  });

  it('signs out', async () => {
    const onSignOut = vi.fn();
    render(<App config={config} token={() => 't'} userName="viewer" onSignOut={onSignOut} />);
    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(onSignOut).toHaveBeenCalled();
  });
});

describe('Login', () => {
  it('offers sign in, shows errors and the disclaimer', async () => {
    const onSignIn = vi.fn();
    const { container } = render(<Login onSignIn={onSignIn} error="denied" />);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(onSignIn).toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent('denied');
    expect(screen.getByText(/SCATS is a product of Transport for NSW/)).toBeInTheDocument();
    expect(await axeViolations(container)).toEqual([]);
  });
});
