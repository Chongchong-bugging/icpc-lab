import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, becomeMember, createTerm, loginViaApi, loginViaUi, navTo, presidentAccount, presidentToken } from "./support/api";

test("AT-08 非 XCPC 校内审核通过后显示待外部确认，不冒充报名成功", async ({ page }) => {
  const ctx = await apiContext();
  const term = await createTerm(ctx);
  const member = await becomeMember(ctx, { prefix: "e2e.nonxcpc" });
  const president = await presidentAccount(ctx);
  const contestName = `e2e 蓝桥杯 ${Date.now()}`;

  const created = await ctx.post("/api/v1/contests", {
    headers: { Authorization: `Bearer ${president.token}` },
    data: {
      seasonTermId: term.id,
      contestTypeCode: "LANQIAO",
      name: contestName,
      registrationMode: "PERSON",
      registrationOpenAt: new Date(Date.now() - 3600_000).toISOString(),
      registrationCloseAt: new Date(Date.now() + 7 * 24 * 3600_000).toISOString(),
      fieldsJson: "{}",
      eligibilityJson: "{}",
      externalOrganizer: "蓝桥杯组委会",
      reason: "AT-08",
    },
  });
  const contestId = ((await created.json()) as { id: string }).id;
  await ctx.put(`/api/v1/contests/${contestId}`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { status: "OPEN", reason: "开放报名" },
  });

  const registration = await ctx.post(`/api/v1/contests/${contestId}/registrations`, {
    headers: { Authorization: `Bearer ${await loginViaApi(ctx, member.username, PASSWORD)}` },
    data: { formJson: "{}", reason: "报名" },
  });
  expect(registration.status(), await registration.text()).toBe(200);

  await loginViaUi(page, president.username, PASSWORD);
  await navTo(page, "竞赛与报名");
  await page.getByRole("row", { name: new RegExp(contestName) }).getByRole("button", { name: "查看" }).click();
  await expect(page.getByText("校内待审").first()).toBeVisible();

  await page.getByRole("button", { name: "通过", exact: true }).click();
  await expect(page.getByText("已通过校内审核，等待外部确认。")).toBeVisible();
  await expect(page.getByRole("cell", { name: "待外部确认" }).first()).toBeVisible();

  await page.getByRole("button", { name: "外部确认" }).click();
  await expect(page.getByText("已确认外部报名成功。")).toBeVisible();
  await expect(page.getByRole("cell", { name: "已确认报名" }).first()).toBeVisible();
});