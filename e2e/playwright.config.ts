import { defineConfig } from "@playwright/test";

/**
 * B7 WP-P0-31：浏览器端验收 e2e。
 *
 * 依赖两个已在跑的服务（本地或 CI 由 workflow 拉起）：
 * - 前端 Vite dev server（默认 http://localhost:5173，`/api` 代理到后端）
 * - 后端 Spring Boot（默认 http://localhost:8080，H2 + Flyway + 种子）
 *
 * 覆盖设置见 `.env` 或环境变量 E2E_BASE_URL / E2E_API_URL。
 */
export default defineConfig({
  testDir: "./tests",
  timeout: 90_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : [["list"]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? "http://localhost:5173",
    trace: "on-first-retry",
    screenshot: "only-on-failure",
    video: "off",
    locale: "zh-CN",
    timezoneId: "Asia/Shanghai",
  },
  outputDir: "./test-results",
});