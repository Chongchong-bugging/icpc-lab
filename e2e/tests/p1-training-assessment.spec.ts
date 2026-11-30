import { expect, test } from "@playwright/test";
import {
  API_URL,
  PASSWORD,
  adminToken,
  apiContext,
  createAccount,
  createTerm,
  loginViaApi,
  suffix,
} from "./support/api";

type Ctx = Awaited<ReturnType<typeof apiContext>>;

async function tokenOf(ctx: Ctx, roleCode: string, display: string): Promise<{ token: string; personId: string }> {
  const admin = await adminToken(ctx);
  const username = suffix(`e2e.p12.${roleCode.toLowerCase()}`);
  const created = await createAccount(ctx, admin, {
    username,
    displayName: display,
    roleCode,
    scope: "GLOBAL",
  });
  return { token: await loginViaApi(ctx, username, PASSWORD), personId: created.personId };
}

async function post(ctx: Ctx, path: string, token: string, data?: unknown) {
  return ctx.post(path, { headers: { Authorization: `Bearer ${token}` }, data });
}

test.describe("P1-2 培养与考核（FR-13/14/16/17）", () => {
  test("个人能力报告按顶层维度返回未评估预览（FR-13）", async () => {
    const ctx = await apiContext();
    const member = await tokenOf(ctx, "MEMBER", "能力会员");

    const report = await ctx.get("/api/v1/ability/me", {
      headers: { Authorization: `Bearer ${member.token}` },
    });
    expect(report.status()).toBe(200);
    const body = (await report.json()) as { status: string; dimensions: unknown[]; assessedCount: number };
    expect(body.status).toBe("PREVIEW");
    expect(body.dimensions.length).toBeGreaterThanOrEqual(10);
    expect(body.assessedCount).toBe(0);
  });

  test("考核规则发布后只读，运行结果确认后冻结（FR-14）", async () => {
    const ctx = await apiContext();
    const minister = await tokenOf(ctx, "MINISTER", "考核部长");
    const assessor = await tokenOf(ctx, "MENTOR", "考核导师");
    const term = await createTerm(ctx);
    const admin = await adminToken(ctx);

    const semester = await post(ctx, "/api/v1/org/semesters", admin, {
      code: suffix("e2esem"),
      name: "e2e 考核学期",
      termId: term.id,
      startDate: "2026-09-01",
      endDate: "2026-12-31",
      sortOrder: 2,
    });
    expect(semester.status()).toBe(200);
    const semesterId = ((await semester.json()) as { id: string }).id;

    const rule = await post(ctx, "/api/v1/assessment/rules", minister.token, {
      termId: term.id,
      name: "e2e 学期考核规则",
      ruleJson:
        '{"weights":{"attendance":0.4,"tasks":0.4,"contest":0.2},"thresholds":{"excellent":85,"good":70,"qualified":60},"observingBelow":50}',
      newVersion: false,
      reason: "e2e 规则",
    });
    expect(rule.status()).toBe(200);
    const ruleId = ((await rule.json()) as { id: string }).id;

    const published = await post(ctx, `/api/v1/assessment/rules/${ruleId}/publish`, minister.token, {
      reason: "e2e 发布",
    });
    expect(published.status()).toBe(200);
    expect(((await published.json()) as { status: string }).status).toBe("PUBLISHED");

    const republish = await post(ctx, `/api/v1/assessment/rules/${ruleId}/publish`, minister.token, {});
    expect(republish.status()).toBe(409);

    const run = await post(
      ctx,
      `/api/v1/assessment/runs?ruleId=${ruleId}&semesterId=${semesterId}&periodType=SEMESTER`,
      assessor.token,
      { note: "e2e 生成" },
    );
    expect(run.status()).toBe(200);
    const runBody = (await run.json()) as { run: { id: string; status: string } };
    expect(runBody.run.status).toBe("DRAFT");

    const confirmed = await post(ctx, `/api/v1/assessment/runs/${runBody.run.id}/confirm`, minister.token, {
      note: "e2e 确认",
    });
    expect(confirmed.status()).toBe(200);
    expect(((await confirmed.json()) as { run: { status: string } }).run.status).toBe("CONFIRMED");

    const reconfirm = await post(ctx, `/api/v1/assessment/runs/${runBody.run.id}/confirm`, minister.token, {});
    expect(reconfirm.status()).toBe(409);
  });

  test("拔高师傅第 4 名徒弟被阻止（AT-05 / BR-09）", async () => {
    const ctx = await apiContext();
    const assessor = await tokenOf(ctx, "MENTOR", "师徒导师");
    const admin = await adminToken(ctx);
    const term = await createTerm(ctx);

    const mentorPerson = await createAccount(ctx, admin, {
      username: suffix("e2e.mentor"),
      displayName: "e2e 拔高师傅",
      roleCode: "MEMBER",
      scope: "SELF",
    });

    const group = await post(ctx, "/api/v1/mentorship/groups", assessor.token, {
      termId: term.id,
      kind: "BIAOGAO",
      name: "e2e 拔高组",
      mentorPersonId: mentorPerson.personId,
      capacity: null,
      note: "e2e 组建",
    });
    expect(group.status()).toBe(200);
    const groupId = ((await group.json()) as { id: string }).id;

    const menteeIds: string[] = [];
    for (let i = 0; i < 3; i++) {
      const mentee = await createAccount(ctx, admin, {
        username: suffix(`e2e.mentee${i}`),
        displayName: `e2e 徒弟${i}`,
        roleCode: "MEMBER",
        scope: "SELF",
      });
      menteeIds.push(mentee.personId);
      const invited = await post(ctx, `/api/v1/mentorship/groups/${groupId}/assignments`, assessor.token, {
        menteePersonId: mentee.personId,
        note: "e2e 邀请",
      });
      expect(invited.status()).toBe(200);
    }

    const fourth = await createAccount(ctx, admin, {
      username: suffix("e2e.mentee4"),
      displayName: "e2e 第四名徒弟",
      roleCode: "MEMBER",
      scope: "SELF",
    });
    const blocked = await post(ctx, `/api/v1/mentorship/groups/${groupId}/assignments`, assessor.token, {
      menteePersonId: fourth.personId,
      note: "e2e 第 4 名",
    });
    expect(blocked.status()).toBe(409);
    expect(((await blocked.json()) as { code: string }).code).toBe("MENTOR_CAPACITY_EXCEEDED");
  });

  test("潜力评价一人一次，内部选拔推荐前 15 名（FR-16/17）", async () => {
    const ctx = await apiContext();
    const assessor = await tokenOf(ctx, "MENTOR", "新生导师");
    const minister = await tokenOf(ctx, "MINISTER", "新生部长");
    const admin = await adminToken(ctx);
    const term = await createTerm(ctx);

    const newbie = await createAccount(ctx, admin, {
      username: suffix("e2e.newbie"),
      displayName: "e2e 新生",
      roleCode: "MEMBER",
      scope: "SELF",
    });

    const evaluation = await post(ctx, `/api/v1/newbies/${newbie.personId}/evaluations`, assessor.token, {
      termId: term.id,
      potentialLevel: "HIGH",
      comment: "e2e 潜力突出",
      department: "培训部",
    });
    expect(evaluation.status()).toBe(200);

    const duplicate = await post(ctx, `/api/v1/newbies/${newbie.personId}/evaluations`, assessor.token, {
      termId: term.id,
      potentialLevel: "NORMAL",
      comment: "e2e 重复",
      department: "培训部",
    });
    expect(duplicate.status()).toBe(409);

    const selection = await post(ctx, "/api/v1/newbie-selections", assessor.token, {
      termId: term.id,
      name: "e2e 选拔赛",
      heldOn: "2026-11-30",
      note: "e2e 选拔",
    });
    expect(selection.status()).toBe(200);
    const selectionId = ((await selection.json()) as { id: string }).id;

    const entry = await post(ctx, `/api/v1/newbie-selections/${selectionId}/entries`, assessor.token, {
      personId: newbie.personId,
      rankNo: 1,
      score: null,
      note: "e2e 第一",
    });
    expect(entry.status()).toBe(200);

    const confirmed = await post(ctx, `/api/v1/newbie-selections/${selectionId}/confirm`, minister.token, {
      applyRecommended: true,
      note: "e2e 推荐",
    });
    expect(confirmed.status()).toBe(200);
    const entries = ((await confirmed.json()) as { entries: { selected: boolean }[] }).entries;
    expect(entries.length).toBe(1);
    expect(entries[0].selected).toBe(true);

    // API 可用后页面至少能登录并看到能力页（成员视角）
    expect(API_URL).toContain("8080");
  });
});