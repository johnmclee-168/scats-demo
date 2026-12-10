// Playwright configuration for the `ui` suite (tests/ui/*.spec.ts) against the web UI.
// Traces are kept on failure; HTML and JUnit reports go to reports/ (git-ignored).
import { defineConfig, devices } from '@playwright/test';
import './src/support/load-env.js';

export default defineConfig({
  testDir: 'tests/ui',
  timeout: 60_000,
  expect: { timeout: 15_000 },
  fullyParallel: true,
  retries: process.env.CI ? 1 : 0,
  reporter: [
    ['list'],
    ['junit', { outputFile: 'reports/junit-playwright.xml' }],
    ['html', { outputFolder: 'reports/playwright', open: 'never' }],
  ],
  use: {
    baseURL: process.env.E2E_WEB_URL ?? 'http://localhost:5173',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
