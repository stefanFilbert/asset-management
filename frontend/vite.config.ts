import { fileURLToPath, URL } from 'node:url'
import tailwindcss from '@tailwindcss/vite'
import { tanstackRouter } from '@tanstack/router-plugin/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { VitePWA } from 'vite-plugin-pwa'

export default defineConfig({
  // .vite/manifest.json, for the bundle-size check (scripts/check-mobile-bundle.mjs)
  build: { manifest: true },
  plugins: [
    // Must come before react(). Splits every route into its own chunk (NFR-PER-02).
    tanstackRouter({ target: 'react', autoCodeSplitting: true }),
    react(),
    tailwindcss(),
    VitePWA({
      registerType: 'autoUpdate',
      manifest: {
        name: 'AssetHub',
        short_name: 'AssetHub',
        lang: 'id',
        start_url: '/m',
        scope: '/',
        display: 'standalone',
        theme_color: '#0f172a',
        background_color: '#ffffff',
      },
      // Icons (64/192/512, maskable, apple-touch) and their head links are built from public/favicon.svg, which
      // installing on Android and iOS needs (FR-ESS-05). Replace that file with the company logo.
      pwaAssets: { image: 'public/favicon.svg' },
      workbox: {
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api\//, /^\/auth\//],
      },
    }),
  ],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  server: {
    proxy: {
      '/api': process.env.API_PROXY ?? 'http://localhost:8080',
      '/auth': process.env.AUTH_PROXY ?? 'http://localhost:8180',
    },
  },
})
