// E2E-08 (FR-04): API contract for errors. Invalid input -> RFC 9457 problem details with field
// errors; unknown site -> 404 problem details.
import { describe, expect, it } from 'vitest';
import { config } from '../../src/config.js';
import { request } from '../../src/clients/api.js';

interface Problem {
  status: number;
  title: string;
  errors?: Array<{ field: string; message: string }>;
}

describe('E2E-08 problem details', () => {
  it('returns field errors for an invalid bounding box', async () => {
    const res = await request<Problem>('GET', `${config.siteApiUrl()}/v1/sites?bbox=1,2,3`);
    expect(res.status).toBe(400);
    expect(res.headers.get('content-type')).toContain('application/problem+json');
    expect(res.body.errors?.[0]?.field).toBe('bbox');
  });

  it('returns field errors for an invalid site body', async () => {
    const res = await request<Problem>('POST', `${config.siteApiUrl()}/v1/sites`, { as: 'admin', body: { siteId: '' } });
    expect(res.status).toBe(400);
    expect(res.body.errors?.map((e) => e.field)).toEqual(expect.arrayContaining(['siteId', 'lat', 'approaches']));
  });

  it('returns 404 problem details for an unknown site', async () => {
    const res = await request<Problem>('GET', `${config.siteApiUrl()}/v1/sites/DOES-NOT-EXIST`);
    expect(res.status).toBe(404);
    expect(res.body.title).toBe('Not found');
  });
});
