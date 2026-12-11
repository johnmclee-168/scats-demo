// E2E-10 (NFR-06): keyboard-only use of the main screen and an axe scan (WCAG 2.2 A/AA rules) with
// no serious or critical violations, on both the map and the table views.
import { expect, test } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { signIn } from './login.js';

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

async function seriousViolations(page: import('@playwright/test').Page, exclude: string[] = []) {
  let builder = new AxeBuilder({ page }).withTags(WCAG_TAGS);
  for (const selector of exclude) builder = builder.exclude(selector);
  const result = await builder.analyze();
  return result.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => `${v.id}: ${v.nodes.length} node(s)`);
}

test('E2E-10 keyboard navigation and WCAG 2.2 AA scan', async ({ page }) => {
  await signIn(page, 'viewer');
  await expect(page.getByTestId('site-map')).not.toHaveAttribute('data-site-count', '0', { timeout: 30_000 });

  // Skip link is the first focusable element and moves focus to the main content.
  await page.keyboard.press('Tab');
  await expect(page.getByRole('link', { name: 'Skip to content' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#main')).toBeFocused();

  // Tab to the region filter, the mode filter, then to the selected tab; arrow keys switch views.
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('Region', { exact: true })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('Mode', { exact: true })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('tab', { name: 'Map' })).toBeFocused();
  await page.keyboard.press('ArrowRight');
  await expect(page.getByRole('tab', { name: 'Table' })).toBeFocused();
  await expect(page.getByRole('tab', { name: 'Table' })).toHaveAttribute('aria-selected', 'true');
  await expect(page.getByTestId('site-table')).toBeVisible();

  expect(await seriousViolations(page)).toEqual([]);

  await page.keyboard.press('ArrowLeft');
  await expect(page.getByRole('tab', { name: 'Map' })).toHaveAttribute('aria-selected', 'true');
  // The map view, including the ArcGIS SDK's own widgets, is scanned too (nothing excluded).
  expect(await seriousViolations(page)).toEqual([]);
});
