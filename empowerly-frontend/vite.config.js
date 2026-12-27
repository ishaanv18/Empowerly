import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  // sockjs-client expects a Node-style global.
  define: { global: 'globalThis' },
  // The backend only accepts browser requests from port 5173, so never drift to another one.
  server: { port: 5173, strictPort: true },
})
