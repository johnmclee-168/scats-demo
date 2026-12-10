// App: loads sites/alerts/regions, keyboard tabs (arrow keys), region filter, disclaimer, sign out,
// and no serious accessibility violations. The ArcGIS map is replaced by a stub in jsdom.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { App } from './App';
import { Login } from './Login';
import { axeViolations, alert, routeFetch, site } from './test-utils';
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
    expect(await screen.findByText('Open alerts (1)')).toBeInTheDocument();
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
