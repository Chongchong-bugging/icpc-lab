import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, adminToken, createAccount, loginViaUi, loginViaApi, navTo, presidentToken } from "./support/api";

test("AT-01 入会申请提交、退回后重提并可审批生效", async ({ page }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);
  const username = `e2e.applicant.${Date.now()}`;
  await createAccount(ctx, admin, { username, displayName: "e2e 申请人", roleCode: "MEMBER", scope: "SELF" });
  const applicantToken = await loginViaApi(ctx, username, PASSWORD);

  await loginViaUi(page, username, PASSWORD);
  await navTo(page, "入会申请");

  await page.getByRole("textbox", { name: /材料/ }).fill(JSON.stringify({ statement: "计算机学院大一新生，申请加入实验室" }));
  await page.getByRole("textbox", { name: "申请说明" }).fill("AT-01 e2e");
  await page.getByRole("button", { name: "保存草稿" }).click();
  await expect(page.getByText("申请草稿已创建，请提交审核。")).toBeVisible();
  await expect(page.getByText("草稿").first()).toBeVisible();

  await page.getByRole("button", { name: "提交" }).click();
  await expect(page.getByText("已提交，等待审批。")).toBeVisible();

  const mine = await ctx.get("/api/v1/applications/mine", { headers: { Authorization: `Bearer ${applicantToken}` } });
  const applicationId = ((await mine.json()) as { id: string }[])[0].id;

  const returned = await ctx.post(`/api/v1/applications/${applicationId}/review`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "RETURN", comment: "材料需补充", reason: "退回修改" },
  });
  expect(returned.status()).toBe(200);

  await page.reload();
  await navTo(page, "入会申请");
  await expect(page.getByText("退回修改").first()).toBeVisible();
  await page.getByRole("button", { name: "提交" }).click();
  await expect(page.getByText("已提交，等待审批。")).toBeVisible();

  const approved = await ctx.post(`/api/v1/applications/${applicationId}/review`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "APPROVE", comment: "同意入会", reason: "通过" },
  });
  expect(approved.status()).toBe(200);
  const effected = await ctx.post(`/api/v1/applications/${applicationId}/effect`, {
    headers: { Authorization: `Bearer ${admin}` },
  });
  expect(effected.status()).toBe(200);

  await page.reload();
  await navTo(page, "入会申请");
  await expect(page.getByText("已通过").first()).toBeVisible();
});