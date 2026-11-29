import type { NavItem } from "../components/Shell";

const ENDPOINTS: Partial<Record<NavItem["key"], string[]>> = {
  applications: [
    "GET /api/v1/membership-applications（我的申请）",
    "POST /api/v1/membership-applications（提交）",
    "POST /api/v1/membership-applications/{id}/submit（退回后重提）",
    "GET /api/v1/membership-applications/{id}/history（审核轨迹）",
  ],
  approvals: ["GET /api/v1/approvals/todo", "POST /api/v1/approvals/{id}/decide"],
  notifications: ["GET /api/v1/notifications/mine", "POST /api/v1/notifications/{id}/read"],
  teams: ["GET /api/v1/teams", "POST /api/v1/teams", "POST /api/v1/teams/{id}/submit", "GET /api/v1/teams/{id}/members"],
  tasks: ["GET /api/v1/tasks", "POST /api/v1/tasks/{id}/complete", "GET /api/v1/tasks/{id}/completion-rate"],
  attendance: ["POST /api/v1/attendance/sessions/{id}/records（本人签到）", "GET /api/v1/attendance/summary"],
  contests: [
    "GET /api/v1/contest-types",
    "GET /api/v1/contests",
    "POST /api/v1/contests/{id}/registrations",
    "POST /api/v1/registrations/{id}/review",
    "POST /api/v1/contests/{id}/results",
    "GET /api/v1/contest-seasons/{termId}",
  ],
  newbie: [
    "GET /api/v1/newbie-plans",
    "POST /api/v1/newbie-plans/{id}/sessions",
    "POST /api/v1/newbie-sessions/{id}/attendance/self",
    "POST /api/v1/newbie-sessions/{id}/feedback",
    "GET /api/v1/newbie-plans/{id}/stats",
  ],
  exports: [
    "GET /api/v1/exports/catalog",
    "POST /api/v1/exports",
    "POST /api/v1/exports/{id}/approve",
    "GET /api/v1/exports/{id}/download",
  ],
  org: ["GET /api/v1/org/terms", "POST /api/v1/org/terms", "GET /api/v1/org/semesters"],
};

export function ModulePlaceholder({ item }: { item: NavItem }) {
  const endpoints = ENDPOINTS[item.key] ?? [];
  return (
    <main>
      <header className="header">
        <p className="eyebrow">{item.batch}</p>
        <h1>{item.label}</h1>
        <p className="subtitle">
          该页面将在 {item.batch} 交付；接口已在服务端实现并有测试覆盖，本页先登记入口与调用清单。
        </p>
      </header>

      <section className="card">
        <h2>计划调用的接口</h2>
        <ul className="endpoints">
          {endpoints.map((endpoint) => (
            <li key={endpoint}>
              <code>{endpoint}</code>
            </li>
          ))}
        </ul>
      </section>

      <section className="card">
        <h2>验收口径</h2>
        <p className="muted">
          所有动作以服务端返回为准：无权限时显示 403 的业务码，不隐藏错误；导出与审批遵循
          「申请—审批—下载」三段与权限分离；报名统计按状态分列，成绩修订显示前后值。
        </p>
      </section>
    </main>
  );
}