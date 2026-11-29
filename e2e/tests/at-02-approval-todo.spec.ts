import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, adminToken, createAccount, loginViaApi, loginViaUi, navTo, presidentToken } from "./support/api";

test("AT-02 审批者可见入会申请待办并查看流程节点", async ({ page }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);

  const username = `e2e.todo.${Date.now()}`;
  await createAccount(ctx, admin, { username, displayName: "e2e 待办申请人", roleCode: "MEMBER", scope: "SELF" });
  const token = await loginViaApi(ctx, username, PASSWORD);
  const created = await ctx.post("/api/v1/applications", {
    headers: { Authorization: `Bearer ${token}` },
    data: { type: "JOIN", channel: "GENERAL", form: "{}" },
  });
  const applicationId = ((await created.json()) as { id: string }).id;
  await ctx.post(`/api/v1/applications/${applicationId}/submit`, { headers: { Authorization: `Bearer ${token}` } });

  const president = await ctx.post("/api/v1/auth/login", {
    data: { username: "admin", password: "DevOnly!2026" },
  });
  expect(president.status()).toBe(200);

  const reviewerUsername = `e2e.reviewer.${Date.now()}`;
  await createAccount(ctx, admin, { username: reviewerUsername, displayName: "e2e 审批人", roleCode: "PRESIDENT", scope: "GLOBAL" });
  await presidentToken(ctx);

  await loginViaUi(page, reviewerUsername, PASSWORD);
  await navTo(page, "审批待办");

  const pending = page.locator("article", { has: page.getByRole("heading", { name: "待我处理" }) });
  const todo = pending.getByRole("button", { name: /入会/ }).first();
  await expect(todo).toBeVisible();
  await todo.click();
  await expect(page.getByText("流程详情")).toBeVisible();
  await expect(page.getByText(/第\s*1\s*级|节点/).first()).toBeVisible();
});