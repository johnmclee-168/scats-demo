// Shared UI helper: signs in through the real identity provider login page (Keycloak locally).
import { expect, type Page } from '@playwright/test';
import { config, type TestUser } from '../../src/config.js';

export async function signIn(page: Page, user: TestUser = 'viewer'): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Sign in' }).click();
  await page.locator('#username').fill(user);
  await page.locator('#password').fill(config.password(user));
  await page.locator('#kc-login').click();
  await expect(page.getByRole('heading', { level: 1, name: 'John Lee SCATS Demo' })).toBeVisible();
  await expect(page.getByText(`Signed in as ${user}`)).toBeVisible();
}
