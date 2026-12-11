// E2E-20 (FR-06, FR-16, NFR-06): operator functions in the web UI against the real stack. A site of
// a fresh test region goes to FLASH (controller event through Kafka); the operator filters the map
// and table to degraded sites, sees the region's health, opens the site's details (approaches,
// detectors, counts), adds a note, acknowledges the MODE_CHANGE alert, and sees the site ringed on the
// map. axe finds no serious or critical violations with the panels open. A viewer sees the same data
// without the write controls.
import { expect, test } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { signIn } from './login.js';
import { config } from '../../src/config.js';

test.describe('E2E-20 operator functions', () => {
  test.skip(config.target === 'demo', 'publishes controller events to Kafka directly (local only)');
  test.setTimeout(150_000);

  test('degraded filter, region health, site details, notes and alert acknowledgement', async ({ page }) => {
    const { createNetwork, randomOrigin } = await import('../../src/fixtures/network.js');
    const { modeChange } = await import('../../src/fixtures/events.js');
    const { publish, disconnectKafka } = await import('../../src/clients/kafka.js');
    const { request } = await import('../../src/clients/api.js');
    const { newRunId } = await import('../../src/support/ids.js');
    const { eventually } = await import('../../src/support/eventually.js');
    const runId = newRunId();
    const net = await createNetwork(runId, [randomOrigin(), randomOrigin()]);
    const [flash, normal] = net.sites.map((s) => s.siteId) as [string, string];
    try {
      await publish('ControllerEvent', [modeChange(flash, net.regionId, Date.now(), 'FLASH')]);
      await eventually(() => request<Array<{ type: string }>>('GET', `${config.siteApiUrl()}/v1/alerts?siteId=${flash}`), {
        until: (r) => r.body.some((a) => a.type === 'MODE_CHANGE'),
        timeoutMs: 60_000,
        description: 'MODE_CHANGE alert',
      });

      await signIn(page, 'operator');
      await page.getByLabel('Region', { exact: true }).selectOption(net.regionId);
      await page.getByRole('tab', { name: 'Table' }).click();
      await expect(page.locator(`tr[data-site-id="${normal}"]`)).toBeVisible();

      // 2: degraded-only filter, shared by map and table.
      await page.getByLabel('Mode', { exact: true }).selectOption('DEGRADED');
      await expect(page.locator(`tr[data-site-id="${flash}"] td[data-mode]`)).toContainText('FLASH');
      await expect(page.locator(`tr[data-site-id="${normal}"]`)).toHaveCount(0);
      await expect(page.getByText('1 of 2 sites shown')).toBeVisible();

      // 4: region health shows the FLASH site and the open alert.
      const health = page.locator(`[data-testid="region-health"] tr[data-region-id="${net.regionId}"]`);
      await expect(health).toContainText('FLASH 1', { timeout: 20_000 });
      await expect(health).toContainText('MASTERLINK 1');

      // 3: site details with approaches and the counts chart.
      await page.getByRole('button', { name: `Show details for ${flash}` }).first().click();
      const detail = page.getByTestId('site-detail');
      await expect(detail.getByRole('heading', { level: 2 })).toContainText(flash);
      await expect(detail.getByText('Approaches and detectors')).toBeVisible();
      await expect(detail.locator('#counts-summary')).not.toHaveText('Loading counts…');

      // 11 + 12: add a note; it is listed with the operator's name.
      const text = `e2e note ${runId}`;
      await detail.getByLabel('New note').fill(text);
      await detail.getByRole('button', { name: 'Add note' }).click();
      const note = detail.getByTestId('site-notes').locator('li', { hasText: text });
      await expect(note).toContainText('operator,');

      // 7: acknowledge the MODE_CHANGE alert with a comment.
      await page.getByRole('button', { name: `Acknowledge MODE_CHANGE at ${flash}` }).click();
      await page.getByLabel('Comment (optional)').fill('crew dispatched');
      await page.getByRole('button', { name: 'Confirm acknowledge' }).click();
      await expect(page.locator('.alerts li', { hasText: flash })).toContainText(/Acknowledged by operator at .*: crew dispatched/);

      // The selected site is ringed in yellow on the map (and brought into view, unclustered).
      await page.getByRole('tab', { name: 'Map' }).click();
      await expect(page.getByTestId('site-map')).toHaveAttribute('data-selected-site', flash, { timeout: 30_000 });

      const axe = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze();
      expect(axe.violations.filter((v) => v.impact === 'serious' || v.impact === 'critical').map((v) => v.id)).toEqual([]);
    } finally {
      await net.cleanup();
      await disconnectKafka();
    }
  });

  test('a viewer sees details and notes but no write controls', async ({ page }) => {
    const { createNetwork, randomOrigin } = await import('../../src/fixtures/network.js');
    const { newRunId } = await import('../../src/support/ids.js');
    const net = await createNetwork(newRunId(), [randomOrigin()]);
    const site = net.sites[0]!.siteId;
    try {
      await signIn(page, 'viewer');
      await page.getByLabel('Region', { exact: true }).selectOption(net.regionId);
      await page.getByRole('tab', { name: 'Table' }).click();
      await page.getByRole('button', { name: `Show details for ${site}` }).click();
      const detail = page.getByTestId('site-detail');
      await expect(detail.getByText('Operator notes')).toBeVisible();
      await expect(detail.getByLabel('New note')).toHaveCount(0);
      await expect(page.getByRole('button', { name: /^Acknowledge / })).toHaveCount(0);
    } finally {
      await net.cleanup();
    }
  });
});
