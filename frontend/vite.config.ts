import { defineConfig } from 'vitest/config';
import react from '@vitejs/plugin-react';

export default defineConfig({
  // Defaults to root for local dev, Docker/nginx and Cloudflare Pages.
  // The GitHub Pages workflow sets VITE_BASE_PATH=/<repo>/ so assets and
  // client-side routes resolve under https://<user>.github.io/<repo>/.
  base: process.env.VITE_BASE_PATH || '/',
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  preview: {
    port: 4173,
  },
  build: {
    rollupOptions: {
      output: {
        manualChunks(id) {
          // Monaco is loaded lazily by CodeEditor; let Rollup split it naturally
          // so the initial page does not preload the multi-megabyte editor chunk.
          if (id.includes('node_modules') && !id.includes('monaco-editor')) return 'vendor';
        },
      },
    },
  },
  test: {
    globals: true,
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
  },
});
