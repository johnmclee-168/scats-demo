// ArcGIS map of sites (Maps SDK for JavaScript), loaded lazily. OpenStreetMap basemap by default
// (no key); an ArcGIS basemap is used when config.json has an API key. Clustering at city zoom only,
// so every intersection shows its own mode at street zoom; a cluster shows its worst member's mode
// (shape, colour and text), so a FLASH site is never hidden inside a mostly-MASTERLINK cluster.
// The view fits the shown sites when the set of sites changes (first load, region filter), not on
// every status refresh. Click a site to open its details (the side panel replaces SDK popups);
// click a cluster to zoom into it. Right-click (or the Context Menu key / Shift+F10) opens a menu:
// site details (on a site), zoom in, zoom out and reset zoom; on a cluster it is titled with the
// cluster's summary and zooms onto it.
// The selected site (details panel open) is ringed in bold yellow on its own layer above the
// markers; selecting it from the table or an alert also brings it into view, unclustered.
// `data-site-count` exposes how many features the layer holds, so e2e tests can compare map and table;
// `data-selected-site` the site currently ringed.
import { useEffect, useRef, useState, type KeyboardEvent, type MouseEvent } from 'react';
import type { Site } from '../model';
import {
  CLUSTER_SOURCE_FIELDS,
  clampToBox,
  clusterReduction,
  clusterTitle,
  initialCenter,
  labelingInfo,
  modeRenderer,
  popupTemplate,
  selectionFocus,
  selectionGraphics,
  siteExtent,
  siteSetKey,
  toFeatures,
} from './graphics';
import { MapContextMenu, type MapMenuAction } from './MapContextMenu';
import '@arcgis/core/assets/esri/themes/light/main.css';

/** Scale below which (zoomed in further than about zoom 14) sites are never clustered. */
const CLUSTER_MAX_SCALE = 30_000;
/** Approximate menu size, used to keep it inside the map. */
const MENU_SIZE = { w: 220, h: 170 };

interface MenuState {
  x: number;
  y: number;
  title?: string;
  /** The single site under the pointer, if any (enables "Show site details"). */
  siteId?: string;
  /** Map point the zoom actions centre on: the cluster, or where the user right-clicked. */
  target: __esri.Point;
}

