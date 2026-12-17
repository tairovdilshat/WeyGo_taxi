import { defineConfig } from 'vite'

// Spring owns the HTML, the login session, CSRF and the shared stylesheet.
export default defineConfig({
  base: '/ride-ui/',
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    proxy: { '^/(?!ride-ui/)': { target: 'http://127.0.0.1:8080', changeOrigin: false } }
  },
  build: {
    outDir: '../src/main/resources/static/ride-ui',
    emptyOutDir: true,
    rollupOptions: { input: 'main.js', output: { entryFileNames: 'main.js' } }
  }
})
