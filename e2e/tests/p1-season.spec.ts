import { expect, test } from "@playwright/test";
import { adminToken, apiContext, becomeMember, createTerm, presidentToken } from "./support/api";

test.describe("P1-3 赛季：补正、名额与模拟赛提示", () => {
  test("rejected registration can be supplemented and keeps revision history [FR-25]", async () => {
    const ctx = await apiContext();
    try {
      const admin = await adminToken(ctx);
      const president = await presidentToken(ctx);
      const term = await createTerm(ctx);
      const applicant = await becomeMember(ctx, { prefix: "p1season", roleCode: "MEMBER" });

      const types = await ctx.get("/api/v1/contest-types", {
        headers: { Authorization: `Bearer ${president}` },
      });
      const typeBody = (await types.json()) as Array<{ id: string; code: string }>;
      const school = typeBody.find((item) => item.code === "SCHOOL") ?? typeBody[0];

      const created = await ctx.post("/api/v1/contests", {
        headers: { Authorization: `Bearer ${president}` },
        data: {
          seasonTermId: term.id,
          contestTypeCode: school.code,
          name: "赛季站 补正",
          registrationMode: "PERSON",
          registrationOpenAt: new Date(Date.now() - 3600_000).toISOString(),
          registrationCloseAt: new Date(Date.now() + 86400_000).toISOString(),
        },
      });
      expect(created.ok()).toBeTruthy();
      const contest = (await created.json()) as { id: string };
      const opened = await ctx.put(`/api/v1/contests/${contest.id}`, {
        headers: { Authorization: `Bearer ${president}` },
        data: { status: "OPEN" },
      });
      expect(opened.ok(), `开放报名失败 ${opened.status()} ${await opened.text()}`).toBeTruthy();

      const registered = await ctx.post(
        `/api/v1/contests/${contest.id}/registrations`,
        {
          headers: { Authorization: `Bearer ${applicant.token}` },
          data: { formJson: "{}" },
        },
      );
      expect(registered.ok(), `报名失败 ${registered.status()} ${await registered.text()}`).toBeTruthy();
      const registration = (await registered.json()) as { id: string };

      const reviewed = await ctx.post(
        `/api/v1/registrations/${registration.id}/review`,
        {
          headers: { Authorization: `Bearer ${president}` },
          data: { decision: "REJECT", comment: "缺少学号" },
        },
      );
      expect(reviewed.ok()).toBeTruthy();

      const noReason = await ctx.post(
        `/api/v1/registrations/${registration.id}/supplement`,
        { headers: { Authorization: `Bearer ${applicant.token}` }, data: { formJson: "{}" } },
      );
      expect(noReason.status()).toBe(400);

      const supplemented = await ctx.post(
        `/api/v1/registrations/${registration.id}/supplement`,
        {
          headers: { Authorization: `Bearer ${applicant.token}` },
          data: { formJson: '{"studentNo":"2026"}', note: "已补齐学号", reason: "补齐学号" },
        },
      );
      expect(supplemented.ok()).toBeTruthy();
      const body = (await supplemented.json()) as { status: string; versionNo: number };
      expect(body.status).toBe("SUBMITTED");
      expect(body.versionNo).toBe(2);

      const revisions = await ctx.get(
        `/api/v1/registrations/${registration.id}/revisions`,
        { headers: { Authorization: `Bearer ${applicant.token}` } },
      );
      const revisionBody = (await revisions.json()) as Array<{ reason: string; versionNo: number }>;
      expect(revisionBody.length).toBe(1);
      expect(revisionBody[0].reason).toBe("补齐学号");
      expect(revisionBody[0].versionNo).toBe(2);
      expect(admin).toBeTruthy();
    } finally {
      await ctx.dispose();
    }
  });

  test("station quota refuses more teams than allowed [FR-27]", async () => {
    const ctx = await apiContext();
    try {
      const president = await presidentToken(ctx);
      const term = await createTerm(ctx);

      const quota = await ctx.post("/api/v1/station-quotas", {
        headers: { Authorization: `Bearer ${president}` },
        data: { termId: term.id, station: "武汉站", quota: 1 },
      });
      expect(quota.ok()).toBeTruthy();

      const allocated = await ctx.post("/api/v1/station-quotas/allocate", {
        headers: { Authorization: `Bearer ${president}` },
        data: {
          termId: term.id,
          station: "武汉站",
          teamIds: ["00000000-0000-0000-0000-000000000001", "00000000-0000-0000-0000-000000000002"],
        },
      });
      expect(allocated.status()).toBe(409);
      const error = (await allocated.json()) as { code: string };
      expect(error.code).toBe("STATION_QUOTA_EXCEEDED");
    } finally {
      await ctx.dispose();
    }
  });
});