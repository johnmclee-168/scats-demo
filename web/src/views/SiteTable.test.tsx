// The table view lists every site with its mode as text, supports a mode filter and has no
// serious accessibility violations.
import { describe, expect, it } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { SiteTable } from './SiteTable';
import { axeViolations, site } from '../test-utils';

const sites = [site('R01-S002', 'FLEXILINK'), site('R01-S001'), site('R02-S001', 'MASTERLINK', { lga: null })];

describe('SiteTable', () => {
  it('lists all sites sorted by id with mode text', async () => {
    const { container } = render(<SiteTable sites={sites} />);
    const rows = within(screen.getByTestId('site-table')).getAllByRole('row').slice(1);
    expect(rows.map((r) => r.getAttribute('data-site-id'))).toEqual(['R01-S001', 'R01-S002', 'R02-S001']);
    expect(within(rows[1]!).getByText('FLEXILINK')).toBeInTheDocument();
    expect(within(rows[2]!).getByText('Pending')).toBeInTheDocument();
    expect(await axeViolations(container)).toEqual([]);
  });

  it('filters by mode', async () => {
    render(<SiteTable sites={sites} />);
    await userEvent.selectOptions(screen.getByLabelText(/filter by mode/i), 'FLEXILINK');
    expect(screen.getByText('1 of 3 sites')).toBeInTheDocument();
  });
});
