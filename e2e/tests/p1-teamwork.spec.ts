import { expect, test, type APIRequestContext } from "@playwright/test";
import {
  apiContext,
  becomeMember,
  createAccount,
  createTerm,
  loginViaApi,
  presidentAccount,
  suffix,
} from "./support/api";

/**
 * P1-4：FR-08 题单按对象分配并保留发布版本；FR-20 团队分工与能力报告；FR-22 模拟赛阵容/检查清单/复盘。
 */
test.describe("P1-4 题单与团队协作", () => {
  test("problem sets are published as versions and visible to the assigned team (FR-08)", async () => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx);
    const captain = await becomeMember(ctx, { prefix: "setcap", roleCode: "CAPTAIN" });
    const teammate = await becomeMember(ctx, { prefix: "setmate", roleCode: "MEMBER" });
    const teammate2 = await becomeMember(ctx, { prefix: "setmate2", roleCode: "MEMBER" });

    const team = await createTeam(ctx, captain.token, captain.personId, term.id, [teammate.personId, teammate2.personId]);
    const category = await firstCategory(ctx, president.token);
    const problem = await createProblem(ctx, president.token, category, "题单题 " + suffix("p"));

    const created = await ctx.post("/api/v1/problem-sets", {
      data: {
        termId: term.id,
        name: "暑假基础题单 " + suffix("s"),
        description: "按分类训练",
        problemIds: [problem.id],
      },
      headers: bearer(president.token),
    });
    expect(created.status()).toBe(200);
    const set = await created.json();
    expect(set.status).toBe("DRAFT");

    const published = await ctx.post(`/api/v1/problem-sets/${set.id}/publish`, {
      data: { reason: "首次发布" },
      headers: bearer(president.token),
    });
    expect(published.status()).toBe(200);
    expect((await published.json()).status).toBe("PUBLISHED");

    const assign = await ctx.post(`/api/v1/problem-sets/${set.id}/assignments`, {
      data: { targetType: "TEAM", targetId: team.id, note: "队伍训练" },
      headers: bearer(president.token),
    });
    expect(assign.status()).toBe(200);

    const mine = await ctx.get("/api/v1/problem-sets/mine", { headers: bearer(teammate.token) });
    expect(mine.status()).toBe(200);
    const mineBody = await mine.json();
    expect(mineBody.map((row: { id: string }) => row.id)).toContain(set.id);

    const versions = await ctx.get(`/api/v1/problem-sets/${set.id}/versions`, {
      headers: bearer(president.token),
    });
    expect(versions.status()).toBe(200);
    expect((await versions.json())[0].versionNo).toBe(1);

    const update = await ctx.put(`/api/v1/problem-sets/${set.id}`, {
      data: { name: set.name, description: "改", problemIds: [problem.id] },
      headers: bearer(president.token),
    });
    expect(update.status()).toBe(409);
    expect((await update.json()).code).toBe("PROBLEM_SET_PUBLISHED");
    await ctx.dispose();
  });

  test("team division drives report and mock session keeps roster/checklist warnings (FR-20/FR-22)", async () => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx);
    const captain = await becomeMember(ctx, { prefix: "twcap", roleCode: "CAPTAIN" });
    const mate = await becomeMember(ctx, { prefix: "twmate", roleCode: "MEMBER" });
    const mate2 = await becomeMember(ctx, { prefix: "twmate2", roleCode: "MEMBER" });
    const team = await createTeam(ctx, captain.token, captain.personId, term.id, [mate.personId, mate2.personId]);
    const categories = await ctx.get("/api/v1/algorithm-categories?includeInactive=false", {
      headers: bearer(president.token),
    });
    const all = (await categories.json()) as { id: string }[];
    const roots = all.slice(0, 2).map((row) => row.id);
    console.log("ROOTS", JSON.stringify(roots), JSON.stringify(all.slice(0, 2)));
    expect(roots.length).toBe(2);

    const division = await ctx.post(`/api/v1/teams/${team.id}/divisions`, {
      data: { personId: mate.personId, categoryIds: roots, note: "负责图论与 DP" },
      headers: bearer(captain.token),
    });
    expect(division.status()).toBe(200);
    expect((await division.json()).length).toBe(2);

    const report = await ctx.get(`/api/v1/teams/${team.id}/report`, { headers: bearer(captain.token) });
    expect(report.status()).toBe(200);
    const reportBody = await report.json();
    expect(reportBody.memberCount).toBe(3);
    expect(reportBody.divisionComplete).toBe(false);
    expect(reportBody.warnings.length).toBeGreaterThan(0);

    const mock = await ctx.post("/api/v1/team-mock-sessions", {
      data: {
        termId: term.id,
        teamId: team.id,
        name: "周末模拟赛 " + suffix("m"),
        heldAt: new Date().toISOString(),
        completed: true,
        fullMatch: false,
        formationNote: "两人参赛",
        formation: [captain.personId, mate.personId, mate2.personId],
        checklist: { rules: true, roster: true, environment: false },
        meetingNote: "赛前会议",
        analysisNote: null,
        reviewNote: null,
      },
      headers: bearer(president.token),
    });
    expect(mock.status()).toBe(200);
    const mockBody = await mock.json();
    expect(mockBody.formationSize).toBe(3);
    expect(mockBody.warnings.length).toBe(2);

    const list = await ctx.get(`/api/v1/team-mock-sessions?teamId=${team.id}`, {
      headers: bearer(president.token),
    });
    expect(list.status()).toBe(200);
    expect((await list.json()).length).toBe(1);

    const notes = await ctx.put(`/api/v1/team-mock-sessions/${mockBody.id}/notes`, {
      data: { meetingNote: "赛前会议", analysisNote: "赛后分析", reviewNote: "复盘结论" },
      headers: bearer(president.token),
    });
    expect(notes.status()).toBe(200);
    expect((await notes.json()).analysisNote).toBe("赛后分析");

    const memberWrite = await ctx.post("/api/v1/team-mock-sessions", {
      data: { termId: term.id, teamId: team.id, name: "x", heldAt: new Date().toISOString() },
      headers: bearer(mate.token),
    });
    expect(memberWrite.status()).toBe(403);
    await ctx.dispose();
  });
});

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

