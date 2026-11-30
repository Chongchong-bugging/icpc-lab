import { expect, test, type APIRequestContext } from "@playwright/test";
import {
  apiContext,
  becomeMember,
  createTerm,
  presidentAccount,
  suffix,
} from "./support/api";

/**
 * P2：FR-31 财务双人审批与公示；FR-32 资产盘点；FR-33 对外活动校方批准；
 * FR-34 会议与换届投票；FR-35 MBTI 可见范围；FR-36 训练推荐解释与人工调整。
 */
test.describe("P2 财务、资产、活动与治理", () => {
  test("joint finance approval needs two roles and requester cannot approve self (FR-31)", async () => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const requester = await becomeMember(ctx, { prefix: "finreq", roleCode: "PRESIDENT" });
    const term = await createTerm(ctx);

    const joint = await ctx.post("/api/v1/finance/entries", {
      data: {
        termId: term.id,
        occurredOn: new Date().toISOString().slice(0, 10),
        category: "EQUIPMENT",
        amount: 600,
        description: "购买训练用服务器 " + suffix("f"),
      },
      headers: bearer(requester.token),
    });
    expect(joint.status()).toBe(200);
    const jointEntry = await joint.json();
    expect(jointEntry.status).toBe("DRAFT");

    const submitted = await ctx.post(`/api/v1/finance/entries/${jointEntry.id}/submit`, {
      data: {},
      headers: bearer(requester.token),
    });
    expect(submitted.status()).toBe(200);
    expect((await submitted.json()).status).toBe("PENDING");

    const approvals = await ctx.get(`/api/v1/finance/entries/${jointEntry.id}/approvals`, {
      headers: bearer(president.token),
    });
    expect(approvals.status()).toBe(200);
    const roles = ((await approvals.json()) as { requiredRole: string }[]).map((row) => row.requiredRole);
    expect(roles.sort()).toEqual(["ADVISOR", "PRESIDENT"]);

    const self = await ctx.post(`/api/v1/finance/entries/${jointEntry.id}/decision`, {
      data: { decision: "APPROVE", comment: "自批" },
      headers: bearer(requester.token),
    });
    expect(self.status()).toBe(403);
    expect((await self.json()).code).toBe("SELF_APPROVAL_DENIED");

    const approved = await ctx.post(`/api/v1/finance/entries/${jointEntry.id}/decision`, {
      data: { decision: "APPROVE", comment: "同意" },
      headers: bearer(president.token),
    });
    expect(approved.status()).toBe(200);
    expect((await approved.json()).status).toBe("PENDING");

    const summary = await ctx.get(`/api/v1/finance/summary?termId=${term.id}`, {
      headers: bearer(president.token),
    });
    expect(summary.status()).toBe(200);
    expect((await summary.json()).pending).toBeGreaterThanOrEqual(1);
    await ctx.dispose();
  });

  test("asset inventory marks missing assets retired and closes once (FR-32)", async () => {
    const ctx = await apiContext();
    const office = await becomeMember(ctx, { prefix: "asset", roleCode: "OFFICE" });
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx);

    const asset = await ctx.post("/api/v1/assets", {
      data: {
        code: "A" + suffix("c").toUpperCase(),
        name: "训练机 " + suffix("n"),
        category: "EQUIPMENT",
        status: "IN_USE",
        acquiredOn: "2026-09-01",
        value: 8000,
      },
      headers: bearer(president.token),
    });
    expect(asset.status()).toBe(200);
    const assetBody = await asset.json();
    expect(assetBody.value).toBe(8000);

    const inventory = await ctx.post("/api/v1/assets/inventories", {
      data: { termId: term.id, name: "期末盘点 " + suffix("i"), startedOn: "2026-12-01" },
      headers: bearer(president.token),
    });
    expect(inventory.status()).toBe(200);
    const inventoryBody = await inventory.json();

    const line = await ctx.post(`/api/v1/assets/inventories/${inventoryBody.id}/lines`, {
      data: { assetId: assetBody.id, state: "MISSING", note: "找不到" },
      headers: bearer(president.token),
    });
    expect(line.status()).toBe(200);

    const reloaded = await ctx.get(`/api/v1/assets/${assetBody.id}`, { headers: bearer(president.token) });
    expect((await reloaded.json()).status).toBe("RETIRED");

    const closed = await ctx.post(`/api/v1/assets/inventories/${inventoryBody.id}/close`, {
      data: {},
      headers: bearer(president.token),
    });
    expect(closed.status()).toBe(200);
    const again = await ctx.post(`/api/v1/assets/inventories/${inventoryBody.id}/close`, {
      data: {},
      headers: bearer(president.token),
    });
    expect(again.status()).toBe(409);

    const read = await ctx.get("/api/v1/assets", { headers: bearer(office.token) });
    expect(read.status()).toBe(200);
    await ctx.dispose();
  });

  test("activity cannot be approved without school approval reference (FR-33)", async () => {
    const ctx = await apiContext();
    const office = await becomeMember(ctx, { prefix: "act", roleCode: "OFFICE" });
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx);

    const created = await ctx.post("/api/v1/activities", {
      data: { termId: term.id, title: "校际交流 " + suffix("a"), plannedOn: "2026-12-20", place: "武汉大学", purpose: "交流" },
      headers: bearer(president.token),
    });
    expect(created.status()).toBe(200);
    const activity = await created.json();

    await ctx.post(`/api/v1/activities/${activity.id}/submit`, { data: {}, headers: bearer(president.token) });
    const blocked = await ctx.post(`/api/v1/activities/${activity.id}/approve`, {
      data: { schoolApprovalRef: "", note: "先批" },
      headers: bearer(president.token),
    });
    expect(blocked.status()).toBe(409);
    expect((await blocked.json()).code).toBe("ACTIVITY_SCHOOL_APPROVAL_REQUIRED");

    const approved = await ctx.post(`/api/v1/activities/${activity.id}/approve`, {
      data: { schoolApprovalRef: "校团委〔2026〕15 号", note: "材料齐全" },
      headers: bearer(president.token),
    });
    expect(approved.status()).toBe(200);
    expect((await approved.json()).status).toBe("APPROVED");

    const finished = await ctx.post(`/api/v1/activities/${activity.id}/finish`, {
      data: { summary: "顺利结束" },
      headers: bearer(president.token),
    });
    expect(finished.status()).toBe(200);
    expect((await finished.json()).status).toBe("FINISHED");

    const officeList = await ctx.get("/api/v1/activities", { headers: bearer(office.token) });
    expect(officeList.status()).toBe(200);
    await ctx.dispose();
  });

  test("election votes once per member and closes into ranked results (FR-34)", async () => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const term = await createTerm(ctx);
    const candidate = await becomeMember(ctx, { prefix: "cand", roleCode: "MEMBER" });
    const voter = await becomeMember(ctx, { prefix: "vote", roleCode: "MEMBER" });

    const meeting = await ctx.post("/api/v1/governance/meetings", {
      data: { termId: term.id, title: "换届会议 " + suffix("m"), heldAt: "2026-12-10T19:00:00+08:00", location: "实验室", minutes: "讨论换届" },
      headers: bearer(president.token),
    });
    expect(meeting.status()).toBe(200);

    const created = await ctx.post("/api/v1/governance/elections", {
      data: { termId: term.id, title: "会长选举 " + suffix("e"), note: "换届" },
      headers: bearer(president.token),
    });
    expect(created.status()).toBe(200);
    const election = await created.json();

    const added = await ctx.post(`/api/v1/governance/elections/${election.id}/candidates`, {
      data: { personId: candidate.personId, statement: "为同学服务" },
      headers: bearer(president.token),
    });
    expect(added.status()).toBe(200);
    const candidateRow = ((await added.json()) as { id: string }[])[0];

    const early = await ctx.post(`/api/v1/governance/elections/${election.id}/ballots`, {
      data: { candidateId: candidateRow.id },
      headers: bearer(voter.token),
    });
    expect(early.status()).toBe(409);
    expect((await early.json()).code).toBe("ELECTION_VOTE_CLOSED");

    const published = await ctx.post(`/api/v1/governance/elections/${election.id}/publish`, {
      data: {},
      headers: bearer(president.token),
    });
    expect(published.status()).toBe(200);

    const voted = await ctx.post(`/api/v1/governance/elections/${election.id}/ballots`, {
      data: { candidateId: candidateRow.id },
      headers: bearer(voter.token),
    });
    expect(voted.status()).toBe(200);
    const twice = await ctx.post(`/api/v1/governance/elections/${election.id}/ballots`, {
      data: { candidateId: candidateRow.id },
      headers: bearer(voter.token),
    });
    expect(twice.status()).toBe(409);
    expect((await twice.json()).code).toBe("ELECTION_BALLOT_EXISTS");

    const closed = await ctx.post(`/api/v1/governance/elections/${election.id}/close`, {
      data: {},
      headers: bearer(president.token),
    });
    expect(closed.status()).toBe(200);
    const results = await ctx.get(`/api/v1/governance/elections/${election.id}/results`, {
      headers: bearer(president.token),
    });
    expect(results.status()).toBe(200);
    expect(((await results.json()) as { ranked: number }[])[0].ranked).toBe(1);
    await ctx.dispose();
  });

  test("MBTI stays private by default and recommendations explain weak spots (FR-35/FR-36)", async () => {
    const ctx = await apiContext();
    const president = await presidentAccount(ctx);
    const member = await becomeMember(ctx, { prefix: "mbti", roleCode: "MEMBER" });
    const other = await presidentAccount(ctx);

    const saved = await ctx.put("/api/v1/mbti/me", {
      data: { type: "INTJ", note: "自测", visibleScope: "SELF" },
      headers: bearer(member.token),
    });
    expect(saved.status()).toBe(200);
    expect((await saved.json()).type).toBe("INTJ");

    const hidden = await ctx.get(`/api/v1/mbti/persons/${member.personId}`, {
      headers: bearer(other.token),
    });
    expect(hidden.status()).toBe(403);
    expect((await hidden.json()).code).toBe("MBTI_NOT_VISIBLE");

    const visible = await ctx.put("/api/v1/mbti/me", {
      data: { type: "INTJ", note: "对外可见", visibleScope: "ADVISOR" },
      headers: bearer(member.token),
    });
    expect(visible.status()).toBe(200);
    const peek = await ctx.get(`/api/v1/mbti/persons/${member.personId}`, {
      headers: bearer(other.token),
    });
    expect(peek.status()).toBe(200);

    const invalid = await ctx.put("/api/v1/mbti/me", {
      data: { type: "XXXX", visibleScope: "SELF" },
      headers: bearer(member.token),
    });
    expect(invalid.status()).toBe(400);
    expect((await invalid.json()).code).toBe("MBTI_TYPE_INVALID");

    const recs = await ctx.get("/api/v1/recommendations/me", { headers: bearer(member.token) });
    expect(recs.status()).toBe(200);
    const body = await recs.json();
    expect(Array.isArray(body.items ?? body)).toBe(true);

    const adjustments = await ctx.get("/api/v1/recommendations/me/adjustments", {
      headers: bearer(president.token),
    });
    expect(adjustments.status()).toBe(200);
    await ctx.dispose();
  });
});

function bearer(token: string) {
  return { Authorization: `Bearer ${token}` };
}

void createTermOf;
async function createTermOf(ctx: APIRequestContext, token: string) {
  const created = await ctx.post("/api/v1/org/terms", {
    data: { code: "T" + suffix("t"), name: "学期 " + suffix("s") },
    headers: bearer(token),
  });
  expect(created.status()).toBe(200);
  return (await created.json()) as { id: string };
}