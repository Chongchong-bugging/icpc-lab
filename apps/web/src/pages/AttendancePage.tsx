import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type SessionView = {
  id: string;
  planId?: string;
  semesterId?: string;
  title: string;
  startAt?: string;
  endAt?: string;
  plannedMinutes: number;
  location?: string;
  status: string;
};
type RecordView = {
  id: string;
  sessionId: string;
  personId: string;
  state: string;
  source?: string;
  checkedMinutes?: number;
  selfReportedMinutes?: number;
  note?: string;
};
type SessionSummary = {
  sessionId: string;
  title: string;
  status: string;
  plannedMinutes: number;
  totalRecords: number;
  presentCount: number;
  lateCount: number;
  leaveCount: number;
  absentCount: number;
  attendanceRate?: number | null;
  manualPending: boolean;
  reviewCandidates?: { personId: string; personName?: string; absentCount: number; attendanceRate?: number | null }[];
};

const STATE_TEXT: Record<string, string> = {
  PRESENT: "出勤",
  LATE: "迟到",
  LEAVE: "请假",
  ABSENT: "缺勤",
};

const STATE_OPTIONS = ["PRESENT", "LATE", "LEAVE", "ABSENT"];

export function AttendancePage() {
  const { can } = useAuth();
  const [sessions, setSessions] = useState<SessionView[]>([]);
  const [selected, setSelected] = useState<string | null>(null);
  const [records, setRecords] = useState<RecordView[]>([]);
  const [summary, setSummary] = useState<SessionSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [title, setTitle] = useState("");
  const [startAt, setStartAt] = useState("");
  const [endAt, setEndAt] = useState("");
  const [location, setLocation] = useState("");
  const [plannedMinutes, setPlannedMinutes] = useState("90");

  const [personId, setPersonId] = useState("");
  const [state, setState] = useState("PRESENT");
  const [reason, setReason] = useState("");

  const loadSessions = useCallback(async () => {
    try {
      const body = await api<PageResponse<SessionView>>("/api/v1/attendance-sessions?page=0&size=50");
      setSessions(body.items);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void loadSessions();
  }, [loadSessions]);

  const openSession = async (id: string) => {
    setSelected(id);
    try {
      const [list, stats] = await Promise.all([
        api<RecordView[]>(`/api/v1/attendance-sessions/${id}/records`),
        api<SessionSummary>(`/api/v1/attendance-sessions/${id}/summary`),
      ]);
      setRecords(list);
      setSummary(stats);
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
      await loadSessions();
      if (selected) {
        await openSession(selected);
      }
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const current = sessions.find((session) => session.id === selected);

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-29 · 训练域</p>
        <h1>考勤</h1>
        <p className="muted">
          本人签到幂等（同场次仅一次）；工作人员代录需全局权限。修订必须填写原因并保留前后值，阈值未确认时只提示、不改成员状态。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {can("attendance:write") && (
        <article className="card">
          <h2>新建场次</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">标题</span>
              <input value={title} onChange={(event) => setTitle(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">地点</span>
              <input value={location} onChange={(event) => setLocation(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">开始</span>
              <input type="datetime-local" value={startAt} onChange={(event) => setStartAt(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">结束</span>
              <input type="datetime-local" value={endAt} onChange={(event) => setEndAt(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">计划时长（分钟）</span>
              <input value={plannedMinutes} onChange={(event) => setPlannedMinutes(event.target.value)} />
            </label>
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !title.trim() || !startAt || !endAt}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/attendance-sessions", {
                    method: "POST",
                    body: JSON.stringify({
                      title,
                      startAt: new Date(startAt).toISOString(),
                      endAt: new Date(endAt).toISOString(),
                      plannedMinutes: Number(plannedMinutes) || 0,
                      location,
                      reason: "创建训练场次",
                    }),
                  }),
                "场次已创建。",
              )
            }
          >
            创建场次
          </button>
        </article>
      )}

      <div className="grid">
        <article className="card">
          <h2>场次列表</h2>
          <table>
            <thead>
              <tr>
                <th>场次</th>
                <th>开始</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {sessions.map((session) => (
                <tr key={session.id}>
                  <td>{session.title}</td>
                  <td className="small">{session.startAt ?? "—"}</td>
                  <td>{session.status}</td>
                  <td>
                    <button type="button" className="ghost" onClick={() => void openSession(session.id)}>
                      查看
                    </button>
                  </td>
                </tr>
              ))}
              {sessions.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    暂无场次。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h2>场次明细</h2>
          {!current && <p className="muted">选择左侧场次查看签到与汇总。</p>}
          {current && (
            <>
              <div className="toolbar">
                <strong>{current.title}</strong>
                <button
                  type="button"
                  className="primary"
                  disabled={busy}
                  onClick={() =>
                    void act(
                      () =>
                        api(`/api/v1/attendance-sessions/${current.id}/records`, {
                          method: "POST",
                          body: JSON.stringify({ state: "PRESENT" }),
                        }),
                      "已签到。",
                    )
                  }
                >
                  本人签到
                </button>
                {can("attendance:write") && current.status !== "CLOSED" && (
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/attendance-sessions/${current.id}/close`, {
                            method: "POST",
                            body: JSON.stringify({ reason: "训练结束，关闭场次" }),
                          }),
                        "场次已关闭。",
                      )
                    }
                  >
                    关闭场次
                  </button>
                )}
              </div>

              {summary && (
                <p className="small muted">
                  出勤 {summary.presentCount} · 迟到 {summary.lateCount} · 请假 {summary.leaveCount} · 缺勤{" "}
                  {summary.absentCount} · 出勤率{" "}
                  {summary.attendanceRate === null || summary.attendanceRate === undefined
                    ? "不适用"
                    : `${(summary.attendanceRate * 100).toFixed(1)}%`}
                  {summary.manualPending ? " · 阈值待人工确认（仅提示）" : ""}
                </p>
              )}

              <table>
                <thead>
                  <tr>
                    <th>成员</th>
                    <th>状态</th>
                    <th>来源</th>
                    <th>时长</th>
                    <th>修正</th>
                  </tr>
                </thead>
                <tbody>
                  {records.map((record) => (
                    <tr key={record.id}>
                      <td className="small">{record.personId}</td>
                      <td>{STATE_TEXT[record.state] ?? record.state}</td>
                      <td>{record.source ?? "—"}</td>
                      <td>{record.checkedMinutes ?? record.selfReportedMinutes ?? "—"}</td>
                      <td>
                        {can("attendance:amend") && (
                          <button
                            type="button"
                            className="ghost"
                            disabled={busy}
                            onClick={() =>
                              void act(
                                () =>
                                  api(`/api/v1/attendance-records/${record.id}/amend`, {
                                    method: "POST",
                                    body: JSON.stringify({
                                      state: record.state === "ABSENT" ? "PRESENT" : "ABSENT",
                                      reason: reason || "工作人员修正考勤",
                                    }),
                                  }),
                                "已修正。",
                              )
                            }
                          >
                            修订
                          </button>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>

              {can("attendance:write") && (
                <div className="toolbar">
                  <input placeholder="成员 personId" value={personId} onChange={(event) => setPersonId(event.target.value)} />
                  <select value={state} onChange={(event) => setState(event.target.value)}>
                    {STATE_OPTIONS.map((option) => (
                      <option key={option} value={option}>
                        {STATE_TEXT[option]}
                      </option>
                    ))}
                  </select>
                  <input placeholder="修订/代录原因" value={reason} onChange={(event) => setReason(event.target.value)} />
                  <button
                    type="button"
                    className="primary"
                    disabled={busy || !personId.trim()}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/attendance-sessions/${current.id}/records`, {
                            method: "POST",
                            body: JSON.stringify({ personId: personId.trim(), state, source: "MANUAL", note: reason }),
                          }),
                        "已代录。",
                      )
                    }
                  >
                    代录考勤
                  </button>
                </div>
              )}
            </>
          )}
        </article>
      </div>
    </section>
  );
}