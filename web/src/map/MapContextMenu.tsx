// Context menu for the map (opened by right-click, the Context Menu key or Shift+F10): site
// details (on a site), zoom in, zoom out and reset zoom. Follows the WAI-ARIA menu pattern: focus moves to the first item,
// Arrow keys / Home / End move between items, Enter or Space activates, Escape or Tab closes, and
// a click outside closes it. Rendered over the map at the pointer position (kept inside the map).
import { useEffect, useRef, type KeyboardEvent } from 'react';

export interface MapMenuAction {
  id: 'details' | 'zoom-in' | 'zoom-out' | 'reset';
  label: string;
  run: () => void;
}

export function MapContextMenu({
  x,
  y,
  title,
  actions,
  onClose,
}: {
  /** Position in pixels relative to the map wrapper. */
  x: number;
  y: number;
  /** Optional heading, e.g. the cluster summary. */
  title?: string;
  actions: MapMenuAction[];
  onClose: () => void;
}) {
  const menu = useRef<HTMLDivElement>(null);
  const items = () => Array.from(menu.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? []);

  useEffect(() => {
    items()[0]?.focus();
    const outside = (e: PointerEvent) => {
      if (menu.current && !menu.current.contains(e.target as Node)) onClose();
    };
    document.addEventListener('pointerdown', outside);
    return () => document.removeEventListener('pointerdown', outside);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const onKeyDown = (e: KeyboardEvent) => {
    const list = items();
    const i = list.indexOf(document.activeElement as HTMLButtonElement);
    const focus = (n: number) => list[(n + list.length) % list.length]?.focus();
    switch (e.key) {
      case 'ArrowDown':
        focus(i + 1);
        break;
      case 'ArrowUp':
        focus(i - 1);
        break;
      case 'Home':
        focus(0);
        break;
      case 'End':
        focus(list.length - 1);
        break;
      case 'Escape':
      case 'Tab':
        onClose();
        break;
      default:
        return;
    }
    e.preventDefault();
  };

  return (
    <div
      ref={menu}
      className="map-menu"
      role="menu"
      aria-label={title ? `Map actions for ${title}` : 'Map actions'}
      style={{ left: x, top: y }}
      onKeyDown={onKeyDown}
      onContextMenu={(e) => {
        e.preventDefault();
        e.stopPropagation();
      }}
    >
      {title && (
        <p className="map-menu-title" aria-hidden="true">
          {title}
        </p>
      )}
      {actions.map((a) => (
        <button
          key={a.id}
          type="button"
          role="menuitem"
          tabIndex={-1}
          onClick={() => {
            a.run();
            onClose();
          }}
        >
          {a.label}
        </button>
      ))}
    </div>
  );
}
