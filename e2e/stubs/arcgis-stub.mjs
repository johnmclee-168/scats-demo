// ArcGIS feature-service stub for local runs and end-to-end tests (E2E-07).
// Answers `/arcgis/rest/services/LGA/FeatureServer/0/query` like an ArcGIS feature service:
// a point query returns the local government area (LGA) the point falls in, using a few synthetic
// bounding boxes around Sydney. `POST /__control {"mode":"down"|"up"}` simulates an outage.
// This is test tooling only; site-api reaches the real service through ARCGIS_LGA_URL in other environments.
import http from 'node:http';

const PORT = Number(process.env.PORT ?? 8090);
let mode = 'up';

// [name, minLon, minLat, maxLon, maxLat] - synthetic boxes, not official boundaries.
const AREAS = [
  ['City of Parramatta', 150.95, -33.85, 151.06, -33.76],
  ['City of Sydney', 151.17, -33.92, 151.23, -33.85],
  ['Liverpool City', 150.85, -33.98, 150.95, -33.88],
];

export function lgaFor(lon, lat) {
  const hit = AREAS.find(([, x1, y1, x2, y2]) => lon >= x1 && lon <= x2 && lat >= y1 && lat <= y2);
  return hit ? hit[0] : null;
}

function send(res, status, body) {
  res.writeHead(status, { 'content-type': 'application/json' });
  res.end(JSON.stringify(body));
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://stub');
  if (url.pathname === '/__health') return send(res, 200, { status: 'ok', mode });
  if (url.pathname === '/__control' && req.method === 'POST') {
    let raw = '';
    req.on('data', (c) => (raw += c));
    req.on('end', () => {
      mode = JSON.parse(raw || '{}').mode === 'down' ? 'down' : 'up';
      send(res, 200, { mode });
    });
    return undefined;
  }
  if (url.pathname.endsWith('/FeatureServer/0/query')) {
    if (mode === 'down') return send(res, 500, { error: { code: 500, message: 'stub is down' } });
    const [lon, lat] = (url.searchParams.get('geometry') ?? '').split(',').map(Number);
    if (!Number.isFinite(lon) || !Number.isFinite(lat)) {
      return send(res, 200, { error: { code: 400, message: 'Invalid geometry' } });
    }
    const name = lgaFor(lon, lat);
    return send(res, 200, {
      features: name ? [{ attributes: { lganame: name } }] : [],
      exceededTransferLimit: false,
    });
  }
  return send(res, 404, { error: { code: 404, message: 'not found' } });
});

if (process.argv[1]?.endsWith('arcgis-stub.mjs')) {
  server.listen(PORT, () => console.log(`arcgis-stub listening on ${PORT}`));
}
export { server };
