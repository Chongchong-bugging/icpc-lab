import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Term = { id: string; code: string; name: string; active: boolean };
type PlanView = {
  id: string;
  termId: string;
  termCode?: string;
  name: string;
  startDate?: string;
  status: string;
  filedAt?: string;
  sessionCount: number;
  plannedMinutes: number;
  warnings: string[];
};
type SessionView = {
  id: string;
  planId: string;
  sessionNo: number;
  title: string;
  lecturerName?: string;
  startsAt?: string;
  durationMinutes: number;
  hasMaterial: boolean;
  liveUrl?: string;
  recordingUrl?: string;
  presentCount: number;
  feedbackCount: number;
  hasSummary: boolean;
};
type StatsView = {
  planId: string;
  sessionCount: number;
  totalMinutes: number;
  minSessionMinutes: number;
  maxSessionMinutes: number;
  weeksCovered: number;
  materialsTotal: number;
  materialsMissing: number;
  feedbackExpected: number;
  feedbackSubmitted: number;
  feedbackOverdue: number;
  summaryMissing: number;
  warnings: string[];
};

const PLAN_STATUS: Record<string, string> = {
  DRAFT: "草稿",
  SUBMITTED: "待审批",
  APPROVED: "已批准",
  ARCHIVED: "已归档",
};

