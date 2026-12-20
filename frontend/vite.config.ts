import { readFileSync } from 'node:fs'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

/**
 * The site-wide security headers from vercel.json, so `npm run preview` serves the built app exactly as
 * Vercel will, CSP included. (Not applied to `npm run dev`: Vite's dev server needs inline scripts.)
 */
function vercelHeaders(): Record<string, string> {
  const config = JSON.parse(readFileSync(new URL('./vercel.json', import.meta.url), 'utf8')) as {
    headers: { source: string; headers: { key: string; value: string }[] }[]
  }
  const site = config.headers.find((h) => h.source === '/(.*)')
  const headers = Object.fromEntries((site?.headers ?? []).map((h) => [h.key, h.value]))
  // Preview runs on plain http://localhost; these two only make sense over HTTPS.
  delete headers['Strict-Transport-Security']
  if (headers['Content-Security-Policy']) {
    headers['Content-Security-Policy'] = headers['Content-Security-Policy'].replace('; upgrade-insecure-requests', '')
  }
  return headers
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
  preview: {
    port: 4173,
    headers: vercelHeaders(),
    proxy: {
      '/api': 'http://localhost:8080',
      '/ws': { target: 'ws://localhost:8080', ws: true },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: { modules: { classNameStrategy: 'non-scoped' } },
    restoreMocks: true,
  },
})
