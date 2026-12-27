import { fileURLToPath, URL } from 'node:url'

import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

// The backend listens on the IPv4 loopback address only.
const backend = 'http://127.0.0.1:8081'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5173,
    strictPort: true,
    // The browser only talks to this server, so the backend needs no CORS rules.
    proxy: {
      '/api/': backend,
      '^/actuator/health$': backend,
    },
  },
  test: {
    environment: 'jsdom',
  },
})
