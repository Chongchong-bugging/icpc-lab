import { expect, test } from "@playwright/test";
import { ADMIN, apiContext, loginViaUi, navTo, presidentToken, PASSWORD } from "./support/api";

type Category = { id: string; code: string; name: string; stage: number; parentId?: string };

test("AT-13 三级算法目录、前置成环拒绝与每题恰一主算法", async ({ page }) => {
  const ctx = await apiContext();
  const president = await presidentToken(ctx);
  const stamp = Date.now();

  await loginViaUi(page, await usernameOfPresident(ctx), PASSWORD);

  await navTo(page, "算法目录");

  const listCategories = async () =>
    (await (await ctx.get("/api/v1/algorithm-categories", { headers: { Authorization: `Bearer ${president}` } })).json()) as Category[];

  const createCategory = async (code: string, name: string, parentId?: string) => {
    await page.getByPlaceholder("编码（如 DP-GRAPH）").fill(code);
    await page.getByPlaceholder("名称").fill(name);
    if (parentId) {
      await page.locator("select").first().selectOption(parentId);
    }
    await page.getByRole("button", { name: "新增", exact: true }).click();
    await expect(page.getByText("分类已创建（目录最多三级）。")).toBeVisible();
    const latest = (await listCategories()).find((item) => item.code === code);
    expect(latest, `分类 ${code} 未出现在列表`).toBeTruthy();
    return latest!;
  };

  const graph = await createCategory(`E2EGRAPH${stamp}`, `e2e 图论 ${stamp}`);
  const shortest = await createCategory(`E2ESHORTEST${stamp}`, `e2e 最短路 ${stamp}`, graph.id);
  const dijkstra = await createCategory(`E2EDIJKSTRA${stamp}`, `e2e Dijkstra ${stamp}`, shortest.id);
  expect(graph.stage).toBe(1);
  expect(shortest.parentId).toBe(graph.id);
  expect(dijkstra.stage).toBe(3);

  // 第四级被拒绝（DOM-18）
  const fourth = await ctx.post("/api/v1/algorithm-categories", {
    headers: { Authorization: `Bearer ${president}` },
    data: { code: `E2ETOODEEP${stamp}`, name: `e2e 四级 ${stamp}`, parentId: dijkstra.id },
  });
  expect(fourth.status()).toBe(400);
  expect(((await fourth.json()) as { code: string }).code).toBe("CATEGORY_DEPTH_EXCEEDED");

  // 前置关系：最短路 → 图论 合法；图论 → 最短路 成环被拒绝（BR-21）
  const ok = await ctx.post(`/api/v1/algorithm-categories/${shortest.id}/relations`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { prerequisiteId: graph.id },
  });
  expect(ok.status(), await ok.text()).toBe(200);
  const cycle = await ctx.post(`/api/v1/algorithm-categories/${graph.id}/relations`, {
    headers: { Authorization: `Bearer ${president}` },
    data: { prerequisiteId: shortest.id },
  });
  expect(cycle.status()).toBe(409);
  expect(((await cycle.json()) as { code: string }).code).toBe("CATEGORY_RELATION_CYCLE");

  // 题目：恰一主算法（DOM-19）
  await navTo(page, "题目与标签");
  await page.getByPlaceholder("编码（唯一）").fill(`E2EP${stamp}`);
  await page.getByPlaceholder("标题", { exact: true }).fill(`e2e 单源最短路 ${stamp}`);
  await page.getByRole("article").filter({ hasText: "新增题目（草稿 → 提交 → 独立审核）" }).getByPlaceholder("来源（如 Codeforces）").fill("e2e");
  const primarySelect = page.locator("select", { has: page.locator("option", { hasText: "主算法（必填，唯一）" }) });
  await primarySelect.selectOption(dijkstra.id);
  await page.getByRole("button", { name: "录入题目" }).click();
  await expect(page.getByText("题目已创建（草稿，待独立审核）。")).toBeVisible();
  await expect(page.getByRole("cell", { name: `e2e 单源最短路 ${stamp}` })).toBeVisible();

  const noPrimary = await ctx.post("/api/v1/problems", {
    headers: { Authorization: `Bearer ${president}` },
    data: {
      code: `E2ENOPRIMARY${stamp}`,
      title: `e2e 无主算法 ${stamp}`,
      algorithms: [{ categoryId: dijkstra.id, primary: false }],
      reason: "负向校验",
    },
  });
  expect(noPrimary.status()).toBe(400);
  expect(((await noPrimary.json()) as { code: string }).code).toBe("PRIMARY_ALGORITHM_REQUIRED");
});

test("AT-12 备份生成与恢复前校验（NFR-06）", async ({ page }) => {
  await loginViaUi(page, ADMIN.username, ADMIN.password);
  await navTo(page, "系统管理");
  await page.getByRole("button", { name: "备份" }).click();
  await page.getByRole("button", { name: "新建备份" }).click();
  await expect(page.getByText("备份已生成（JSON 快照 + SHA-256）。")).toBeVisible();
  await page.getByRole("button", { name: "校验" }).first().click();
  await expect(page.getByRole("heading", { name: /校验通过/ })).toBeVisible();
  await expect(page.getByText(/附件 sha256 与记录一致/)).toBeVisible();
});

async function usernameOfPresident(ctx: Awaited<ReturnType<typeof apiContext>>): Promise<string> {
  const token = await presidentToken(ctx);
  const me = (await (await ctx.get("/api/v1/auth/me", { headers: { Authorization: `Bearer ${token}` } })).json()) as {
    username: string;
  };
  return me.username;
}