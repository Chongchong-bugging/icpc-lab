import { expect, test } from "@playwright/test";
import {
  ADMIN,
  PASSWORD,
  adminToken,
  apiContext,
  becomeMember,
  createAccount,
  loginViaUi,
  navTo,
  suffix,
} from "./support/api";

const API = "http://localhost:8080";

const uniq = (prefix: string) => suffix(prefix).replace(/[^a-zA-Z0-9]/g, "");

async function createCategory(ctx: any, token: string, name: string): Promise<any> {
  const code = `E2EP1${uniq("c")}`;
  const response = await ctx.post(`${API}/api/v1/algorithm-categories`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { code, name },
  });
  expect(response.status()).toBe(200);
  return response.json();
}

async function createTag(ctx: any, token: string, name: string): Promise<any> {
  const response = await ctx.post(`${API}/api/v1/tags`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { name, type: "SKILL" },
  });
  expect(response.status()).toBe(200);
  return response.json();
}

async function createProblem(ctx: any, token: string, title: string, categoryId: string, tagId: string): Promise<any> {
  const response = await ctx.post(`${API}/api/v1/problems`, {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      title,
      source: "E2E",
      statement: "e2e 题面",
      solutionUrl: "https://example.com/solution",
      algorithms: [{ categoryId, primary: true }],
      tagIds: [tagId],
    },
  });
  expect(response.status()).toBe(200);
  return response.json();
}

test("FR-42 题目草稿经独立审核后才对读者可见", async () => {
  const ctx = await apiContext();
  try {
    const admin = await adminToken(ctx);
    const category = await createCategory(ctx, admin, `e2e 分类 ${uniq("cat")}`);
    const tag = await createTag(ctx, admin, `e2e 标签 ${uniq("tag")}`);
    const title = `e2e 审核题 ${uniq("title")}`;
    const problem = await createProblem(ctx, admin, title, category.id, tag.id);
    expect(problem.reviewStatus).toBe("DRAFT");

    const reader = await becomeMember(ctx, { prefix: "p1reader" });
    const hidden = await ctx.get(`${API}/api/v1/problems/search`, {
      headers: { Authorization: `Bearer ${reader.token}` },
      params: { keyword: title },
    });
    expect(hidden.status()).toBe(200);
    expect((await hidden.json()).total).toBe(0);

    const submitted = await ctx.post(`${API}/api/v1/problems/${problem.id}/submit`, {
      headers: { Authorization: `Bearer ${admin}` },
    });
    expect(submitted.status()).toBe(200);
    expect((await submitted.json()).reviewStatus).toBe("PENDING_REVIEW");

    const selfReview = await ctx.post(`${API}/api/v1/problems/${problem.id}/review`, {
      headers: { Authorization: `Bearer ${admin}` },
      data: { decision: "APPROVE", comment: "自审" },
    });
    expect(selfReview.status()).toBe(403);
    expect((await selfReview.json()).code).toBe("SELF_REVIEW_DENIED");

    const mentorUsername = `e2e.${uniq("mentor")}`;
    const mentor = await createAccount(ctx, admin, {
      username: mentorUsername,
      displayName: "e2e 导师",
      roleCode: "MENTOR",
      scope: "GLOBAL",
    });
    const mentorLogin = await ctx.post(`${API}/api/v1/auth/login`, {
      data: { username: mentorUsername, password: PASSWORD },
    });
    const mentorToken = (await mentorLogin.json()).accessToken;
    expect(mentor.personId).toBeTruthy();

    const approved = await ctx.post(`${API}/api/v1/problems/${problem.id}/review`, {
      headers: { Authorization: `Bearer ${mentorToken}` },
      data: { decision: "APPROVE", comment: "通过" },
    });
    expect(approved.status()).toBe(200);
    expect((await approved.json()).reviewStatus).toBe("APPROVED");

    const visible = await ctx.get(`${API}/api/v1/problems/search`, {
      headers: { Authorization: `Bearer ${reader.token}` },
      params: { keyword: title },
    });
    expect((await visible.json()).total).toBe(1);

    const versions = await ctx.get(`${API}/api/v1/problems/${problem.id}/versions`, {
      headers: { Authorization: `Bearer ${mentorToken}` },
    });
    expect(versions.status()).toBe(200);
    expect((await versions.json()).length).toBeGreaterThanOrEqual(1);
  } finally {
    await ctx.dispose();
  }
});

test("FR-44 检索、保存视图与 FR-43 未评估提示、FR-39 学习路线", async ({ page }) => {
  const ctx = await apiContext();
  try {
    const admin = await adminToken(ctx);
    const category = await createCategory(ctx, admin, `e2e 路线分类 ${uniq("route")}`);
    const tag = await createTag(ctx, admin, `e2e 检索标签 ${uniq("rtag")}`);
    const title = `e2e 检索题 ${uniq("rtitle")}`;
    const problem = await createProblem(ctx, admin, title, category.id, tag.id);
    await ctx.post(`${API}/api/v1/problems/${problem.id}/submit`, {
      headers: { Authorization: `Bearer ${admin}` },
    });
    const mentorUsername = `e2e.${uniq("mentor")}`;
    await createAccount(ctx, admin, {
      username: mentorUsername,
      displayName: "e2e 导师",
      roleCode: "MENTOR",
      scope: "GLOBAL",
    });
    const mentorLogin = await ctx.post(`${API}/api/v1/auth/login`, {
      data: { username: mentorUsername, password: PASSWORD },
    });
    const mentorToken = (await mentorLogin.json()).accessToken;
    await ctx.post(`${API}/api/v1/problems/${problem.id}/review`, {
      headers: { Authorization: `Bearer ${mentorToken}` },
      data: { decision: "APPROVE", comment: "通过" },
    });

    const reader = await becomeMember(ctx, { prefix: "p1search" });
    const viewName = `e2e 视图 ${uniq("view")}`;
    const saved = await ctx.post(`${API}/api/v1/problems/views`, {
      headers: { Authorization: `Bearer ${reader.token}` },
      data: { name: viewName, filtersJson: "{\"keyword\":\"e2e\"}" },
    });
    expect(saved.status()).toBe(200);
    const views = await ctx.get(`${API}/api/v1/problems/views`, {
      headers: { Authorization: `Bearer ${reader.token}` },
    });
    expect((await views.json()).some((item: any) => item.name === viewName)).toBe(true);

    await loginViaUi(page, reader.username, PASSWORD);
    await navTo(page, "题目与标签");
    await page.getByPlaceholder("搜索编码/标题", { exact: true }).fill(title);
    await page.getByRole("button", { name: "搜索", exact: true }).click();
    await expect(page.getByRole("cell", { name: title })).toBeVisible();
    await expect(page.getByText("未评估（无训练数据）")).toBeVisible();
    await expect(page.getByRole("button", { name: viewName, exact: true })).toBeVisible();

    await navTo(page, "算法目录");
    await page.locator("select", { has: page.locator("option", { hasText: "选择知识点查看学习路线" }) }).selectOption(category.id);
    await expect(page.getByText(/目标：.*路线分类/)).toBeVisible();
    await expect(page.getByRole("cell", { name: "目标", exact: true })).toBeVisible();
  } finally {
    await ctx.dispose();
  }
});