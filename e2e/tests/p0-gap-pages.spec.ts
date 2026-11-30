import { expect, test, type APIRequestContext } from "@playwright/test";
import { apiContext, loginViaUi, navTo, presidentAccount, suffix } from "./support/api";

/**
 * P0 收尾缺口页面的浏览器验收：暑训日历（Q-B7-04）、附件上传与签名下载（TECH-13）、
 * 批量导入（Q-B8-02）、成员端「我的报名」状态（Q-B7-06）。
 */
test.describe("P0 收尾缺口页面", () => {
  test("summer calendar page generates BR-14 template and records changes (Q-B7-04)", async ({ page }) => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx, president.token);

    await loginViaUi(page, president.username, "Passw0rd!2026");
    await navTo(page, "暑训日历");
    await expect(page.getByRole("heading", { name: "暑训日历", exact: true })).toBeVisible();

    await page.locator("select").first().selectOption(term.id);
    await page.getByLabel("开始日期").fill("2026-07-06");
    await page.getByLabel("结束日期").fill("2026-07-19");
    await page.getByRole("button", { name: "生成" }).click();
    await expect(page.getByText("周一到周六训练")).toBeVisible();

    await page.getByRole("button", { name: "查看" }).first().click();
    await expect(page.getByRole("cell", { name: "休息" }).first()).toBeVisible();
    await expect(page.getByText("2026-07-11")).toBeVisible();
    await ctx.dispose();
  });

  test("attachment page uploads with sha256 and signed link (TECH-13)", async ({ page }) => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    await loginViaUi(page, president.username, "Passw0rd!2026");
    await navTo(page, "附件");
    await expect(page.getByRole("heading", { name: "附件" })).toBeVisible();

    await page.locator('input[type="file"]').setInputFiles({
      name: "note-" + suffix("f") + ".txt",
      mimeType: "text/plain",
      buffer: Buffer.from("训练资料", "utf8"),
    });
    await page.getByRole("button", { name: "上传" }).click();
    await expect(page.getByText("上传成功")).toBeVisible();
    await expect(page.getByText(/^[a-f0-9]{64}$/)).toBeVisible();
    await expect(page.getByRole("link", { name: "打开签名下载链接" })).toBeVisible();
    await ctx.dispose();
  });

  test("import page validates first, shows row errors and keeps errors.csv (Q-B8-02)", async ({ page }) => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    await loginViaUi(page, president.username, "Passw0rd!2026");
    await navTo(page, "批量导入");
    await expect(page.getByRole("heading", { name: "批量导入" })).toBeVisible();

    const csv = [
      "学号,姓名,邮箱,电话,专业,年级",
      "1,坏学号,a@b.edu.cn,13800000000,计算机,1",
      "S" + suffix("s").replace(/\\W/g, "") + ",正常同学,a@b.edu.cn,13800000001,计算机,1",
    ].join("\n");
    await page.locator('input[type="file"]').setInputFiles({
      name: "members-" + suffix("i") + ".csv",
      mimeType: "text/csv",
      buffer: Buffer.from(csv, "utf8"),
    });
    await page.getByRole("button", { name: "校验" }).click();
    await expect(page.getByText("校验完成")).toBeVisible();
    await expect(page.getByRole("cell", { name: "INVALID_STUDENT_NO" }).first()).toBeVisible();
    await expect(page.getByRole("button", { name: "下载错误清单" })).toBeVisible();
    await expect(page.getByRole("button", { name: "入账" })).toBeEnabled();
    await ctx.dispose();
  });

  test("contests page lists my registrations with in-school vs external status (Q-B7-06)", async ({ page }) => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    await loginViaUi(page, president.username, "Passw0rd!2026");
    await navTo(page, "竞赛与报名");
    await expect(page.getByRole("heading", { name: "我的报名" })).toBeVisible();
    await expect(page.getByText("状态区分校内审核与主办方确认")).toBeVisible();
    await ctx.dispose();
  });
});

async function createTerm(ctx: APIRequestContext, token: string) {
  const created = await ctx.post("/api/v1/org/terms", {
    data: {
      code: "T" + suffix("t").replace(/\W/g, "").toUpperCase(),
      name: "学期 " + suffix("s"),
      startDate: "2026-07-01",
      endDate: "2026-09-30",
    },
    headers: { Authorization: `Bearer ${token}` },
  });
  expect(created.status()).toBe(200);
  return (await created.json()) as { id: string };
}