import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, becomeMember, loginViaUi } from "./support/api";

test("AT-11 越权页面不可见，直连 hash 也回落到首页", async ({ page }) => {
  const ctx = await apiContext();
  const member = await becomeMember(ctx, { prefix: "e2e.guard" });

  await loginViaUi(page, member.username, PASSWORD);
  await expect(page.getByRole("button", { name: "导出中心" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "组织管理" })).toHaveCount(0);

  await page.goto("/#/exports");
  await expect(page).toHaveURL(/#\/home$/);
  await expect(page.getByRole("button", { name: "首页" })).toBeVisible();
});