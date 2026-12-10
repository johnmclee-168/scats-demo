/*
 * Pure mapping from sites to ArcGIS feature attributes, renderer and labels (no SDK import, so it
 * is unit-testable). Markers differ by shape and colour per mode; labels show the mode text.
 */
import { MODE_STYLES, MODES, type Site } from '../model';

export interface SiteFeature {
  geometry: { type: 'point'; longitude: number; latitude: number };
  attributes: { ObjectID: number; siteId: string; name: string; mode: string; openAlerts: number; lga: string };
}

export function toFeatures(sites: Site[]): SiteFeature[] {
  return sites.map((s, i) => ({
    geometry: { type: 'point', longitude: s.lon, latitude: s.lat },
    attributes: { ObjectID: i + 1, siteId: s.siteId, name: s.name, mode: s.mode, openAlerts: s.openAlerts, lga: s.lga ?? '' },
  }));
}

export function modeRenderer() {
  return {
    type: 'unique-value' as const,
    field: 'mode',
    uniqueValueInfos: MODES.map((m) => ({
      value: m,
      label: `${MODE_STYLES[m].label}: ${MODE_STYLES[m].description}`,
      symbol: {
        type: 'simple-marker' as const,
        style: MODE_STYLES[m].marker,
        color: MODE_STYLES[m].color,
        size: m === 'MASTERLINK' ? 9 : 13,
        outline: { color: '#ffffff', width: 1 },
      },
    })),
  };
}

export const popupTemplate = {
  title: '{siteId}: {name}',
  content: 'Mode: {mode}<br/>Open alerts: {openAlerts}<br/>LGA: {lga}',
};

/** Mode text next to non-normal sites, so the map itself never relies on colour alone. */
export const labelingInfo = [
  {
    labelExpressionInfo: { expression: "IIf($feature.mode == 'MASTERLINK', '', $feature.mode)" },
    symbol: { type: 'text' as const, color: '#1a1a1a', haloColor: '#ffffff', haloSize: 1.5, font: { size: 10, weight: 'bold' as const } },
    labelPlacement: 'above-center' as const,
  },
];

export interface SiteExtent {
  xmin: number;
  ymin: number;
  xmax: number;
  ymax: number;
}

/**
 * Bounding box (WGS84) of the sites, padded by `pad` of its size on each side and at least
 * `minSpan` degrees wide and tall (a single site still gets a street-level view); null when empty.
 */
export function siteExtent(sites: Site[], pad = 0.1, minSpan = 0.004): SiteExtent | null {
  if (sites.length === 0) return null;
  const lons = sites.map((s) => s.lon);
  const lats = sites.map((s) => s.lat);
  const grow = (min: number, max: number): [number, number] => {
    const mid = (min + max) / 2;
    const half = Math.max(max - min, minSpan) / 2 + (max - min) * pad;
    return [mid - half, mid + half];
  };
  const [xmin, xmax] = grow(Math.min(...lons), Math.max(...lons));
  const [ymin, ymax] = grow(Math.min(...lats), Math.max(...lats));
  return { xmin, ymin, xmax, ymax };
}

/** Identity of the set of sites shown (not their modes), so the map re-fits only when it changes. */
export function siteSetKey(sites: Site[]): string {
  return sites
    .map((s) => s.siteId)
    .sort()
    .join(',');
}

/** Initial view: the extent of the sites, or Sydney when there are none. */
export function initialCenter(sites: Site[]): [number, number] {
  if (sites.length === 0) return [151.05, -33.87];
  const lon = sites.reduce((a, s) => a + s.lon, 0) / sites.length;
  const lat = sites.reduce((a, s) => a + s.lat, 0) / sites.length;
  return [lon, lat];
}
