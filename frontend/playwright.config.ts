import { defineConfig, devices } from "@playwright/test";
const port = process.env.SPIEDO_E2E_PORT || "5173";
const baseURL = `http://127.0.0.1:${port}`;
export default defineConfig({
  testDir: "./e2e",
  fullyParallel: false,
  workers: 1,
  use: {
    baseURL,
    screenshot: "only-on-failure",
    trace: "retain-on-failure",
  },
  projects: [{ name: "chromium", use: { ...devices["Desktop Chrome"] } }],
  webServer: {
    command: `npm run dev:demo -- --port ${port} --strictPort`,
    url: baseURL,
    reuseExistingServer: process.env.SPIEDO_E2E_REUSE !== "false",
    env: {
      SPIEDO_API_PROXY_TARGET:
        process.env.SPIEDO_API_PROXY_TARGET || "http://127.0.0.1:18080",
    },
  },
});
