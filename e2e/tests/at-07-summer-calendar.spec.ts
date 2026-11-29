import { expect, test } from "@playwright/test";
import { apiContext, becomeMember, createTerm, presidentToken } from "./support/api";

function nextMonday(): Date {
  const date = new Date();
  date.setUTCHours(0, 0, 0, 0);
  const shift = (8 - date.getUTCDay()) % 7 || 7;
  date.setUTCDate(date.getUTCDate() + shift);
  return date;
}

test("AT-07 暑训日历模板（周一至周六训练、周日休息）与暑训报名窗口", async () => {
  const ctx = await apiContext();
  const term = await createTerm(ctx);
  const member = await becomeMember(ctx, { prefix: "e2e.summer.member" });

  const start = nextMonday();
  const end = new Date(start);
  end.setUTCDate(end.getUTCDate() + 13);
  const iso = (date: Date) => date.toISOString().slice(0, 10);

  const calendar = await ctx.post("/api/v1/summer-calendars", {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { termId: term.id, startDate: iso(start), endDate: iso(end), note: "AT-07 e2e" },
  });
  expect(calendar.status(), await calendar.text()).toBe(200);
  const calendarId = ((await calendar.json()) as { id: string }).id;

  const days = (await (await ctx.get(`/api/v1/summer-calendars/${calendarId}/days`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
  })).json()) as { dayDate: string; kind: string; afternoonKind?: string }[];
  expect(days).toHaveLength(14);
  expect(days.filter((day) => day.kind === "REST")).toHaveLength(2);
  expect(days.filter((day) => day.afternoonKind === "ACTIVITY")).toHaveLength(2);

  const contest = await ctx.post("/api/v1/contests", {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: {
      seasonTermId: term.id,
      contestTypeCode: "SCHOOL",
      name: `e2e 暑训报名 ${Date.now()}`,
      registrationMode: "PERSON",
      batch: "SUMMER",
      registrationOpenAt: new Date(Date.now() - 3600_000).toISOString(),
      registrationCloseAt: new Date(Date.now() + 7 * 24 * 3600_000).toISOString(),
      fieldsJson: "{}",
      eligibilityJson: "{}",
      reason: "AT-07",
    },
  });
  const contestId = ((await contest.json()) as { id: string }).id;
  const opened = await ctx.put(`/api/v1/contests/${contestId}`, {
    headers: { Authorization: `Bearer ${await presidentToken(ctx)}` },
    data: { status: "OPEN", reason: "开放报名" },
  });
  expect(opened.status()).toBe(200);

  const registration = await ctx.post(`/api/v1/contests/${contestId}/registrations`, {
    headers: { Authorization: `Bearer ${member.token}` },
    data: { formJson: "{}", reason: "暑训报名" },
  });
  expect(registration.status(), await registration.text()).toBe(200);
});