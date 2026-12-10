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

/** Initial view: the extent of the sites, or Sydney when there are none. */
export function initialCenter(sites: Site[]): [number, number] {
  if (sites.length === 0) return [151.05, -33.87];
  const lon = sites.reduce((a, s) => a + s.lon, 0) / sites.length;
  const lat = sites.reduce((a, s) => a + s.lat, 0) / sites.length;
  return [lon, lat];
}
