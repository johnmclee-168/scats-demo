// Map context menu: WAI-ARIA menu behaviour (focus, arrows, Escape, outside click) and actions;
// plus the pure helpers it uses (cluster title, keeping the menu inside the map).
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MapContextMenu, type MapMenuAction } from './MapContextMenu';
import { clampToBox, clusterTitle } from './graphics';
import { axeViolations } from '../test-utils';

function setup(title?: string) {
  const run = { in: vi.fn(), out: vi.fn(), reset: vi.fn() };
  const onClose = vi.fn();
  const actions: MapMenuAction[] = [
    { id: 'zoom-in', label: 'Zoom in to this cluster', run: run.in },
    { id: 'zoom-out', label: 'Zoom out', run: run.out },
    { id: 'reset', label: 'Reset zoom (all shown sites)', run: run.reset },
  ];
  const view = render(<MapContextMenu x={40} y={60} title={title} actions={actions} onClose={onClose} />);
  return { run, onClose, ...view };
}

describe('MapContextMenu', () => {
  it('opens at the pointer as an accessible menu with focus on the first item', async () => {
    const { container } = setup('40 sites: FLASH 1');
    const menu = screen.getByRole('menu', { name: 'Map actions for 40 sites: FLASH 1' });
    expect(menu).toHaveStyle({ left: '40px', top: '60px' });
    expect(screen.getAllByRole('menuitem').map((b) => b.textContent)).toEqual([
      'Zoom in to this cluster',
      'Zoom out',
      'Reset zoom (all shown sites)',
    ]);
    expect(screen.getByRole('menuitem', { name: 'Zoom in to this cluster' })).toHaveFocus();
    expect(await axeViolations(container)).toEqual([]);
  });

  it('runs the chosen action and closes', () => {
    const { run, onClose } = setup();
    fireEvent.click(screen.getByRole('menuitem', { name: 'Reset zoom (all shown sites)' }));
    expect(run.reset).toHaveBeenCalledOnce();
    expect(run.in).not.toHaveBeenCalled();
    expect(onClose).toHaveBeenCalledOnce();
  });

  it('moves focus with the arrow keys, Home and End, wrapping around', () => {
    setup();
    const menu = screen.getByRole('menu');
    const [zoomIn, zoomOut, reset] = screen.getAllByRole('menuitem');
    fireEvent.keyDown(menu, { key: 'ArrowDown' });
    expect(zoomOut).toHaveFocus();
    fireEvent.keyDown(menu, { key: 'End' });
    expect(reset).toHaveFocus();
    fireEvent.keyDown(menu, { key: 'ArrowDown' });
    expect(zoomIn).toHaveFocus();
    fireEvent.keyDown(menu, { key: 'ArrowUp' });
    expect(reset).toHaveFocus();
    fireEvent.keyDown(menu, { key: 'Home' });
    expect(zoomIn).toHaveFocus();
    fireEvent.keyDown(menu, { key: 'x' });
    expect(zoomIn).toHaveFocus();
  });

  it('closes on Escape, on Tab and on a click outside, but not on a click inside', () => {
    const { onClose } = setup();
    fireEvent.keyDown(screen.getByRole('menu'), { key: 'Escape' });
    fireEvent.keyDown(screen.getByRole('menu'), { key: 'Tab' });
    expect(onClose).toHaveBeenCalledTimes(2);
    fireEvent.pointerDown(screen.getByRole('menu'));
    expect(onClose).toHaveBeenCalledTimes(2);
    fireEvent.pointerDown(document.body);
    expect(onClose).toHaveBeenCalledTimes(3);
  });

  it('suppresses the browser context menu on itself', () => {
    setup();
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true });
    screen.getByRole('menu').dispatchEvent(event);
    expect(event.defaultPrevented).toBe(true);
  });
});

describe('map menu helpers', () => {
  it('titles a cluster with its degraded modes, worst first, or as all MASTERLINK', () => {
    expect(clusterTitle({ cluster_count: 40, flashCount: 1, isolatedCount: 2, flexilinkCount: 0 })).toBe(
      '40 sites: FLASH 1 · ISOLATED 2',
    );
    expect(clusterTitle({ cluster_count: 12, flashCount: 0 })).toBe('12 sites, all MASTERLINK');
    expect(clusterTitle({ cluster_count: 1, flexilinkCount: 1 })).toBe('1 site: FLEXILINK 1');
  });

  it('keeps the menu inside the map', () => {
    expect(clampToBox(10, 20, 800, 600, 200, 150)).toEqual({ x: 10, y: 20 });
    expect(clampToBox(750, 580, 800, 600, 200, 150)).toEqual({ x: 600, y: 450 });
    expect(clampToBox(-5, -5, 800, 600, 200, 150)).toEqual({ x: 0, y: 0 });
    expect(clampToBox(50, 50, 100, 100, 200, 150)).toEqual({ x: 0, y: 0 });
  });
});
