/*
 * Runtime configuration loaded from /config.json, so the same build is promoted unchanged between
 * environments (the deploy step writes config.json; locally it points at Docker Compose).
 */
export interface AppConfig {
  siteApiUrl: string;
  insightsApiUrl: string;
  oidcAuthority: string;
  oidcClientId: string;
  oidcScope: string;
  arcgisApiKey?: string;
  /** Optional ArcGIS feature layer of LGA polygons drawn under the sites (off locally: the stub has no polygons). */
  lgaBoundaryLayerUrl?: string;
  /** Cognito has no OIDC end_session_endpoint; its logout URL is configured explicitly. */
  logoutUrl?: string;
}

export async function loadConfig(fetchFn: typeof fetch = fetch): Promise<AppConfig> {
  const res = await fetchFn('/config.json', { cache: 'no-store' });
  if (!res.ok) throw new Error(`config.json: HTTP ${res.status}`);
  const cfg = (await res.json()) as Partial<AppConfig>;
  for (const key of ['siteApiUrl', 'insightsApiUrl', 'oidcAuthority', 'oidcClientId', 'oidcScope'] as const) {
    if (!cfg[key]) throw new Error(`config.json is missing ${key}`);
  }
  return cfg as AppConfig;
}
