/*
 * Pure mapping from sites to ArcGIS feature attributes, renderer, labels and cluster configuration
 * (no SDK import, so it is unit-testable). Markers differ by shape and colour per mode; labels show
 * the mode text. A cluster takes the shape and colour of its WORST member (FLASH > ISOLATED >
 * FLEXILINK > MASTERLINK), not the most common one, and lists its degraded sites as text.
 */
import { MODE_STYLES, MODES, type Mode, type Site } from '../model';

/** Severity order: a cluster is drawn as its most severe member, so one FLASH site is never hidden. */
export const MODE_SEVERITY: Record<Mode, number> = { MASTERLINK: 0, FLEXILINK: 1, ISOLATED: 2, FLASH: 3 };

export interface SiteFeature {
  geometry: { type: 'point'; longitude: number; latitude: number };
  attributes: {
    ObjectID: number;
    siteId: string;
    name: string;
    mode: string;
    openAlerts: number;
    lga: string;
    /** MODE_SEVERITY of the mode; clusters aggregate its max. */
    severity: number;
    /** 1 when the site is in that mode, else 0; clusters aggregate their sums. */
    flexilink: number;
    isolated: number;
    flash: number;
  };
}

/** Numeric fields the layer declares in addition to the descriptive ones, for cluster statistics. */
export const CLUSTER_SOURCE_FIELDS = ['severity', 'flexilink', 'isolated', 'flash'] as const;

export function toFeatures(sites: Site[]): SiteFeature[] {
  return sites.map((s, i) => ({
    geometry: { type: 'point', longitude: s.lon, latitude: s.lat },
    attributes: {
      ObjectID: i + 1,
      siteId: s.siteId,
      name: s.name,
      mode: s.mode,
      openAlerts: s.openAlerts,
      lga: s.lga ?? '',
      severity: MODE_SEVERITY[s.mode] ?? 0,
      flexilink: s.mode === 'FLEXILINK' ? 1 : 0,
      isolated: s.mode === 'ISOLATED' ? 1 : 0,
      flash: s.mode === 'FLASH' ? 1 : 0,
    },
  }));
}

/** Arcade: the worst mode in a cluster, by name, from the aggregated max severity. */
export const CLUSTER_WORST_MODE_EXPRESSION = `Decode(Round($feature.worst, 0), ${MODES.filter((m) => m !== 'MASTERLINK')
  .map((m) => `${MODE_SEVERITY[m]}, '${m}'`)
  .join(', ')}, 'MASTERLINK')`;

/** Arcade: the degraded sites in a cluster as text, worst first, e.g. "FLASH 2 · ISOLATED 1"; empty when all normal. */
export const CLUSTER_SUMMARY_EXPRESSION = [
  'var parts = [];',
  "if ($feature.flashCount > 0) { Push(parts, 'FLASH ' + Text($feature.flashCount, '#')); }",
  "if ($feature.isolatedCount > 0) { Push(parts, 'ISOLATED ' + Text($feature.isolatedCount, '#')); }",
  "if ($feature.flexilinkCount > 0) { Push(parts, 'FLEXILINK ' + Text($feature.flexilinkCount, '#')); }",
  "return Concatenate(parts, ' · ');",
].join('\n');

/**
 * Cluster settings (FeatureReductionCluster JSON): aggregates the worst severity and the count per
 * degraded mode, draws each cluster with the worst mode's marker shape and colour (sized by site
 * count), labels it with its site count and, above it, the degraded modes as text.
 */
