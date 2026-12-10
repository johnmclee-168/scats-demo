/*
 * Shared types for the Site API responses and the presentation of operating modes. Each mode has
 * a colour AND a shape AND a text label, so status is never conveyed by colour alone (WCAG 1.4.1).
 */
export type Mode = 'MASTERLINK' | 'FLEXILINK' | 'ISOLATED' | 'FLASH';

export interface Site {
  siteId: string;
  regionId: string;
  name: string;
  lat: number;
  lon: number;
  lga: string | null;
  mode: Mode;
  modeSince: string;
  faultyDetectors: number;
  openAlerts: number;
  version: number;
}

export interface Alert {
  alertId: string;
  siteId: string;
  type: string;
  severity: 'INFO' | 'WARN' | 'CRITICAL';
  detail: string | null;
  openedAt: string;
  closedAt: string | null;
}

export interface Region {
  regionId: string;
  name: string;
  linkState: 'UP' | 'LINK_LOST';
  lastHeartbeatAt: string | null;
  siteCount: number;
}

export interface ModeStyle {
  label: string;
  description: string;
  color: string;
  /** Unicode glyph used in the table and legend; the map uses the matching marker shape. */
  glyph: string;
  /** ArcGIS SimpleMarkerSymbol style. */
  marker: 'circle' | 'triangle' | 'square' | 'diamond';
}

// Colours chosen for >= 4.5:1 contrast as text on white.
export const MODE_STYLES: Record<Mode, ModeStyle> = {
  MASTERLINK: { label: 'MASTERLINK', description: 'Adaptive, under region control', color: '#1b6e35', glyph: '●', marker: 'circle' },
  FLEXILINK: { label: 'FLEXILINK', description: 'Fallback plans: region link lost', color: '#8a4b00', glyph: '▲', marker: 'triangle' },
  ISOLATED: { label: 'ISOLATED', description: 'Local actuated, no coordination', color: '#1f56a0', glyph: '■', marker: 'square' },
  FLASH: { label: 'FLASH', description: 'Fault or safety state', color: '#b3261e', glyph: '◆', marker: 'diamond' },
};

export const MODES = Object.keys(MODE_STYLES) as Mode[];
