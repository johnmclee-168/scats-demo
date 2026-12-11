// Runtime config loading and validation.
import { describe, expect, it } from 'vitest';
import { loadConfig } from './config';
import { routeFetch } from './test-utils';

const full = {
  siteApiUrl: 'a',
  insightsApiUrl: 'b',
  oidcAuthority: 'c',
  oidcClientId: 'd',
  oidcScope: 'e',
};

describe('loadConfig', () => {
  it('loads a complete config', async () => {
    await expect(loadConfig(routeFetch({ '/config.json': full }))).resolves.toMatchObject({ siteApiUrl: 'a' });
  });

  it('rejects a missing key or an HTTP error', async () => {
    await expect(loadConfig(routeFetch({ '/config.json': { ...full, oidcScope: '' } }))).rejects.toThrow(/oidcScope/);
    await expect(loadConfig(routeFetch({}))).rejects.toThrow(/HTTP 404/);
  });
});
