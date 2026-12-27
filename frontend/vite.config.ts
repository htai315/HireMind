import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: { '/api': process.env.HM_API_PROXY ?? 'http://127.0.0.1:8080' },
  },
  test: { environment: 'jsdom', restoreMocks: true, unstubGlobals: true },
})
