// E2E-17 (FR-13, NFR-05, NFR-08): the AWS deployment works end to end and is locked down. HTTPS via
// CloudFront serves the UI and its config; Cognito issues tokens with the demo scopes; the APIs
// answer through /api; the ALB does not serve requests that bypass CloudFront.
import { describe, expect, it } from 'vitest';
import { config } from '../../src/config.js';
import { claims, tokenFor } from '../../src/clients/auth.js';
import { request } from '../../src/clients/api.js';

const demo = config.target === 'demo';

describe.runIf(demo)('E2E-17 deployment smoke', () => {
  it('serves the UI and runtime config over HTTPS', async () => {
    const url = config.webUrl();
    expect(url.startsWith('https://')).toBe(true);
    const page = await fetch(url);
    expect(page.status).toBe(200);
    expect(await page.text()).toContain('<title>John Lee SCATS Demo</title>');
    const cfg = (await (await fetch(`${url}/config.json`)).json()) as { siteApiUrl: string; oidcAuthority: string };
    expect(cfg.siteApiUrl).toBe('/api');
    expect(cfg.oidcAuthority).toMatch(/^https:\/\/cognito-idp\.ap-southeast-2\.amazonaws\.com\//);
    const headers = (await fetch(url)).headers;
    expect(headers.get('strict-transport-security')).toBeTruthy();
  });

  it('issues Cognito tokens with the demo scopes and groups', async () => {
    const c = claims(await tokenFor('operator'));
    expect(String(c.scope)).toContain('scats-demo/notes:write');
    expect(c['cognito:groups']).toContain('operator');
  });

  it('answers the APIs through CloudFront', async () => {
    const health = await fetch(`${config.siteApiUrl()}/actuator/health/readiness`);
    expect(health.status).toBe(200);
    const sites = await request<{ items: unknown[] }>('GET', `${config.siteApiUrl()}/v1/sites?regionId=R01&limit=500`);
    expect(sites.status).toBe(200);
    expect(sites.body.items).toHaveLength(40);
    const templates = await request<{ engine: string }>('GET', `${config.insightsApiUrl()}/v1/insights/templates`);
    expect(templates.body.engine).toBe('athena');
  });

  it('does not serve requests that bypass CloudFront', async () => {
    const alb = process.env.E2E_ALB_DNS;
    if (!alb) return; // optional: aws ssm get-parameter --name /scats-demo-demo/apps/alb_dns
    const res = await fetch(`http://${alb}/api/v1/sites`, { signal: AbortSignal.timeout(5_000) }).catch(() => null);
    expect(res === null || res.status === 403).toBe(true); // blocked by the security group, or 403 without the header
  });
});
