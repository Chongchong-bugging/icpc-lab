import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, adminToken, becomeMember, createAccount, createTerm, loginViaApi, loginViaUi, navTo, presidentToken } from "./support/api";

test("AT-03 队伍创建、提交与公示（3 人规则可配）", async ({ page }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);
  await createTerm(ctx);
  const captain = await becomeMember(ctx, { prefix: "e2e.captain", roleCode: "CAPTAIN" });
  const teammate = await createAccount(ctx, admin, {
    username: `e2e.teammate.${Date.now()}`,
    displayName: "e2e 队友",
    roleCode: "MEMBER",
    scope: "SELF",
  });
  const another = await createAccount(ctx, admin, {
    username: `e2e.teammate2.${Date.now()}`,
    displayName: "e2e 队友二",
    roleCode: "MEMBER",
    scope: "SELF",
  });
  const captainToken = await loginViaApi(ctx, captain.username, PASSWORD);
  const teamName = `e2e 队 ${Date.now()}`;

  await loginViaUi(page, captain.username, PASSWORD);
  await navTo(page, "队伍");
  await page.getByLabel("队名").fill(teamName);
  await page.getByRole("button", { name: "创建", exact: true }).click();
  await expect(page.getByText("队伍已创建。")).toBeVisible();

  await page.getByRole("button", { name: "查看", exact: true }).first().click();
  await page.getByPlaceholder("成员 personId").fill(teammate.personId);
  await page.getByRole("button", { name: "添加成员" }).click();
  await expect(page.getByText("成员已加入。")).toBeVisible();
  await page.getByPlaceholder("成员 personId").fill(another.personId);
  await page.getByRole("button", { name: "添加成员" }).click();
  await expect(page.getByText("成员已加入。")).toBeVisible();

  await page.getByRole("button", { name: "提交确认" }).click();
  await expect(page.getByText("队伍已提交审核。")).toBeVisible();

  const teams = (await (await ctx.get("/api/v1/teams?page=0&size=50", {
    headers: { Authorization: `Bearer ${captainToken}` },
  })).json()) as { items: { id: string; name: string; status: string }[] };
  const team = teams.items.find((item) => item.name === teamName);
  expect(team, "队伍应出现在列表中").toBeTruthy();
  expect(team!.status).toBe("PENDING");

  const approved = await ctx.post(`/api/v1/teams/${team!.id}/approve`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "APPROVE", comment: "同意组队" },
  });
  expect(approved.status()).toBe(200);

  await page.reload();
  await navTo(page, "队伍");
  await expect(page.getByText("已确认").first()).toBeVisible();
});