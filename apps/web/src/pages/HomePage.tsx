import { useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Health = {
  status: string;
  service: string;
  version: string;
  time: string;
};

export function HomePage() {
  const { me, can } = useAuth();
  const [health, setHealth] = useState<Health | null>(null);
  const [healthError, setHealthError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    api<Health>("/api/v1/health")
      .then((value) => {
        if (!cancelled) {
          setHealth(value);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setHealthError(errorText(error));
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <main>
      <header className="header">
        <p className="eyebrow">当前用户</p>
        <h1>{me?.displayName ?? "未登录"}</h1>
        <p className="subtitle">
          账号 {me?.username} · 角色 {me?.roles.join(" / ")} · 权限码 {me?.permissions.length ?? 0} /{" "}
          {me?.permissionCatalogSize ?? 0}
        </p>
      </header>

      <section className="grid">
        <article className="card">
          <h2>服务状态</h2>
          {healthError && <p className="error">{healthError}</p>}
          {!healthError && !health && <p className="muted">正在检查后端…</p>}
          {health && (
            <dl className="status">
              <div>
                <dt>状态</dt>
                <dd className="ok">{health.status}</dd>
              </div>
              <div>
                <dt>服务</dt>
                <dd>{health.service}</dd>
              </div>
              <div>
                <dt>版本</dt>
                <dd>{health.version}</dd>
              </div>
              <div>
                <dt>时间</dt>
                <dd>{new Date(health.time).toLocaleString("zh-CN")}</dd>
              </div>
            </dl>
          )}
        </article>

        <article className="card">
          <h2>本批交付</h2>
          <p className="muted">
            前端基座（WP-P0-27）：登录、会话续期、权限过滤导航。业务页面按 B7 计划分批交付：
          </p>
          <ul className="muted">
            <li>WP-P0-28 个人域：档案、学期注册、入会申请、审批待办、通知</li>
            <li>WP-P0-29 训练域：队伍、训练任务、考勤、寒假任务</li>
            <li>WP-P0-30 竞赛与导出：报名审核、成绩奖项、新生培养、导出中心</li>
            <li>WP-P0-31 Playwright：AT-01..14 浏览器 e2e</li>
          </ul>
          <p className="muted small">
            阈值类规则（出勤率、能力评分、人数限制提示）一律由服务端返回提示，前端不改判。
          </p>
        </article>
      </section>

      <section className="card">
        <h2>可执行动作</h2>
        <ul className="roles">
          <li>提交入会申请：{can("application:create") ? "可用" : "无权限"}</li>
          <li>审批待办：{can("approval:act") ? "可用" : "无权限"}</li>
          <li>赛事报名：{can("registration:create") ? "可用" : "无权限"}</li>
          <li>导出申请：{can("export:request") ? "可用" : "无权限"}</li>
          <li>导出审批：{can("export:approve") ? "可用" : "无权限"}</li>
        </ul>
      </section>
    </main>
  );
}