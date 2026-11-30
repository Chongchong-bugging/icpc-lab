import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Term = { id: string; code: string; name: string };
type CalendarView = { id: string; termId: string; name: string; startDate: string; endDate: string; status: string; dayCount: number };
type DayView = { id: string; dayDate: string; kind: string; afternoonKind?: string; title?: string; note?: string; changeCount: number };

const KINDS: Record<string, string> = {
  TRAINING: "训练",
  SHARING: "分享",
  MAKEUP: "补题",
  ACTIVITY: "活动",
  REST: "休息",
};

const STATUS_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  PUBLISHED: "已公示",
  ARCHIVED: "已归档",
};

export function SummerPage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [calendars, setCalendars] = useState<CalendarView[]>([]);
  const [selected, setSelected] = useState<CalendarView | null>(null);
  const [days, setDays] = useState<DayView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [name, setName] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [changeKind, setChangeKind] = useState("MAKEUP");
  const [changeTitle, setChangeTitle] = useState("");
  const [changeReason, setChangeReason] = useState("");

  useEffect(() => {
    void (async () => {
      try {
        const rows = await api<Term[]>("/api/v1/org/terms");
        setTerms(rows);
        if (rows.length > 0) {
          setTermId(rows[0].id);
        }
      } catch (ex) {
        setError(errorText(ex));
      }
    })();
  }, []);

  const loadCalendars = useCallback(async () => {
    if (!termId) {
      return;
    }
    try {
      const page = await api<{ items: CalendarView[] }>(`/api/v1/summer-calendars?termId=${termId}&page=0&size=20`);
      setCalendars(page.items);
      setError(null);
    } catch (ex) {
      setError(errorText(ex));
    }
  }, [termId]);

  useEffect(() => {
    void loadCalendars();
  }, [loadCalendars]);

  async function openCalendar(calendar: CalendarView) {
    setSelected(calendar);
    setDays([]);
    try {
      const rows = await api<DayView[]>(`/api/v1/summer-calendars/${calendar.id}/days`);
      setDays(rows);
    } catch (ex) {
      setError(errorText(ex));
    }
  }

  async function createCalendar() {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api("/api/v1/summer-calendars", {
        method: "POST",
        body: JSON.stringify({ termId, name: name.trim() || undefined, startDate, endDate }),
      });
      setNotice("暑训日历已生成：周一到周六训练、周六下午集体活动、周日休息。");
      setName("");
      await loadCalendars();
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  async function changeDay(day: DayView) {
    if (!selected) {
      return;
    }
    if (!changeReason.trim()) {
      setError("变更必须填写原因（BR-14 留痕）。");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api(`/api/v1/summer-calendars/${selected.id}/days/${day.id}`, {
        method: "PUT",
        body: JSON.stringify({ kind: changeKind, title: changeTitle.trim() || undefined, reason: changeReason.trim() }),
      });
      setNotice("已登记变更并保留原因与前后值。");
      setChangeTitle("");
      setChangeReason("");
      await openCalendar(selected);
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  async function publish(calendar: CalendarView) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api(`/api/v1/summer-calendars/${calendar.id}/publish`, { method: "POST", body: JSON.stringify({}) });
      setNotice("已公示，成员可在站内信收到通知。");
      await loadCalendars();
      await openCalendar({ ...calendar, status: "PUBLISHED" });
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="panel">
      <header className="toolbar">
        <h1>暑训日历</h1>
        <span className="small">BR-14 周一至周六训练、周日休息；临时变更必须写明原因</span>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <section className="card">
        <h2>按学期筛选</h2>
        <div className="grid">
          <label className="field">
            事期
            <select value={termId} onChange={(event) => setTermId(event.target.value)}>
              {terms.map((term) => (
                <option key={term.id} value={term.id}>
                  {term.name}
                </option>
              ))}
            </select>
          </label>
        </div>
        <table>
          <thead>
            <tr>
              <th>名称</th>
              <th>起止</th>
              <th>天数</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {calendars.map((calendar) => (
              <tr key={calendar.id}>
                <td>{calendar.name}</td>
                <td>
                  {calendar.startDate} ~ {calendar.endDate}
                </td>
                <td>{calendar.dayCount}</td>
                <td>{STATUS_TEXT[calendar.status] ?? calendar.status}</td>
                <td>
                  <button className="ghost" onClick={() => void openCalendar(calendar)}>
                    查看
                  </button>
                  {calendar.status === "DRAFT" && can("plan:publish") && (
                    <button className="primary" disabled={busy} onClick={() => void publish(calendar)}>
                      公示
                    </button>
                  )}
                </td>
              </tr>
            ))}
            {calendars.length === 0 && (
              <tr>
                <td colSpan={5} className="muted">
                  该学期还没有暑训日历。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </section>

      {can("plan:write") && (
        <section className="card">
          <h2>生成暑训日历</h2>
          <div className="grid">
            <label className="field">
              名称（可空，默认自动生成）
              <input value={name} onChange={(event) => setName(event.target.value)} placeholder="2026 暑假集训" />
            </label>
            <label className="field">
              开始日期
              <input type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
            </label>
            <label className="field">
              结束日期
              <input type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} />
            </label>
          </div>
          <button className="primary" disabled={busy || !termId || !startDate || !endDate} onClick={() => void createCalendar()}>
            生成
          </button>
          <p className="small">起止日期需人工确认（BR-16），系统不预置日期。</p>
        </section>
      )}

      {selected && (
        <section className="card">
          <h2>
            {selected.name}（{STATUS_TEXT[selected.status] ?? selected.status}）
          </h2>
          <table>
            <thead>
              <tr>
                <th>日期</th>
                <th>安排</th>
                <th>下午</th>
                <th>说明</th>
                <th>变更</th>
                {can("plan:write") && <th>登记变更</th>}
              </tr>
            </thead>
            <tbody>
              {days.map((day) => (
                <tr key={day.id}>
                  <td>{day.dayDate}</td>
                  <td>{KINDS[day.kind] ?? day.kind}</td>
                  <td>{day.afternoonKind ? (KINDS[day.afternoonKind] ?? day.afternoonKind) : "—"}</td>
                  <td>{day.title ?? "—"}</td>
                  <td>{day.changeCount > 0 ? `${day.changeCount} 次` : "—"}</td>
                  {can("plan:write") && (
                    <td>
                      <button className="ghost" onClick={() => void changeDay(day)}>
                        变更
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
          {can("plan:write") && (
            <div className="grid">
              <label className="field">
                变更为
                <select value={changeKind} onChange={(event) => setChangeKind(event.target.value)}>
                  {Object.entries(KINDS).map(([key, label]) => (
                    <option key={key} value={key}>
                      {label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="field">
                说明
                <input value={changeTitle} onChange={(event) => setChangeTitle(event.target.value)} placeholder="如：临时改为补题" />
              </label>
              <label className="field">
                原因（必填）
                <input value={changeReason} onChange={(event) => setChangeReason(event.target.value)} placeholder="如：场地被占用" />
              </label>
            </div>
          )}
        </section>
      )}
    </main>
  );
}
