import type { ReactNode } from "react";
import { useAuth } from "../auth";

export type RouteKey =
  | "home"
  | "permissions"
  | "profile"
  | "registrations"
  | "applications"
  | "approvals"
  | "notifications"
  | "teams"
  | "tasks"
  | "attendance"
  | "contests"
  | "newbie"
  | "exports"
  | "org"
  | "categories"
  | "problems"
  | "admin"
  | "ability"
  | "assessment"
  | "mentorship"
  | "newbieprofile"
  | "season"
  | "problemsets"
  | "teamwork"
  | "finance"
  | "assets"
  | "activities"
  | "governance"
  | "mbti"
  | "recommend"
  | "summer"
  | "attachments"
  | "imports";

export type NavItem = {
  key: RouteKey;
  label: string;
  permission?: string;
  endpoint: string;
  batch: string;
};

export const NAV_ITEMS: NavItem[] = [
  { key: "home", label: "首页", endpoint: "/api/v1/auth/me", batch: "WP-P0-27" },
  { key: "permissions", label: "权限与角色", endpoint: "/api/v1/auth/me", batch: "WP-P0-27" },
  {
    key: "profile",
    label: "我的档案",
    permission: "profile:read:self",
    endpoint: "/api/v1/members/me",
    batch: "WP-P0-28",
  },
  {
    key: "registrations",
    label: "学期注册",
    permission: "member:read",
    endpoint: "/api/v1/semester-registrations",
    batch: "WP-P0-28",
  },
  {
    key: "applications",
    label: "入会申请",
    permission: "application:read:self",
    endpoint: "/api/v1/applications/mine",
    batch: "WP-P0-28",
  },
  {
    key: "approvals",
    label: "审批待办",
    permission: "approval:read",
    endpoint: "/api/v1/approvals/todo",
    batch: "WP-P0-28",
  },
  {
    key: "notifications",
    label: "通知",
    permission: "notification:read:self",
    endpoint: "/api/v1/notifications",
    batch: "WP-P0-28",
  },
  {
    key: "teams",
    label: "队伍",
    permission: "team:read",
    endpoint: "/api/v1/teams",
    batch: "WP-P0-29",
  },
  {
    key: "tasks",
    label: "训练任务",
    permission: "task:read",
    endpoint: "/api/v1/tasks",
    batch: "WP-P0-29",
  },
  {
    key: "attendance",
    label: "考勤",
    permission: "attendance:read",
    endpoint: "/api/v1/attendance-sessions",
    batch: "WP-P0-29",
  },
  {
    key: "contests",
    label: "竞赛与报名",
    permission: "contest:read",
    endpoint: "/api/v1/contests",
    batch: "WP-P0-30",
  },
  {
    key: "newbie",
    label: "新生培养",
    permission: "plan:read",
    endpoint: "/api/v1/newbie-plans",
    batch: "WP-P0-30",
  },
  {
    key: "exports",
    label: "导出中心",
    permission: "report:read",
    endpoint: "/api/v1/exports",
    batch: "WP-P0-30",
  },
  {
    key: "org",
    label: "组织管理",
    permission: "org:read",
    endpoint: "/api/v1/org/terms",
    batch: "WP-P0-32",
  },
  {
    key: "categories",
    label: "算法目录",
    permission: "problem:read",
    endpoint: "/api/v1/algorithm-categories",
    batch: "WP-P0-32",
  },
  {
    key: "problems",
    label: "题目与标签",
    permission: "problem:read",
    endpoint: "/api/v1/problems",
    batch: "WP-P0-32",
  },
  {
    key: "admin",
    label: "系统管理",
    permission: "account:read",
    endpoint: "/api/v1/accounts",
    batch: "WP-P0-32",
  },
  {
    key: "ability",
    label: "能力测评",
    permission: "profile:read:self",
    endpoint: "/api/v1/ability/me",
    batch: "WP-P1-07",
  },
  {
    key: "assessment",
    label: "考核评优",
    permission: "member:assess",
    endpoint: "/api/v1/assessment/runs",
    batch: "WP-P1-08",
  },
  {
    key: "mentorship",
    label: "师徒指导",
    permission: "member:read",
    endpoint: "/api/v1/mentorship/groups",
    batch: "WP-P1-10",
  },
  {
    key: "newbieprofile",
    label: "新生档案",
    permission: "member:read",
    endpoint: "/api/v1/newbie-selections",
    batch: "WP-P1-09",
  },  {
    key: "season",
    label: "赛季备战",
    endpoint: "/season-rankings",
    batch: "WP-P1-13",
    permission: "contest:read",
  },
  {
    key: "problemsets",
    label: "题单资料",
    permission: "problem:read",
    endpoint: "/api/v1/problem-sets",
    batch: "WP-P1-15",
  },
  {
    key: "teamwork",
    label: "团队协作",
    permission: "team:read",
    endpoint: "/api/v1/team-mock-sessions",
    batch: "WP-P1-16",
  },
  {
    key: "finance",
    label: "财务账簿",
    permission: "report:read",
    endpoint: "/api/v1/finance/entries",
    batch: "WP-P2-01",
  },
  {
    key: "assets",
    label: "资产台账",
    permission: "report:read",
    endpoint: "/api/v1/assets",
    batch: "WP-P2-02",
  },
  {
    key: "activities",
    label: "对外活动",
    permission: "report:read",
    endpoint: "/api/v1/activities",
    batch: "WP-P2-03",
  },
  {
    key: "governance",
    label: "会议换届",
    permission: "report:read",
    endpoint: "/api/v1/governance/elections",
    batch: "WP-P2-04",
  },
  {
    key: "mbti",
    label: "性格记录",
    permission: "profile:read:self",
    endpoint: "/api/v1/mbti/me",
    batch: "WP-P2-05",
  },
  {
    key: "recommend",
    label: "训练推荐",
    permission: "profile:read:self",
    endpoint: "/api/v1/recommendations/me",
    batch: "WP-P2-06",
  },
  {
    key: "summer",
    label: "暑训日历",
    permission: "plan:read",
    endpoint: "/api/v1/summer-calendars",
    batch: "WP-P0-20",
  },
  {
    key: "attachments",
    label: "附件",
    permission: "file:upload",
    endpoint: "/api/v1/files",
    batch: "TECH-13",
  },
  {
    key: "imports",
    label: "批量导入",
    permission: "import:write",
    endpoint: "/api/v1/imports/preview",
    batch: "WP-P1-02",
  },
];

export function Shell({
  route,
  onNavigate,
  children,
}: {
  route: RouteKey;
  onNavigate: (key: RouteKey) => void;
  children: ReactNode;
}) {
  const { me, can, logout } = useAuth();
  const visible = NAV_ITEMS.filter((item) => !item.permission || can(item.permission));

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <p className="eyebrow">SCUEC ICPC LAB</p>
          <strong>实验室管理系统</strong>
        </div>
        <nav aria-label="主导航">
          {visible.map((item) => (
            <button
              key={item.key}
              type="button"
              className={item.key === route ? "nav active" : "nav"}
              onClick={() => onNavigate(item.key)}
            >
              {item.label}
            </button>
          ))}
        </nav>
        {me && (
          <p className="muted small">
            {me.displayName} · {me.roles.join(" / ")}
          </p>
        )}
      </aside>
      <div className="content">
        <header className="toolbar">
          <span>{me?.displayName ?? ""}</span>
          <button type="button" className="ghost" onClick={() => void logout()}>
            退出登录
          </button>
        </header>
        <div className="panel">{children}</div>
      </div>
    </div>
  );
}