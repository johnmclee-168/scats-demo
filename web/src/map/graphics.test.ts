// Map mapping is pure: features carry the attributes; every mode has its own marker shape.
import { describe, expect, it } from 'vitest';
import { initialCenter, labelingInfo, modeRenderer, siteExtent, siteSetKey, toFeatures } from './graphics';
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
