// Map mapping is pure: features carry the attributes; every mode has its own marker shape.
import { describe, expect, it } from 'vitest';
import { initialCenter, labelingInfo, modeRenderer, toFeatures } from './graphics';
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

  it('centres on the sites or on Sydney', () => {
    expect(initialCenter([])).toEqual([151.05, -33.87]);
    expect(initialCenter([site('a', 'MASTERLINK', { lat: -1, lon: 2 }), site('b', 'MASTERLINK', { lat: -3, lon: 4 })])).toEqual([3, -2]);
  });
});
