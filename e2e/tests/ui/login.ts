// Shared UI helper: signs in through the real identity provider page - Keycloak locally, the
// Cognito hosted UI with E2E_TARGET=demo (password read from SSM at run time).
import { expect, type Page } from '@playwright/test';
import { config, type TestUser } from '../../src/config.js';

export async function signIn(page: Page, user: TestUser = 'viewer'): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Sign in' }).click();
  if (config.target === 'demo') {
    const { cognitoPassword } = await import('../../src/clients/cognito.js');
    await page.locator('input[name="username"]:visible').fill(user);
    await page.locator('input[name="password"]:visible').fill(await cognitoPassword(user));
    await page.locator('input[name="signInSubmitButton"]:visible').click();
  } else {
    await page.locator('#username').fill(user);
    await page.locator('#password').fill(config.password(user));
    await page.locator('#kc-login').click();
  }
  await expect(page.getByRole('heading', { level: 1, name: 'John Lee SCATS Demo' })).toBeVisible();
  await expect(page.getByText(`Signed in as ${user}`)).toBeVisible();
}
