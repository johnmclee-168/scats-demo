// Vitest configuration for the e2e package: unit tests for helpers live in src (files ending .test.ts);
// end-to-end scenarios live in tests/local, tests/cloud and tests/demo (files ending .e2e.ts).
// JUnit XML goes to reports/.
import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    include: ['src/**/*.test.ts', 'tests/**/*.e2e.ts'],
    setupFiles: ['src/support/load-env.ts'],
    testTimeout: 120_000,
    hookTimeout: 120_000,
    fileParallelism: true,
    reporters: ['default', ['junit', { outputFile: 'reports/junit-vitest.xml' }]],
    coverage: {
      provider: 'v8',
      include: ['src/support/**/*.ts', 'src/clients/avro.ts'],
      exclude: ['src/**/*.test.ts', 'src/support/load-env.ts'],
      thresholds: { lines: 80 },
      reportsDirectory: 'reports/coverage',
    },
  },
});