export default function SiteMap({
  sites,
  apiKey,
  boundaryUrl,
  onSelectSite,
  selectedSiteId,
}: {
  sites: Site[];
  apiKey?: string;
  boundaryUrl?: string;
  onSelectSite?: (siteId: string) => void;
  /** The site whose details are open; ringed on the map. */
  selectedSiteId?: string | null;
}) {
  const selectedRef = useRef(selectedSiteId);
  selectedRef.current = selectedSiteId;
  const selectionLayerRef = useRef<__esri.GraphicsLayer | null>(null);
  const [ringed, setRinged] = useState('');
  const onSelectRef = useRef(onSelectSite);
  onSelectRef.current = onSelectSite;
  const container = useRef<HTMLDivElement>(null);
  const layerRef = useRef<__esri.FeatureLayer | null>(null);
  const viewRef = useRef<__esri.MapView | null>(null);
  const fittedKey = useRef<string | null>(null);
  const [count, setCount] = useState(0);
  const [menu, setMenu] = useState<MenuState | null>(null);
  const sitesRef = useRef(sites);
  sitesRef.current = sites;

  // Zooms to the shown sites when the set of sites differs from the one last fitted.
  const fit = async (view: __esri.MapView, data: Site[], force = false) => {
    const key = siteSetKey(data);
    const box = siteExtent(data);
    if (!box || (key === fittedKey.current && !force)) return;
    fittedKey.current = key;
    const { default: Extent } = await import('@arcgis/core/geometry/Extent');
    await view.goTo(new Extent({ ...box, spatialReference: { wkid: 4326 } })).catch(() => undefined);
  };

  // Rings the selected site (or clears the ring); with focus, also moves the view so the site is
  // on screen and not hidden inside a cluster.
  const showSelection = async (focus: boolean) => {
    const selLayer = selectionLayerRef.current;
    const view = viewRef.current;
    if (!selLayer || !view) return;
    const site = sitesRef.current.find((s) => s.siteId === selectedRef.current);
    selLayer.removeAll();
    setRinged(site ? site.siteId : '');
    if (!site) return;
    const { default: Graphic } = await import('@arcgis/core/Graphic');
    selLayer.addMany(
      selectionGraphics(site).map((g) => new Graphic({ geometry: g.geometry, symbol: g.symbol } as __esri.GraphicProperties)),
    );
    if (!focus || !view.ready) return;
    const { default: Point } = await import('@arcgis/core/geometry/Point');
    const point = new Point({ longitude: site.lon, latitude: site.lat });
    const inView = view.extent?.contains(point) ?? false;
    const move = selectionFocus(view.scale, inView, CLUSTER_MAX_SCALE);
    if (move) await view.goTo({ center: point, scale: move.scale }).catch(() => undefined);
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
      const [
        { default: esriConfig },
        { default: Map },
        { default: MapView },
        { default: FeatureLayer },
        { default: OpenStreetMapLayer },
        { default: Basemap },
        { default: GraphicsLayer },
      ] = await Promise.all([
          import('@arcgis/core/config'),
          import('@arcgis/core/Map'),
          import('@arcgis/core/views/MapView'),
          import('@arcgis/core/layers/FeatureLayer'),
          import('@arcgis/core/layers/OpenStreetMapLayer'),
          import('@arcgis/core/Basemap'),
          import('@arcgis/core/layers/GraphicsLayer'),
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
          ...CLUSTER_SOURCE_FIELDS.map((name) => ({ name, type: 'integer' as const })),
        ],
        renderer: modeRenderer() as unknown as __esri.UniqueValueRenderer,
        labelingInfo: labelingInfo as unknown as __esri.LabelClass[],
        popupTemplate,
        // The side panel shows site details; clicks are handled below.
        popupEnabled: false,
        featureReduction: clusterReduction(CLUSTER_MAX_SCALE) as unknown as __esri.FeatureReductionCluster,
      });
      layerRef.current = layer;
      const selectionLayer = new GraphicsLayer({ title: 'Selected site', listMode: 'hide' });
      selectionLayerRef.current = selectionLayer;
      const layers: __esri.Layer[] = [layer, selectionLayer];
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
      const mapView = new MapView({
        container: container.current,
        map: new Map({ basemap, layers }),
        center: initialCenter(sites),
        zoom: 10,
        constraints: { snapToZoom: false },
      });
      view = mapView;
      viewRef.current = mapView;
      // Left click: a site opens its details; a cluster zooms in.
      mapView.on('click', (event) => {
        void mapView.hitTest(event, { include: [layer] }).then((hit) => {
          const r = hit.results.find((x) => x.type === 'graphic');
          if (!r || r.type !== 'graphic') return;
          if (r.graphic.isAggregate) {
            void mapView.goTo({ center: r.graphic.geometry, zoom: mapView.zoom + 2 }).catch(() => undefined);
          } else if (r.graphic.attributes?.siteId) {
            onSelectRef.current?.(String(r.graphic.attributes.siteId));
          }
        });
      });
      await refresh(layer, sitesRef.current);
      await view.when();
      if (!cancelled) await fit(view, sitesRef.current);
      if (!cancelled) await showSelection(true);
    })();
    return () => {
      cancelled = true;
      view?.destroy();
      layerRef.current = null;
      selectionLayerRef.current = null;
      viewRef.current = null;
      fittedKey.current = null;
    };
    // The map is created once; data updates go through applyEdits below.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [apiKey, boundaryUrl]);

  useEffect(() => {
    if (layerRef.current) void refresh(layerRef.current, sites);
    if (viewRef.current?.ready) void fit(viewRef.current, sites);
    void showSelection(false);
  }, [sites]);

  useEffect(() => {
    void showSelection(true);
  }, [selectedSiteId]);

  // Opens the menu at a point of the map (pixels), titled and targeted at a cluster if one is there.
  const openMenuAt = async (atPointer: { clientX: number; clientY: number } | null) => {
    const view = viewRef.current;
    if (!view?.ready || !container.current) return;
    const rect = container.current.getBoundingClientRect();
    let x = atPointer ? atPointer.clientX - rect.left : rect.width / 2;
    let y = atPointer ? atPointer.clientY - rect.top : rect.height / 2;
    if (x < 0 || y < 0 || x > rect.width || y > rect.height) {
      x = rect.width / 2;
      y = rect.height / 2;
    }
    let title: string | undefined;
    let siteId: string | undefined;
    let target = view.toMap({ x, y });
    const hit = await view.hitTest({ x, y }, { include: layerRef.current ? [layerRef.current] : undefined });
    for (const r of hit.results) {
      if (r.type !== 'graphic') continue;
      const attrs = (r.graphic.attributes ?? {}) as Record<string, unknown>;
      if (r.graphic.isAggregate) {
        title = clusterTitle(attrs);
      } else if (attrs.siteId) {
        siteId = String(attrs.siteId);
        title = `${siteId}: ${String(attrs.name)} (${String(attrs.mode)})`;
      } else {
        continue;
      }
      target = r.graphic.geometry as __esri.Point;
      break;
    }
    const pos = clampToBox(x, y, rect.width, rect.height, MENU_SIZE.w, MENU_SIZE.h);
    setMenu({ ...pos, title, siteId, target });
  };

  // Right-click inside the map: menu at the pointer. A keyboard-fired contextmenu (button 0): centre.
  const onContextMenu = (e: MouseEvent<HTMLDivElement>) => {
    if (!container.current?.contains(e.target as Node)) return;
    e.preventDefault();
    void openMenuAt(e.button === 2 ? e : null);
  };

  // Shift+F10 / Context Menu key on the focused map (macOS browsers do not fire contextmenu for them).
  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    if (!container.current?.contains(e.target as Node)) return;
    if (e.key === 'ContextMenu' || (e.key === 'F10' && e.shiftKey)) {
      e.preventDefault();
      void openMenuAt(null);
    }
  };

  const closeMenu = () => {
    setMenu(null);
    container.current?.querySelector<HTMLElement>('.esri-view-surface')?.focus();
  };

  const menuActions = (m: MenuState): MapMenuAction[] => {
    const view = viewRef.current!;
    const go = (zoom: number) => void view.goTo({ center: m.target, zoom }).catch(() => undefined);
    const details: MapMenuAction[] =
      m.siteId && onSelectRef.current
        ? [{ id: 'details', label: 'Show site details', run: () => onSelectRef.current?.(m.siteId!) }]
        : [];
    return [
      ...details,
      { id: 'zoom-in', label: m.siteId ? 'Zoom in here' : m.title ? 'Zoom in to this cluster' : 'Zoom in here', run: () => go(view.zoom + 2) },
      { id: 'zoom-out', label: 'Zoom out', run: () => go(Math.max(view.zoom - 2, 3)) },
      { id: 'reset', label: 'Reset zoom (all shown sites)', run: () => void fit(view, sitesRef.current, true) },
    ];
  };

  return (
    <div className="map-wrap" onContextMenu={onContextMenu} onKeyDown={onKeyDown}>
      <div
        ref={container}
        className="map"
        data-testid="site-map"
        data-site-count={count}
        data-selected-site={ringed}
        role="application"
        aria-label={`Map of ${count} sites${ringed ? `, ${ringed} selected and outlined in yellow` : ''}. Right-click, or press Shift+F10, for zoom options. Use the Table tab for the same information as a table.`}
      />
      {menu && viewRef.current && (
        <MapContextMenu x={menu.x} y={menu.y} title={menu.title} actions={menuActions(menu)} onClose={closeMenu} />
      )}
    </div>
  );
}
