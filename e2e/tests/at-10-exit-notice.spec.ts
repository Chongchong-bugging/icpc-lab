import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, becomeMember, loginViaUi, navTo, presidentToken } from "./support/api";

test("AT-10 退出申请需满足集训队 15 个工作日告知期", async ({ page }) => {
  const ctx = await apiContext();
  const member = await becomeMember(ctx, { prefix: "e2e.exit" });
  const memberToken = (await (await ctx.post("/api/v1/auth/login", {
    data: { username: member.username, password: PASSWORD },
  })).json()) as { accessToken: string };

  // 先走一次「转入集训队」使成员成为 TEAM_MEMBER，退出才适用 15 个工作日告知期。
  const transfer = await ctx.post("/api/v1/applications", {
    headers: { Authorization: `Bearer ${memberToken.accessToken}` },
    data: { type: "TRANSFER", channel: "GENERAL", form: "{}" },
  });
  const transferId = ((await transfer.json()) as { id: string }).id;
  await ctx.post(`/api/v1/applications/${transferId}/submit`, {
    headers: { Authorization: `Bearer ${memberToken.accessToken}` },
  });
  await ctx.post(`/api/v1/applications/${transferId}/review`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "APPROVE", comment: "同意转入" },
  });
  const effected = await ctx.post(`/api/v1/applications/${transferId}/effect`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { reason: "转入生效" },
  });
  expect(effected.status(), await effected.text()).toBe(200);

  await loginViaUi(page, member.username, PASSWORD);
  await navTo(page, "入会申请");

  await page.getByLabel("类型").selectOption("EXIT");
  const desired = new Date(Date.now() + 4 * 24 * 3600_000).toISOString().slice(0, 10);
  await page.getByRole("textbox", { name: /材料/ }).fill(JSON.stringify({ desiredExitDate: desired }));
  await page.getByRole("button", { name: "保存草稿" }).click();
  await expect(page.getByText("申请草稿已创建，请提交审核。")).toBeVisible();
  await page.getByRole("button", { name: "提交" }).click();

  await expect(page.locator("p.error")).toContainText("提前 15 个工作日");
  await expect(page.getByText("已提交，等待审批。")).toHaveCount(0);
});