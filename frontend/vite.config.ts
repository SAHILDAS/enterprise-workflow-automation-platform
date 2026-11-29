/// <reference types="vitest/config" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// In development the UI talks to the services through the same path prefixes that nginx uses
// in production (/workflow-api, /execution-api), so the browser never needs CORS.
const workflowService = process.env.WORKFLOW_SERVICE_URL ?? 'http://localhost:8081';
const executionService = process.env.EXECUTION_SERVICE_URL ?? 'http://localhost:8082';

export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/workflow-api': { target: workflowService, rewrite: (path) => path.replace(/^\/workflow-api/, '') },
      '/execution-api': { target: executionService, rewrite: (path) => path.replace(/^\/execution-api/, '') },
    },
  },
  build: {
    sourcemap: true,
    chunkSizeWarningLimit: 1500,
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
});
