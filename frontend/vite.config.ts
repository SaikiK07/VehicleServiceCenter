import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// The React dev server proxies /api to the Java API so both run side by side.
// VSC_API_URL lets `npm run dev` follow the API to another port (see dev.cmd),
// while the default keeps the documented 8080 setup unchanged.
const apiTarget = process.env.VSC_API_URL ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: apiTarget,
        changeOrigin: true,
      },
    },
  },
})