export function clusterReduction(maxScale: number) {
  const sum = (name: string, field: string) => ({ name, onStatisticField: field, statisticType: 'sum' as const });
  return {
    type: 'cluster' as const,
    clusterRadius: '60px',
    clusterMinSize: '18px',
    clusterMaxSize: '32px',
    maxScale,
    fields: [
      { name: 'worst', onStatisticField: 'severity', statisticType: 'max' as const },
      sum('flexilinkCount', 'flexilink'),
      sum('isolatedCount', 'isolated'),
      sum('flashCount', 'flash'),
    ],
    renderer: {
      type: 'unique-value' as const,
      valueExpression: CLUSTER_WORST_MODE_EXPRESSION,
      uniqueValueInfos: MODES.map((m) => ({
        value: m,
        label: `Cluster with at least one ${MODE_STYLES[m].label} site`,
        symbol: {
          type: 'simple-marker' as const,
          style: MODE_STYLES[m].marker,
          color: MODE_STYLES[m].color,
          size: 22,
          outline: { color: '#ffffff', width: 1.5 },
        },
      })),
      visualVariables: [
        {
          type: 'size' as const,
          field: 'cluster_count',
          stops: [
            { value: 1, size: 18 },
            { value: 40, size: 32 },
          ],
        },
      ],
    },
    labelingInfo: [
      {
        deconflictionStrategy: 'none' as const,
        labelExpressionInfo: { expression: "Text($feature.cluster_count, '#,###')" },
        symbol: { type: 'text' as const, color: '#ffffff', haloColor: '#1a1a1a', haloSize: 1, font: { weight: 'bold' as const, size: 11 } },
        labelPlacement: 'center-center' as const,
      },
      {
        // Hidden when it would overlap another label (mid zoom); the marker shape still shows the worst mode.
        deconflictionStrategy: 'static' as const,
        labelExpressionInfo: { expression: CLUSTER_SUMMARY_EXPRESSION },
        symbol: { type: 'text' as const, color: '#1a1a1a', haloColor: '#ffffff', haloSize: 1.5, font: { weight: 'bold' as const, size: 10 } },
        labelPlacement: 'above-center' as const,
      },
    ],
    popupTemplate: {
      title: '{cluster_count} sites',
      content: 'Not under region control: FLASH {flashCount}, ISOLATED {isolatedCount}, FLEXILINK {flexilinkCount}. Zoom in for each site.',
      fieldInfos: ['flashCount', 'isolatedCount', 'flexilinkCount'].map((fieldName) => ({ fieldName, format: { places: 0, digitSeparator: true } })),
    },
  };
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

/** Outline colour of the selected site's ring (bold yellow). */
export const SELECTION_COLOR = '#ffd400';

/**
 * The ring drawn over the selected site: a bold yellow outline on a thin dark edge, so it stands
 * out on light and dark basemaps alike (WCAG 1.4.11 non-text contrast) and around any marker.
 */
export function selectionGraphics(site: Pick<Site, 'lat' | 'lon'>) {
  const geometry = { type: 'point' as const, longitude: site.lon, latitude: site.lat };
  const ring = (color: string, width: number) => ({
    geometry,
    symbol: { type: 'simple-marker' as const, style: 'circle' as const, size: 26, color: [0, 0, 0, 0], outline: { color, width } },
  });
  return [ring('#1a1a1a', 7), ring(SELECTION_COLOR, 4)];
}

/**
 * Where to move the view so a newly selected site is visible as itself: nowhere when it is in view
 * and not clustered; otherwise centre on it, zoomed in just past the clustering scale if needed.
 */
export function selectionFocus(viewScale: number, inView: boolean, clusterMaxScale: number): { scale: number } | null {
  if (inView && viewScale <= clusterMaxScale) return null;
  return { scale: Math.min(viewScale, clusterMaxScale * 0.8) };
}

/** Heading for a cluster's context menu, from its aggregated attributes; worst modes first. */
export function clusterTitle(attrs: Record<string, unknown>): string {
  const n = (k: string) => Math.round(Number(attrs[k] ?? 0));
  const parts = [
    ['FLASH', n('flashCount')],
    ['ISOLATED', n('isolatedCount')],
    ['FLEXILINK', n('flexilinkCount')],
  ]
    .filter(([, c]) => Number(c) > 0)
    .map(([m, c]) => `${m} ${c}`);
  const count = n('cluster_count');
  const sites = `${count} site${count === 1 ? '' : 's'}`;
  return parts.length ? `${sites}: ${parts.join(' · ')}` : `${sites}, all MASTERLINK`;
}

/** Keeps a popup of the given size inside the map (top-left anchored at the pointer when it fits). */
export function clampToBox(x: number, y: number, boxW: number, boxH: number, popupW: number, popupH: number): { x: number; y: number } {
  const clamp = (v: number, max: number) => Math.max(0, Math.min(v, Math.max(0, max)));
  return { x: clamp(x, boxW - popupW), y: clamp(y, boxH - popupH) };
}

/** Initial view: the extent of the sites, or Sydney when there are none. */
export function initialCenter(sites: Site[]): [number, number] {
  if (sites.length === 0) return [151.05, -33.87];
  const lon = sites.reduce((a, s) => a + s.lon, 0) / sites.length;
  const lat = sites.reduce((a, s) => a + s.lat, 0) / sites.length;
  return [lon, lat];
}
