// Vite + Vitest configuration for the web UI. Unit tests run in jsdom; the ArcGIS map component is
// loaded lazily so tests never import the ArcGIS SDK. Coverage gate: 80% lines (CLAUDE.md).
import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: { port: 5173, strictPort: true },
  preview: { port: 4173, strictPort: true },
  build: { chunkSizeWarningLimit: 4000 },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['src/test-setup.ts'],
    reporters: ['default', ['junit', { outputFile: 'reports/junit-web.xml' }]],
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.test.{ts,tsx}', 'src/main.tsx', 'src/map/SiteMap.tsx', 'src/test-setup.ts', 'src/vite-env.d.ts'],
      thresholds: { lines: 80 },
      reportsDirectory: 'reports/coverage',
    },
  },
});
