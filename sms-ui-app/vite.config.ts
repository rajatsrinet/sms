import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

// In development the Vite server stands in for API Management: it forwards the API paths
// to the two services, so the browser talks to a single origin.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/sms/student': 'http://localhost:8082',
      '/sms/staff': 'http://localhost:8083',
      '/sms/schools': 'http://localhost:8083',
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: ['./src/test/setup.ts'],
  },
});
