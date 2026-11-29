import { APIRequestContext, Page, expect, request } from "@playwright/test";

export const API_URL = process.env.E2E_API_URL ?? "http://localhost:8080";
export const ADMIN = { username: "admin", password: "DevOnly!2026" };
export const PASSWORD = "Passw0rd!2026";

let cachedPresident: { token: string; username: string; personId: string } | null = null;

export function suffix(prefix: string): string {
  return `${prefix}.${Math.random().toString(36).slice(2, 10)}`;
}

export async function apiContext(): Promise<APIRequestContext> {
  return request.newContext({ baseURL: API_URL });
}

export async function loginViaApi(ctx: APIRequestContext, username: string, password: string): Promise<string> {
  const response = await ctx.post("/api/v1/auth/login", { data: { username, password } });
  expect(response.status(), `登录失败 ${username}: ${await response.text()}`).toBe(200);
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

export async function adminToken(ctx: APIRequestContext): Promise<string> {
  return loginViaApi(ctx, ADMIN.username, ADMIN.password);
}

export async function createAccount(
  ctx: APIRequestContext,
  token: string,
  options: { username: string; displayName: string; roleCode: string; scope?: string },
): Promise<{ personId: string; username: string }> {
  const response = await ctx.post("/api/v1/accounts", {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      name: options.displayName,
      username: options.username,
      password: PASSWORD,
      roles: [{ roleCode: options.roleCode, scopeType: options.scope ?? "SELF" }],
      reason: "B7 e2e",
    },
  });
  expect(response.status(), `建账号失败: ${await response.text()}`).toBe(200);
  const body = (await response.json()) as { personId: string };
  return { personId: body.personId, username: options.username };
}

/** 复用同一个 PRESIDENT（application:review / plan:approve / team:approve 都由它审批）。 */
export async function presidentAccount(ctx: APIRequestContext): Promise<{ username: string; token: string; personId: string }> {
  if (cachedPresident) {
    return cachedPresident;
  }
  const username = suffix("e2e.president");
  const admin = await adminToken(ctx);
  const account = await createAccount(ctx, admin, { username, displayName: "e2e 主席", roleCode: "PRESIDENT", scope: "GLOBAL" });
  const token = await loginViaApi(ctx, username, PASSWORD);
  cachedPresident = { token, username, personId: account.personId };
  return cachedPresident;
}

export async function presidentToken(ctx: APIRequestContext): Promise<string> {
  return (await presidentAccount(ctx)).token;
}

/**
 * 走完整入会链路：申请 → 提交 → 主席审批通过 → 管理员确认生效。
 * 与后端 ApiTestSupport.becomeMember 等价，保证后续用例的账号是「在册会员」。
 */
export async function becomeMember(
  ctx: APIRequestContext,
  options: { prefix: string; roleCode?: string },
): Promise<{ username: string; personId: string; token: string }> {
  const admin = await adminToken(ctx);
  const username = suffix(options.prefix);
  const account = await createAccount(ctx, admin, {
    username,
    displayName: `e2e ${options.prefix}`,
    roleCode: options.roleCode ?? "MEMBER",
    scope: "SELF",
  });
  const token = await loginViaApi(ctx, username, PASSWORD);

  const created = await ctx.post("/api/v1/applications", {
    headers: { Authorization: `Bearer ${token}` },
    data: { type: "JOIN", channel: "GENERAL", form: "{}" },
  });
  expect(created.status()).toBe(200);
  const applicationId = ((await created.json()) as { id: string }).id;

  const submitted = await ctx.post(`/api/v1/applications/${applicationId}/submit`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  expect(submitted.status()).toBe(200);

  const reviewed = await ctx.post(`/api/v1/applications/${applicationId}/review`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "APPROVE", comment: "e2e 通过" },
  });
  expect(reviewed.status()).toBe(200);

  const effected = await ctx.post(`/api/v1/applications/${applicationId}/effect`, {
    headers: { Authorization: `Bearer ${admin}` },
  });
  expect(effected.status()).toBe(200);

  return { username, personId: account.personId, token };
}

export async function createTerm(ctx: APIRequestContext): Promise<{ id: string }> {
  const response = await ctx.post("/api/v1/org/terms", {
    headers: { Authorization: `Bearer ${await adminToken(ctx)}` },
    data: { code: `T${Date.now()}`, name: `学期 ${Date.now()}` },
  });
  if (response.status() !== 200) {
    throw new Error(`建学期失败: ${response.status()} ${await response.text()}`);
  }
  return (await response.json()) as { id: string };
}

/** 通过 UI 登录（走真实登录页），成功后进入 Shell。 */
export async function loginViaUi(page: Page, username: string, password: string): Promise<void> {
  await page.goto("/#/home");
  await page.locator('input[name="username"]').fill(username);
  await page.locator('input[name="password"]').fill(password);
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByRole("navigation", { name: "主导航" })).toBeVisible();
}

export async function navTo(page: Page, label: string): Promise<void> {
  await page.getByRole("navigation", { name: "主导航" }).getByRole("button", { name: label }).click();
}