// Map mapping is pure: features carry the attributes; every mode has its own marker shape.
import { describe, expect, it } from 'vitest';
import {
  CLUSTER_SUMMARY_EXPRESSION,
  CLUSTER_WORST_MODE_EXPRESSION,
  clusterReduction,
  initialCenter,
  labelingInfo,
  MODE_SEVERITY,
  modeRenderer,
  SELECTION_COLOR,
  selectionFocus,
  selectionGraphics,
  siteExtent,
  siteSetKey,
  toFeatures,
} from './graphics';
import { site } from '../test-utils';

describe('map graphics', () => {
  it('maps sites to point features in [lon, lat] order', () => {
    const [f] = toFeatures([site('R01-S001', 'FLEXILINK', { lat: -33.9, lon: 151.1, lga: null })]);
    expect(f!.geometry).toEqual({ type: 'point', longitude: 151.1, latitude: -33.9 });
    expect(f!.attributes).toMatchObject({ ObjectID: 1, mode: 'FLEXILINK', lga: '' });
  });

  it('gives each mode a distinct marker shape', () => {
    const shapes = modeRenderer().uniqueValueInfos.map((u) => u.symbol.style);
    expect(new Set(shapes).size).toBe(4);
    expect(labelingInfo[0]!.labelExpressionInfo.expression).toContain('MASTERLINK');
  });

  it('ranks modes by severity and flags each degraded mode for cluster statistics', () => {
    expect(MODE_SEVERITY.FLASH).toBeGreaterThan(MODE_SEVERITY.ISOLATED);
    expect(MODE_SEVERITY.ISOLATED).toBeGreaterThan(MODE_SEVERITY.FLEXILINK);
    expect(MODE_SEVERITY.FLEXILINK).toBeGreaterThan(MODE_SEVERITY.MASTERLINK);
    const [ok, flash, iso, flexi] = toFeatures([
      site('a', 'MASTERLINK'),
      site('b', 'FLASH'),
      site('c', 'ISOLATED'),
      site('d', 'FLEXILINK'),
    ]).map((f) => f.attributes);
    expect(ok).toMatchObject({ severity: 0, flexilink: 0, isolated: 0, flash: 0 });
    expect(flash).toMatchObject({ severity: 3, flash: 1, isolated: 0, flexilink: 0 });
    expect(iso).toMatchObject({ severity: 2, isolated: 1 });
    expect(flexi).toMatchObject({ severity: 1, flexilink: 1 });
  });

  it('draws a cluster as its worst member, with the same marker shape as a single site', () => {
    const c = clusterReduction(30_000);
    expect(c.maxScale).toBe(30_000);
    expect(c.fields).toContainEqual({ name: 'worst', onStatisticField: 'severity', statisticType: 'max' });
    expect(c.fields.map((f) => f.name)).toEqual(['worst', 'flexilinkCount', 'isolatedCount', 'flashCount']);
    expect(CLUSTER_WORST_MODE_EXPRESSION).toBe(
      "Decode(Round($feature.worst, 0), 1, 'FLEXILINK', 2, 'ISOLATED', 3, 'FLASH', 'MASTERLINK')",
    );
    const single = Object.fromEntries(modeRenderer().uniqueValueInfos.map((u) => [u.value, u.symbol.style]));
    for (const info of c.renderer.uniqueValueInfos) expect(info.symbol.style).toBe(single[info.value]);
    expect(c.renderer.visualVariables[0]!.field).toBe('cluster_count');
  });

  it('labels a cluster with its degraded modes as text, worst first (not colour alone)', () => {
    const c = clusterReduction(30_000);
    expect(c.labelingInfo[1]!.labelExpressionInfo.expression).toBe(CLUSTER_SUMMARY_EXPRESSION);
    const order = ['FLASH', 'ISOLATED', 'FLEXILINK'].map((m) => CLUSTER_SUMMARY_EXPRESSION.indexOf(`'${m} '`));
    expect(order.every((i) => i >= 0)).toBe(true);
    expect([...order].sort((a, b) => a - b)).toEqual(order);
    expect(c.popupTemplate.content).toContain('{flashCount}');
  });

  it('rings the selected site in bold yellow on a dark edge, at the site position', () => {
    const [edge, ring] = selectionGraphics({ lat: -33.87, lon: 151.21 });
    expect(ring!.geometry).toEqual({ type: 'point', longitude: 151.21, latitude: -33.87 });
    expect(ring!.symbol.outline).toEqual({ color: SELECTION_COLOR, width: 4 });
    expect(edge!.symbol.outline.width).toBeGreaterThan(ring!.symbol.outline.width);
    expect(ring!.symbol.color).toEqual([0, 0, 0, 0]);
  });

  it('moves the view only when the selected site is off screen or inside a cluster', () => {
    expect(selectionFocus(20_000, true, 30_000)).toBeNull();
    expect(selectionFocus(20_000, false, 30_000)).toEqual({ scale: 20_000 });
    expect(selectionFocus(300_000, true, 30_000)).toEqual({ scale: 24_000 });
  });

  it('fits the extent of the sites with padding, or returns null when there are none', () => {
    expect(siteExtent([])).toBeNull();
    const e = siteExtent([site('a', 'MASTERLINK', { lat: -34, lon: 150 }), site('b', 'MASTERLINK', { lat: -33, lon: 151 })], 0.1)!;
    expect(e.xmin).toBeCloseTo(149.9);
    expect(e.xmax).toBeCloseTo(151.1);
    expect(e.ymin).toBeCloseTo(-34.1);
    expect(e.ymax).toBeCloseTo(-32.9);
  });

  it('gives a single site a street-level extent instead of a zero-size box', () => {
    const e = siteExtent([site('a', 'MASTERLINK', { lat: -33.87, lon: 151.2 })], 0.1, 0.004)!;
    expect(e.xmax - e.xmin).toBeCloseTo(0.004);
    expect(e.ymax - e.ymin).toBeCloseTo(0.004);
  });

  it('keys the site set by id only, so a mode change does not re-fit the map', () => {
    const before = [site('b', 'MASTERLINK'), site('a', 'MASTERLINK')];
    const after = [site('a', 'FLASH'), site('b', 'ISOLATED')];
    expect(siteSetKey(before)).toBe('a,b');
    expect(siteSetKey(after)).toBe(siteSetKey(before));
    expect(siteSetKey([site('a', 'FLASH')])).not.toBe(siteSetKey(before));
  });

  it('centres on the sites or on Sydney', () => {
    expect(initialCenter([])).toEqual([151.05, -33.87]);
    expect(initialCenter([site('a', 'MASTERLINK', { lat: -1, lon: 2 }), site('b', 'MASTERLINK', { lat: -3, lon: 4 })])).toEqual([3, -2]);
  });
});