async function createTeam(
  ctx: APIRequestContext,
  captainToken: string,
  captainPersonId: string,
  termId: string,
  memberPersonIds: string[],
) {
  const created = await ctx.post("/api/v1/teams", {
    data: {
      name: "协作队 " + suffix("t"),
      code: "T" + suffix("c"),
      seasonTermId: termId,
      captainPersonId,
    },
    headers: bearer(captainToken),
  });
  expect(created.status()).toBe(200);
  const team = await created.json();
  for (const personId of memberPersonIds) {
    const added = await ctx.post(`/api/v1/teams/${team.id}/members`, {
      data: { personId },
      headers: bearer(captainToken),
    });
    expect(added.status()).toBe(200);
  }
  const submitted = await ctx.post(`/api/v1/teams/${team.id}/submit`, {
    data: {},
    headers: bearer(captainToken),
  });
  expect(submitted.status()).toBe(200);
  const president = await presidentAccount(ctx);
  const approved = await ctx.post(`/api/v1/teams/${team.id}/approve`, {
    data: { decision: "APPROVE", comment: "名单确认" },
    headers: bearer(president.token),
  });
  expect(approved.status()).toBe(200);
  return team as { id: string; name: string };
}

async function firstCategory(ctx: APIRequestContext, token: string) {
  const response = await ctx.get("/api/v1/algorithm-categories?includeInactive=false", {
    headers: bearer(token),
  });
  expect(response.status()).toBe(200);
  const rows = (await response.json()) as { id: string; parentId: string | null }[];
  const leaf = rows.filter((row) => row.parentId !== null);
  expect(leaf.length).toBeGreaterThan(0);
  return leaf[0].id;
}

async function createProblem(ctx: APIRequestContext, token: string, categoryId: string, title: string) {
  const response = await ctx.post("/api/v1/problems", {
    data: {
      title,
      source: "E2E",
      difficulty: "EASY",
      algorithms: [{ categoryId, primary: true }],
      tagIds: [],
    },
    headers: bearer(token),
  });
  expect(response.status()).toBe(200);
  return (await response.json()) as { id: string };
}

void loginViaApi;
void createAccount;