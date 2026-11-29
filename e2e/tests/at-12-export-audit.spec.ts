import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, adminToken, createAccount, createTerm, loginViaApi, loginViaUi, navTo, presidentToken } from "./support/api";

test("AT-12 成绩导入留修订、导出申请审批与下载同源同权限", async ({ page }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);
  const term = await createTerm(ctx);
  const president = await presidentToken(ctx);
  const officer = await createAccount(ctx, admin, {
    username: `e2e.office.${Date.now()}`,
    displayName: "e2e 干事",
    roleCode: "OFFICE",
    scope: "SELF",
  });
  const officerToken = await loginViaApi(ctx, officer.username, PASSWORD);

  // 成绩：建赛事与报名 → 录入 → 修订 → 修订历史可查
  const contest = await ctx.post("/api/v1/contests", {
    headers: { Authorization: `Bearer ${president}` },
    data: {
      seasonTermId: term.id,
      contestTypeCode: "SCHOOL",
      name: `e2e 校赛 ${Date.now()}`,
      registrationMode: "PERSON",
      registrationOpenAt: new Date(Date.now() - 3600_000).toISOString(),
      registrationCloseAt: new Date(Date.now() + 7 * 24 * 3600_000).toISOString(),
      fieldsJson: "{}",
      eligibilityJson: "{}",
      reason: "AT-12",
    },
  });
  const contestId = ((await contest.json()) as { id: string }).id;
  await ctx.put(`/api/v1/contests/${contestId}`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { status: "OPEN", reason: "开放报名" },
  });
  const person = await createAccount(ctx, admin, {
    username: `e2e.result.person.${Date.now()}`,
    displayName: "e2e 参赛者",
    roleCode: "MEMBER",
    scope: "SELF",
  });
  const registration = await ctx.post(`/api/v1/contests/${contestId}/registrations`, {
    headers: { Authorization: `Bearer ${await loginViaApi(ctx, person.username, PASSWORD)}` },
    data: { formJson: "{}", reason: "报名" },
  });
  const registrationId = ((await registration.json()) as { id: string }).id;
  await ctx.post(`/api/v1/registrations/${registrationId}/review`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { decision: "APPROVE", comment: "通过" },
  });
  const imported = await ctx.post(`/api/v1/contests/${contestId}/results/import`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { rows: [{ registrationId, rankNo: 2, score: 300, award: "三等奖" }] },
  });
  expect(imported.status(), await imported.text()).toBe(200);
  const revised = await ctx.post(`/api/v1/contests/${contestId}/results`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { registrationId, rankNo: 1, score: 400, award: "二等奖", reason: "成绩复核更正" },
  });
  expect(revised.status(), await revised.text()).toBe(200);
  const revisedId = ((await revised.json()) as { id: string }).id;
  const revisions = (await (await ctx.get(`/api/v1/contests/${contestId}/results/${revisedId}/revisions`, {
    headers: { Authorization: `Bearer ${president}` },
  })).json()) as { reason: string }[];
  expect(revisions.some((revision) => revision.reason === "成绩复核更正")).toBe(true);

  // 导出：干事申请 → 主席审批 → 干事下载
  await loginViaUi(page, officer.username, PASSWORD);
  await navTo(page, "导出中心");
  await page.getByRole("button", { name: "提交申请" }).click();
  await expect(page.getByText("导出申请已提交，等待审批。")).toBeVisible();

  const jobs = (await (await ctx.get("/api/v1/exports", { headers: { Authorization: `Bearer ${officerToken}` } })).json()) as {
    id: string;
    status: string;
  }[];
  const job = jobs[0];
  expect(job.status).toBe("PENDING");

  const approved = await ctx.post(`/api/v1/exports/${job.id}/approve`, {
    headers: { Authorization: `Bearer ${president}` },
  });
  expect(approved.status(), await approved.text()).toBe(200);

  await page.reload();
  await navTo(page, "导出中心");
  const download = page.waitForEvent("popup");
  await page.getByRole("button", { name: "下载" }).first().click();
  await expect(page.getByText(/已生成 \d+ 行，开始下载。/)).toBeVisible();
  const popup = await download;
  await popup.close();
});