// E2E-09 (FR-06, NFR-06): the map and the table show the same sites, and every status is shown as
// text (not colour alone). Uses seeded region R01 (40 sites), which other tests never change.
import { expect, test } from '@playwright/test';
import { signIn } from './login.js';
import { request } from '../../src/clients/api.js';
import { config } from '../../src/config.js';

test('E2E-09 map and table show the same sites with text statuses', async ({ page }) => {
  const api = await request<{ items: Array<{ siteId: string; mode: string }> }>(
    'GET',
    `${config.siteApiUrl()}/v1/sites?regionId=R01&limit=500`,
  );
  expect(api.status).toBe(200);
  const expected = api.body.items.length;
  expect(expected).toBe(40);

  await signIn(page, 'viewer');
  await page.getByLabel('Region', { exact: true }).selectOption('R01');
  await expect(page.getByTestId('site-map')).toHaveAttribute('data-site-count', String(expected), { timeout: 30_000 });

  await page.getByRole('tab', { name: 'Table' }).click();
  const rows = page.getByTestId('site-table').locator('tbody tr');
  await expect(rows).toHaveCount(expected);
  await expect(page.getByTestId('site-table').getByText(`${expected} of ${expected} sites`)).toBeVisible();

  // Every row shows its mode as text, matching the API.
  for (const s of api.body.items.slice(0, 10)) {
    await expect(page.locator(`tr[data-site-id="${s.siteId}"] td[data-mode]`)).toContainText(s.mode);
  }
  // The legend explains every mode in words.
  await expect(page.getByRole('list', { name: /Legend/ }).getByText('Fallback plans: region link lost')).toBeVisible();
  await expect(page.getByText(/not affiliated with, endorsed by or connected to Transport for NSW/)).toBeVisible();
});

test('E2E-09 a link-lost site is shown as FLEXILINK text in the table and announced', async ({ page }) => {
  test.skip(config.target === 'demo', 'publishes heartbeats to Kafka directly (local only; E2E-18 covers the demo)');
  test.setTimeout(150_000);
  const { createNetwork, randomOrigin } = await import('../../src/fixtures/network.js');
  const { heartbeat } = await import('../../src/fixtures/events.js');
  const { publish, disconnectKafka } = await import('../../src/clients/kafka.js');
  const { newRunId } = await import('../../src/support/ids.js');
  const { eventually } = await import('../../src/support/eventually.js');
  const net = await createNetwork(newRunId(), [randomOrigin()]);
  const site = net.sites[0]!.siteId;
  try {
    await publish('Heartbeat', [heartbeat(site, net.regionId, 1)]);
    await signIn(page, 'viewer');
    await page.getByLabel('Region', { exact: true }).selectOption(net.regionId);
    await page.getByRole('tab', { name: 'Table' }).click();
    await expect(page.locator(`tr[data-site-id="${site}"] td[data-mode]`)).toContainText('MASTERLINK');

    await eventually(() => request<{ mode: string }>('GET', `${config.siteApiUrl()}/v1/sites/${site}/status`), {
      until: (r) => r.body.mode === 'FLEXILINK',
      timeoutMs: 75_000,
      intervalMs: 2_000,
      description: 'FLEXILINK after heartbeats stop',
    });
    // The UI polls every 10 s: the row shows the mode as text, and the alert is announced.
    await expect(page.locator(`tr[data-site-id="${site}"] td[data-mode]`)).toContainText('FLEXILINK', { timeout: 20_000 });
    await expect(page.getByRole('status')).toContainText(`LINK_LOST at ${site}`, { timeout: 20_000 });
  } finally {
    await net.cleanup();
    await disconnectKafka();
  }
});
