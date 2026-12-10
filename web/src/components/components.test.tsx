// Mode badge and legend (text + glyph, not colour alone); alerts panel live announcements.
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { Legend, ModeBadge } from './ModeBadge';
import { AlertsPanel } from './AlertsPanel';
import { alert, axeViolations } from '../test-utils';

describe('ModeBadge and Legend', () => {
  it('shows the mode as text with a description', () => {
    render(<ModeBadge mode="FLEXILINK" />);
    expect(screen.getByText('FLEXILINK')).toHaveAttribute('title', 'Fallback plans: region link lost');
  });

  it('lists every mode in the legend', async () => {
    const { container } = render(<Legend />);
    expect(screen.getAllByRole('listitem')).toHaveLength(4);
    expect(await axeViolations(container)).toEqual([]);
  });
});

describe('AlertsPanel', () => {
  it('announces only alerts that appear after the first load', () => {
    const { rerender } = render(<AlertsPanel alerts={[alert('a1')]} />);
    expect(screen.getByRole('status')).toHaveTextContent('');
    rerender(<AlertsPanel alerts={[alert('a1'), alert('a2', 'R02-S007')]} />);
    expect(screen.getByRole('status')).toHaveTextContent('New alert: LINK_LOST at R02-S007');
    rerender(<AlertsPanel alerts={[alert('a1'), alert('a2'), alert('a3'), alert('a4', 'R03-S001', 'DETECTOR_STUCK')]} />);
    expect(screen.getByRole('status')).toHaveTextContent('2 new alerts');
  });

  it('shows empty, loading-error and detail states', () => {
    const { rerender } = render(<AlertsPanel alerts={[]} />);
    expect(screen.getByText('No open alerts.')).toBeInTheDocument();
    rerender(<AlertsPanel alerts={undefined} error={new Error('boom')} />);
    expect(screen.getByRole('alert')).toHaveTextContent('boom');
    rerender(<AlertsPanel alerts={[{ ...alert('d'), detail: 'R01-S001-A1-D1' }]} />);
    expect(screen.getByText(/R01-S001-A1-D1/)).toBeInTheDocument();
  });
});
