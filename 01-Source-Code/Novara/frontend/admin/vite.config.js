import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { fileURLToPath } from 'node:url';
export default defineConfig({
  plugins: [react({ jsxImportSource: '@novara/i18n' })],
  resolve: { alias: { '@novara/i18n': fileURLToPath(new URL('../shared/i18n', import.meta.url)) } },
  server: {
    proxy: { '/api': 'http://127.0.0.1:18080', '/media': 'http://127.0.0.1:18080' },
    fs: { allow: ['../..'] },
  },
  build: { sourcemap: false },
});
