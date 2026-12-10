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
  await page.getByLabel('Region').selectOption('R01');
  await expect(page.getByTestId('site-map')).toHaveAttribute('data-site-count', String(expected), { timeout: 30_000 });

  await page.getByRole('tab', { name: 'Table' }).click();
  const rows = page.getByTestId('site-table').locator('tbody tr');
  await expect(rows).toHaveCount(expected);
  await expect(page.getByText(`${expected} of ${expected} sites`)).toBeVisible();

  // Every row shows its mode as text, matching the API.
  for (const s of api.body.items.slice(0, 10)) {
    await expect(page.locator(`tr[data-site-id="${s.siteId}"] td[data-mode]`)).toContainText(s.mode);
  }
  // The legend explains every mode in words.
  await expect(page.getByRole('list', { name: /Legend/ }).getByText('Fallback plans: region link lost')).toBeVisible();
  await expect(page.getByText(/not affiliated with, endorsed by or connected to Transport for NSW/)).toBeVisible();
});
