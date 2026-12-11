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
  /** Set once an operator has acknowledged the alert (it stays open until the condition clears). */
  acknowledgedAt?: string | null;
  acknowledgedBy?: string | null;
  ackComment?: string | null;
}

export interface Detector {
  detectorId: string;
  strategic: boolean;
}

export interface Approach {
  approachId: string;
  direction: 'N' | 'E' | 'S' | 'W';
  detectors: Detector[];
}

export interface SiteDetail {
  site: Site;
  approaches: Approach[];
}

export interface SiteStatus {
  siteId: string;
  mode: Mode;
  modeSince: string;
  lastEventTime: string;
  lastHeartbeatAt: string | null;
  faultyDetectors: number;
}

export interface CountPoint {
  intervalStart: string;
  intervalSeconds: number;
  volume: number;
  occupancyPct: number;
  ds: number | null;
  qualityFlag: string;
  rollingAvgVolume: number;
}

export interface Note {
  noteId: string;
  siteId: string;
  authorSub: string;
  authorName: string | null;
  text: string;
  createdAt: string;
}

export interface RegionHealth {
  regionId: string;
  linkState: 'UP' | 'LINK_LOST';
  lastHeartbeatAt: string | null;
  sitesByMode: Partial<Record<Mode, number>>;
  openAlerts: number;
}

/** Map/table filter: every site, only degraded sites (not MASTERLINK), or one mode. */
export type ModeFilter = '' | 'DEGRADED' | Mode;

export function filterByMode(sites: Site[], filter: ModeFilter): Site[] {
  if (filter === '') return sites;
  if (filter === 'DEGRADED') return sites.filter((s) => s.mode !== 'MASTERLINK');
  return sites.filter((s) => s.mode === filter);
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
