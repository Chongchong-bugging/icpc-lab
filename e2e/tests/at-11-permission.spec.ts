import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, becomeMember, loginViaApi, loginViaUi } from "./support/api";

test("AT-11 越权页面不可见，直连 hash 也回落到首页", async ({ page }) => {
  const ctx = await apiContext();
  const member = await becomeMember(ctx, { prefix: "e2e.guard" });

  await loginViaUi(page, member.username, PASSWORD);
  // 会员无导出权限（report:read）与系统管理权限（account:read）
  await expect(page.getByRole("button", { name: "导出中心" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "系统管理" })).toHaveCount(0);

  // 组织目录对会员只读：页面可看，写接口仍被拒绝
  const token = await loginViaApi(ctx, member.username, PASSWORD);
  const forbidden = await ctx.post("/api/v1/org/terms", {
    headers: { Authorization: `Bearer ${token}` },
    data: { code: `E2E-DENIED-${Date.now()}`, name: "不应创建" },
  });
  expect(forbidden.status(), await forbidden.text()).toBe(403);

  await page.goto("/#/admin");
  await expect(page).toHaveURL(/#\/home$/);
  await expect(page.getByRole("button", { name: "首页" })).toBeVisible();
});