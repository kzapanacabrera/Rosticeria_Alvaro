import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import { fileURLToPath } from "node:url";

// https://vitejs.dev/config/
export default defineConfig(({ mode }) => ({
  plugins: [react()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
  server: {
    port: 5173,
    host: "127.0.0.1",
    proxy: {
      "/api": {
        target:
          process.env.SPIEDO_API_PROXY_TARGET ||
          (mode === "postgres"
            ? "http://127.0.0.1:18081"
            : mode === "demo"
              ? "http://127.0.0.1:18080"
              : "http://127.0.0.1:18081"),
        changeOrigin: true,
      },
      "/ws": {
        target:
          process.env.SPIEDO_API_PROXY_TARGET ||
          (mode === "postgres"
            ? "http://127.0.0.1:18081"
            : mode === "demo"
              ? "http://127.0.0.1:18080"
              : "http://127.0.0.1:18081"),
        ws: true,
        changeOrigin: true,
      },
    },
  },
  build: {
    outDir: "dist",
    sourcemap: false,
    chunkSizeWarningLimit: 1000,
  },
}));
