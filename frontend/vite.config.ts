import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'
import { resolve } from 'node:path'

export default defineConfig({
  plugins: [react()],
  build: {
    rollupOptions: {
      input: process.env.VITE_M0_DEMO === 'off' ? 'index.html' : ['index.html', 'demo/index.html'],
    },
  },
  server: {
    fs: { allow: [resolve('.'), resolve('../tests/fixtures/m0/scenario.json')] },
    proxy: { '/api': process.env.HM_API_PROXY ?? 'http://127.0.0.1:8080' },
  },
  test: { environment: 'jsdom', restoreMocks: true, unstubGlobals: true },
})
