// The table view lists the shown sites with their mode as text, says how many of the total are
// shown, opens a site's details from its ID, and has no serious accessibility violations.
import { describe, expect, it, vi } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SiteTable } from './SiteTable';
import { axeViolations, site } from '../test-utils';
import { filterByMode } from '../model';

const sites = [site('R01-S002', 'FLEXILINK'), site('R01-S001'), site('R02-S001', 'MASTERLINK', { lga: null }), site('R03-S001', 'FLASH')];

describe('SiteTable', () => {
  it('lists the sites sorted by id with mode text', async () => {
    const { container } = render(<SiteTable sites={sites} />);
    const rows = within(screen.getByTestId('site-table')).getAllByRole('row').slice(1);
    expect(rows.map((r) => r.getAttribute('data-site-id'))).toEqual(['R01-S001', 'R01-S002', 'R02-S001', 'R03-S001']);
    expect(within(rows[1]!).getByText('FLEXILINK')).toBeInTheDocument();
    expect(within(rows[2]!).getByText('Pending')).toBeInTheDocument();
    expect(screen.getByText('4 of 4 sites')).toBeInTheDocument();
    expect(await axeViolations(container)).toEqual([]);
  });

  it('shows how many of the total are shown, and opens details from the site id', async () => {
    const onSelect = vi.fn();
    const { container } = render(<SiteTable sites={filterByMode(sites, 'DEGRADED')} total={4} selectedSiteId="R03-S001" onSelectSite={onSelect} />);
    expect(screen.getByText('2 of 4 sites')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show details for R01-S002' }));
    expect(onSelect).toHaveBeenCalledWith('R01-S002');
    expect(container.querySelector('tr[data-site-id="R03-S001"]')).toHaveAttribute('aria-current', 'true');
    expect(await axeViolations(container)).toEqual([]);
  });
});

describe('filterByMode', () => {
  it('keeps all, only degraded (not MASTERLINK), or one mode', () => {
    expect(filterByMode(sites, '')).toHaveLength(4);
    expect(filterByMode(sites, 'DEGRADED').map((s) => s.mode)).toEqual(['FLEXILINK', 'FLASH']);
    expect(filterByMode(sites, 'MASTERLINK')).toHaveLength(2);
    expect(filterByMode(sites, 'ISOLATED')).toEqual([]);
  });
});