export function NewbiePage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [plans, setPlans] = useState<PlanView[]>([]);
  const [selected, setSelected] = useState<PlanView | null>(null);
  const [sessions, setSessions] = useState<SessionView[]>([]);
  const [stats, setStats] = useState<StatsView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [name, setName] = useState("");
  const [startDate, setStartDate] = useState("");
  const [title, setTitle] = useState("");
  const [startsAt, setStartsAt] = useState("");
  const [duration, setDuration] = useState("90");
  const [feedback, setFeedback] = useState("");

  useEffect(() => {
    api<Term[]>("/api/v1/org/terms")
      .then((list) => {
        setTerms(list);
        const first = list.find((item) => item.active) ?? list[0];
        if (first) {
          setTermId(first.id);
        }
      })
      .catch((cause: unknown) => setError(errorText(cause)));
  }, []);

  const loadPlans = useCallback(async () => {
    try {
      const list = await api<PlanView[]>(`/api/v1/newbie-plans${termId ? `?termId=${termId}` : ""}`);
      setPlans(list);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [termId]);

  useEffect(() => {
    if (termId) {
      void loadPlans();
    }
  }, [termId, loadPlans]);

  const openPlan = async (plan: PlanView) => {
    setSelected(plan);
    try {
      const [sessionList, statsBody] = await Promise.all([
        api<SessionView[]>(`/api/v1/newbie-plans/${plan.id}/sessions`),
        api<StatsView>(`/api/v1/newbie-plans/${plan.id}/stats`),
      ]);
      setSessions(sessionList);
      setStats(statsBody);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await loadPlans();
      if (selected) {
        const refreshed = await api<PlanView>(`/api/v1/newbie-plans/${selected.id}`);
        await openPlan(refreshed);
      }
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-30 · 新生培养</p>
        <h1>新生课程与培训统计</h1>
        <p className="muted">
          培训次数、单次时长与周数分别统计，不做累计学时折算；反馈期限按 3 个工作日计算，逾期只提示不阻断。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <div className="toolbar">
        <select value={termId} onChange={(event) => setTermId(event.target.value)}>
          {terms.map((term) => (
            <option key={term.id} value={term.id}>
              {term.name}（{term.code}）
            </option>
          ))}
        </select>
      </div>

      {can("plan:write") && (
        <article className="card">
          <h2>创建培训计划</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">名称</span>
              <input value={name} onChange={(event) => setName(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">开始日期</span>
              <input type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
            </label>
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !termId || !name.trim() || !startDate}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/newbie-plans", {
                    method: "POST",
                    body: JSON.stringify({ termId, name, startDate, note: "前端创建" }),
                  }),
                "培训计划已创建（草稿）。",
              )
            }
          >
            创建计划
          </button>
        </article>
      )}

      <div className="grid">
        <article className="card">
          <h2>计划列表</h2>
          <table>
            <thead>
              <tr>
                <th>名称</th>
                <th>状态</th>
                <th>场次</th>
                <th>计划时长</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {plans.map((plan) => (
                <tr key={plan.id}>
                  <td>{plan.name}</td>
                  <td>{PLAN_STATUS[plan.status] ?? plan.status}</td>
                  <td>{plan.sessionCount}</td>
                  <td>{plan.plannedMinutes} 分钟</td>
                  <td>
                    <button type="button" className="ghost" onClick={() => void openPlan(plan)}>
                      查看
                    </button>
                  </td>
                </tr>
              ))}
              {plans.length === 0 && (
                <tr>
                  <td colSpan={5} className="muted">
                    该学期暂无培训计划。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h2>课程与统计</h2>
          {!selected && <p className="muted">选择计划查看场次与统计。</p>}
          {selected && (
            <>
              <p className="muted small">
                {selected.name} · {PLAN_STATUS[selected.status] ?? selected.status}
              </p>
              <div className="toolbar">
                {can("plan:write") && selected.status === "DRAFT" && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(() => api(`/api/v1/newbie-plans/${selected.id}/submit`, { method: "POST" }), "已提交审批。")
                    }
                  >
                    提交审批
                  </button>
                )}
                {can("plan:approve") && selected.status === "SUBMITTED" && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/newbie-plans/${selected.id}/approve`, {
                            method: "POST",
                            body: JSON.stringify({ decision: "APPROVE", comment: "同意" }),
                          }),
                        "计划已批准。",
                      )
                    }
                  >
                    批准
                  </button>
                )}
              </div>

              {stats && (
                <p className="small">
                  共 {stats.sessionCount} 场 / {stats.totalMinutes} 分钟（单次 {stats.minSessionMinutes}–{stats.maxSessionMinutes} 分钟，
                  跨 {stats.weeksCovered} 周）；材料 {stats.materialsTotal} 份，缺 {stats.materialsMissing}；反馈 {stats.feedbackSubmitted}/
                  {stats.feedbackExpected}，逾期 {stats.feedbackOverdue}；缺总结 {stats.summaryMissing} 场。
                </p>
              )}
              {stats && stats.warnings.length > 0 && <p className="muted small">提示：{stats.warnings.join("；")}</p>}

              {can("plan:write") && (
                <div className="toolbar">
                  <input placeholder="场次标题" value={title} onChange={(event) => setTitle(event.target.value)} />
                  <input type="datetime-local" value={startsAt} onChange={(event) => setStartsAt(event.target.value)} />
                  <input placeholder="分钟" value={duration} onChange={(event) => setDuration(event.target.value)} />
                  <button
                    type="button"
                    className="primary"
                    disabled={busy || !title.trim() || !startsAt}
                    onClick={() =>
                      void act(
                        () => {
                          const start = new Date(startsAt);
                          const minutes = Number(duration) || 90;
                          return api(`/api/v1/newbie-plans/${selected.id}/sessions`, {
                            method: "POST",
                            body: JSON.stringify({
                              sessionNo: selected.sessionCount + 1,
                              title,
                              startsAt: start.toISOString(),
                              endsAt: new Date(start.getTime() + minutes * 60_000).toISOString(),
                              note: "前端创建",
                            }),
                          });
                        },
                        "课程已添加。",
                      )
                    }
                  >
                    添加课程
                  </button>
                </div>
              )}

              <table>
                <thead>
                  <tr>
                    <th>#</th>
                    <th>标题</th>
                    <th>时长</th>
                    <th>签到</th>
                    <th>反馈</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {sessions.map((session) => (
                    <tr key={session.id}>
                      <td>{session.sessionNo}</td>
                      <td>
                        {session.title}
                        {session.hasMaterial ? <span className="muted small">（有材料）</span> : null}
                      </td>
                      <td>{session.durationMinutes} 分钟</td>
                      <td>{session.presentCount}</td>
                      <td>{session.feedbackCount}</td>
                      <td>
                        {can("plan:read") && (
                          <button
                            type="button"
                            className="ghost"
                            disabled={busy}
                            onClick={() =>
                              void act(
                                () => api(`/api/v1/newbie-sessions/${session.id}/attendance/self`, { method: "POST" }),
                                "本人签到成功。",
                              )
                            }
                          >
                            签到
                          </button>
                        )}
                        {can("plan:read") && (
                          <button
                            type="button"
                            className="ghost"
                            disabled={busy || !feedback.trim()}
                            onClick={() =>
                              void act(
                                () =>
                                  api(`/api/v1/newbie-sessions/${session.id}/feedback`, {
                                    method: "POST",
                                    body: JSON.stringify({ content: feedback }),
                                  }),
                                "反馈已提交。",
                              )
                            }
                          >
                            反馈
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                  {sessions.length === 0 && (
                    <tr>
                      <td colSpan={6} className="muted">
                        暂无课程。
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
              <label className="field">
                <span className="muted small">反馈内容（签到时填写，提交后对当前计划内所有课程生效）</span>
                <textarea rows={3} value={feedback} onChange={(event) => setFeedback(event.target.value)} />
              </label>
            </>
          )}
        </article>
      </div>
    </section>
  );
}