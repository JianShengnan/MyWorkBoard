import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import tailwindcss from '@tailwindcss/vite'
import { VitePWA } from 'vite-plugin-pwa'
import { fileURLToPath, URL } from 'node:url'
import fs from 'node:fs'
import path from 'node:path'
import zlib from 'node:zlib'

function precompressGzip() {
  let outDir = 'dist'
  return {
    name: 'precompress-gzip',
    apply: 'build',
    configResolved(config) {
      outDir = path.resolve(config.root, config.build.outDir || 'dist')
    },
    closeBundle() {
      const exts = new Set(['.js', '.css', '.svg', '.json', '.webmanifest'])
      const walk = dir => {
        if (!fs.existsSync(dir)) return
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
          const full = path.join(dir, entry.name)
          if (entry.isDirectory()) { walk(full); continue }
          if (!exts.has(path.extname(entry.name))) continue
          const buf = fs.readFileSync(full)
          if (buf.length < 1024) continue
          const gz = zlib.gzipSync(buf, { level: 9 })
          if (gz.length < buf.length) fs.writeFileSync(`${full}.gz`, gz)
        }
      }
      walk(outDir)
    }
  }
}

export default defineConfig({
  plugins: [
    vue(),
    tailwindcss(),
    VitePWA({
      registerType: 'prompt',
      includeAssets: ['favicon.svg', 'favicon-32x32.png', 'apple-touch-icon.png'],
      manifest: {
        name: '拾序',
        short_name: '拾序',
        description: '工时、账本、任务与日常秩序工作台',
        lang: 'zh-CN',
        start_url: '/',
        scope: '/',
        display: 'standalone',
        background_color: '#f7f5f1',
        theme_color: '#f7f5f1',
        icons: [
          {
            src: '/pwa-192x192.png',
            sizes: '192x192',
            type: 'image/png',
            purpose: 'any'
          },
          {
            src: '/pwa-512x512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'any'
          },
          {
            src: '/pwa-maskable-512x512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable'
          }
        ]
      },
      workbox: {
        // 只预缓存应用壳与入口静态资源，懒加载业务页由 runtimeCaching 按访问缓存，
        // 避免首次打开即抢占带宽下载 5MB+ 全部重型 chunk（ECharts / Milkdown / html2canvas）。
        globPatterns: ['index.html', 'favicon*.{svg,png}', 'apple-touch-icon.png', 'pwa-*.png', 'assets/index-*.{js,css}', 'assets/vue-vendor-*.js'],
        maximumFileSizeToCacheInBytes: 3 * 1024 * 1024,
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/(api|mcp|dav|oauth|\.well-known|v3\/api-docs|swagger-ui|exam)/],
        cleanupOutdatedCaches: true,
        runtimeCaching: [
          {
            urlPattern: /\/assets\/.*\.(?:js|css|woff2?)$/i,
            handler: 'CacheFirst',
            options: {
              cacheName: 'shixu-lazy-assets-v1',
              expiration: { maxEntries: 120, maxAgeSeconds: 30 * 24 * 60 * 60 }
            }
          }
        ]
      }
    }),
    precompressGzip()
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
      '@ui': fileURLToPath(new URL('./packages/ui/src', import.meta.url))
    }
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080',
        changeOrigin: true
      },
      '/mcp': {
        target: process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080',
        changeOrigin: true
      },
      '^/oauth/(authorize|token|register|revoke)$': {
        target: process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080',
        changeOrigin: true
      },
      '/.well-known': {
        target: process.env.VITE_API_PROXY_TARGET || 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1500,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          if (id.includes('/vue/') || id.includes('/@vue/') || id.includes('/vue-router/') || id.includes('/pinia/')) return 'vue-vendor'
          if (id.includes('/echarts/') || id.includes('/zrender/')) return 'echarts-vendor'
          if (id.includes('/@milkdown/') || id.includes('/prosemirror')) return 'milkdown-vendor'
          if (id.includes('/lucide-vue-next/')) return 'lucide-icons'
        }
      }
    }
  }
})
