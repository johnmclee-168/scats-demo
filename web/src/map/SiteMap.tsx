// ArcGIS map of sites (Maps SDK for JavaScript), loaded lazily. OpenStreetMap basemap by default
// (no key); an ArcGIS basemap is used when config.json has an API key. Clustering at city zoom only,
// so every intersection shows its own mode at street zoom. The view fits the shown sites when the
// set of sites changes (first load, region filter), not on every status refresh.
// `data-site-count` exposes how many features the layer holds, so e2e tests can compare map and table.
import { useEffect, useRef, useState } from 'react';
import type { Site } from '../model';
import { initialCenter, labelingInfo, modeRenderer, popupTemplate, siteExtent, siteSetKey, toFeatures } from './graphics';
import '@arcgis/core/assets/esri/themes/light/main.css';

/** Scale below which (zoomed in further than about zoom 14) sites are never clustered. */
const CLUSTER_MAX_SCALE = 30_000;

export default function SiteMap({ sites, apiKey, boundaryUrl }: { sites: Site[]; apiKey?: string; boundaryUrl?: string }) {
  const container = useRef<HTMLDivElement>(null);
  const layerRef = useRef<__esri.FeatureLayer | null>(null);
  const viewRef = useRef<__esri.MapView | null>(null);
  const fittedKey = useRef<string | null>(null);
  const [count, setCount] = useState(0);
  const sitesRef = useRef(sites);
  sitesRef.current = sites;

  // Zooms to the shown sites when the set of sites differs from the one last fitted.
  const fit = async (view: __esri.MapView, data: Site[]) => {
    const key = siteSetKey(data);
    const box = siteExtent(data);
    if (!box || key === fittedKey.current) return;
    fittedKey.current = key;
    const { default: Extent } = await import('@arcgis/core/geometry/Extent');
    await view.goTo(new Extent({ ...box, spatialReference: { wkid: 4326 } })).catch(() => undefined);
  };

  // Replaces the layer's features with the given sites (client-side source).
  const refresh = async (layer: __esri.FeatureLayer, data: Site[]) => {
    const { default: Graphic } = await import('@arcgis/core/Graphic');
    const existing = await layer.queryFeatures();
    const adds = toFeatures(data).map((f) => new Graphic({ geometry: f.geometry, attributes: f.attributes }));
    await layer.applyEdits({ deleteFeatures: existing.features, addFeatures: adds });
    setCount(adds.length);
  };

  useEffect(() => {
    let view: __esri.MapView | undefined;
    let cancelled = false;
    (async () => {
      const [{ default: esriConfig }, { default: Map }, { default: MapView }, { default: FeatureLayer }, { default: OpenStreetMapLayer }, { default: Basemap }] =
        await Promise.all([
          import('@arcgis/core/config'),
          import('@arcgis/core/Map'),
          import('@arcgis/core/views/MapView'),
          import('@arcgis/core/layers/FeatureLayer'),
          import('@arcgis/core/layers/OpenStreetMapLayer'),
          import('@arcgis/core/Basemap'),
        ]);
      if (cancelled || !container.current) return;
      if (apiKey) esriConfig.apiKey = apiKey;
      const basemap = apiKey ? 'arcgis/light-gray' : new Basemap({ baseLayers: [new OpenStreetMapLayer()] });
      const layer = new FeatureLayer({
        title: 'Sites',
        source: [],
        objectIdField: 'ObjectID',
        geometryType: 'point',
        spatialReference: { wkid: 4326 },
        fields: [
          { name: 'ObjectID', type: 'oid' },
          { name: 'siteId', type: 'string' },
          { name: 'name', type: 'string' },
          { name: 'mode', type: 'string' },
          { name: 'openAlerts', type: 'integer' },
          { name: 'lga', type: 'string' },
        ],
        renderer: modeRenderer() as unknown as __esri.UniqueValueRenderer,
        labelingInfo: labelingInfo as unknown as __esri.LabelClass[],
        popupTemplate,
        featureReduction: {
          type: 'cluster',
          clusterRadius: '60px',
          clusterMaxSize: '28px',
          maxScale: CLUSTER_MAX_SCALE,
          labelingInfo: [
            {
              deconflictionStrategy: 'none',
              labelExpressionInfo: { expression: "Text($feature.cluster_count, '#,###')" },
              symbol: { type: 'text', color: '#1a1a1a', font: { weight: 'bold', size: '11px' } },
              labelPlacement: 'center-center',
            },
          ],
        } as unknown as __esri.FeatureReductionCluster,
      });
      layerRef.current = layer;
      const layers: __esri.Layer[] = [layer];
      if (boundaryUrl) {
        const boundaries = new FeatureLayer({
          url: boundaryUrl,
          title: 'Local government areas',
          opacity: 0.6,
          renderer: {
            type: 'simple',
            symbol: { type: 'simple-fill', color: [0, 0, 0, 0], outline: { color: '#4a4a4a', width: 1 } },
          } as unknown as __esri.SimpleRenderer,
          popupEnabled: false,
        });
        layers.unshift(boundaries);
      }
      view = new MapView({
        container: container.current,
        map: new Map({ basemap, layers }),
        center: initialCenter(sites),
        zoom: 10,
        constraints: { snapToZoom: false },
      });
      viewRef.current = view;
      await refresh(layer, sitesRef.current);
      await view.when();
      if (!cancelled) await fit(view, sitesRef.current);
    })();
    return () => {
      cancelled = true;
      view?.destroy();
      layerRef.current = null;
      viewRef.current = null;
      fittedKey.current = null;
    };
    // The map is created once; data updates go through applyEdits below.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apiKey, boundaryUrl]);

  useEffect(() => {
    if (layerRef.current) void refresh(layerRef.current, sites);
    if (viewRef.current?.ready) void fit(viewRef.current, sites);
  }, [sites]);

  return (
    <div
      ref={container}
      className="map"
      data-testid="site-map"
      data-site-count={count}
      role="application"
      aria-label={`Map of ${count} sites. Use the Table tab for the same information as a table.`}
    />
  );
}
