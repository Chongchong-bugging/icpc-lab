import { expect, test } from "@playwright/test";
import { PASSWORD, adminToken, apiContext, becomeMember, createAccount, createTerm, loginViaApi, loginViaUi, navTo } from "./support/api";

test("AT-04 新生培训计划、单次时长统计与寒假任务周数", async ({ page }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);
  const mentor = await createAccount(ctx, admin, {
    username: `e2e.mentor.${Date.now()}`,
    displayName: "e2e 导师",
    roleCode: "MENTOR",
    scope: "GLOBAL",
  });
  const mentorToken = await loginViaApi(ctx, mentor.username, PASSWORD);
  const term = await createTerm(ctx);
  const newcomer = await becomeMember(ctx, { prefix: "e2e.newbie" });

  await loginViaUi(page, mentor.username, PASSWORD);
  await navTo(page, "新生培养");

  const planName = `e2e 新生培训 ${Date.now()}`;
  await page.getByLabel("名称").fill(planName);
  await page.getByLabel("开始日期").fill("2026-09-10");
  await page.getByRole("button", { name: "创建计划" }).click();
  await expect(page.getByText("培训计划已创建（草稿）。")).toBeVisible();

  await expect(page.getByText(planName)).toBeVisible();
  await page
    .getByRole("row")
    .filter({ hasText: planName })
    .getByRole("button", { name: "查看", exact: true })
    .click();
  await page.getByPlaceholder("场次标题").fill("第一讲 基础算法");
  await page.locator('input[type="datetime-local"]').fill("2026-09-10T14:00");
  await page.getByPlaceholder("分钟").fill("90");
  await page.getByRole("button", { name: "添加课程" }).click();
  await expect(page.getByText("课程已添加。")).toBeVisible();
  await expect(page.getByText(/共 1 场 \/ 90 分钟/)).toBeVisible();

  const winterPlan = await ctx.post("/api/v1/training-plans", {
    headers: { Authorization: `Bearer ${mentorToken}` },
    data: {
      termId: term.id,
      kind: "WINTER",
      title: "e2e 寒假训练",
      content: { goal: "寒假保持训练", weeklyFrequency: 3, sessionMinutes: 120, items: [] },
      reason: "AT-04 e2e",
    },
  });
  expect(winterPlan.status(), await winterPlan.text()).toBe(200);
  const winterPlanId = ((await winterPlan.json()) as { id: string }).id;

  const winterTask = await ctx.post("/api/v1/tasks/winter-template", {
    headers: { Authorization: `Bearer ${mentorToken}` },
    data: { planId: winterPlanId, titlePrefix: "寒假训练", assigneeIds: [newcomer.personId] },
  });
  expect(winterTask.status(), await winterTask.text()).toBe(200);

  await page.reload();
  await navTo(page, "训练任务");
  await expect(page.getByText(/寒假训练/).first()).toBeVisible();
});