import { expect, test } from "@playwright/test";
import { PASSWORD, apiContext, adminToken, becomeMember, createTerm, loginViaApi, presidentToken } from "./support/api";

test("AT-06 XCPC 队伍报名快照在调队后保持不变", async ({ request }) => {
  const ctx = await apiContext();
  const admin = await adminToken(ctx);
  const term = await createTerm(ctx);
  const captain = await becomeMember(ctx, { prefix: "e2e.snap.captain", roleCode: "CAPTAIN" });
  const second = await becomeMember(ctx, { prefix: "e2e.snap.m2" });
  const third = await becomeMember(ctx, { prefix: "e2e.snap.m3" });
  const captainToken = await loginViaApi(ctx, captain.username, PASSWORD);

  const created = await ctx.post("/api/v1/teams", {
    headers: { Authorization: `Bearer ${captainToken}` },
    data: { name: `e2e 快照队 ${Date.now()}`, seasonTermId: term.id, reason: "AT-06" },
  });
  expect(created.status(), await created.text()).toBe(200);
  const teamId = ((await created.json()) as { id: string }).id;
  for (const member of [second, third]) {
    const added = await ctx.post(`/api/v1/teams/${teamId}/members`, {
      headers: { Authorization: `Bearer ${captainToken}` },
      data: { personId: member.personId, reason: "入队" },
    });
    expect(added.status(), await added.text()).toBe(200);
  }
  await ctx.post(`/api/v1/teams/${teamId}/submit`, { headers: { Authorization: `Bearer ${captainToken}` } });
  const approved = await ctx.post(`/api/v1/teams/${teamId}/approve`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { decision: "APPROVE", comment: "同意" },
  });
  expect(approved.status()).toBe(200);

  const contest = await ctx.post("/api/v1/contests", {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: {
      seasonTermId: term.id,
      contestTypeCode: "XCPC_NETWORK",
      name: `e2e 网络预选 ${Date.now()}`,
      registrationMode: "TEAM",
      registrationOpenAt: new Date(Date.now() - 3600_000).toISOString(),
      registrationCloseAt: new Date(Date.now() + 7 * 24 * 3600_000).toISOString(),
      fieldsJson: "{}",
      eligibilityJson: "{}",
      reason: "AT-06",
    },
  });
  const contestId = ((await contest.json()) as { id: string }).id;
  await ctx.put(`/api/v1/contests/${contestId}`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { status: "OPEN", reason: "开赛" },
  });

  const registration = await ctx.post(`/api/v1/contests/${contestId}/registrations`, {
    headers: { Authorization: `Bearer ${captainToken}` },
    data: { teamId, formJson: "{}", reason: "报名" },
  });
  expect(registration.status(), await registration.text()).toBe(200);
  const registrationId = ((await registration.json()) as { id: string }).id;

  const snapshot = (await (await ctx.get(`/api/v1/registrations/${registrationId}/members`, {
    headers: { Authorization: `Bearer ${captainToken}` },
  })).json()) as { personId: string; personName: string; versionNo: number }[];
  expect(snapshot).toHaveLength(3);
  expect(snapshot.every((member) => member.versionNo === 1)).toBe(true);

  const extra = await becomeMember(ctx, { prefix: "e2e.snap.m4" });
  await ctx.post(`/api/v1/teams/${teamId}/members`, {
    headers: { Authorization: `Bearer ${captainToken}` },
    data: { personId: extra.personId, reason: "再调队" },
  });

  const after = (await (await ctx.get(`/api/v1/registrations/${registrationId}/members`, {
    headers: { Authorization: `Bearer ${captainToken}` },
  })).json()) as { personId: string; versionNo: number }[];
  expect(after).toHaveLength(3);
  expect(after.map((member) => member.personId)).not.toContain(extra.personId);
  void admin;
  void request;
});