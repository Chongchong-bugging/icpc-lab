import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type TermView = { id: string; code: string; name: string };
type GroupView = {
  id: string;
  termId: string;
  kind: string;
  name: string;
  mentorPersonId: string;
  mentorName?: string;
  capacity: number;
  status: string;
  activeCount: number;
  warnings: string[];
};
type AssignmentView = {
  id: string;
  groupId: string;
  menteePersonId: string;
  menteeName?: string;
  status: string;
  requestedAt?: string;
  respondedAt?: string;
  note?: string;
};
type LogView = { id: string; occurredOn: string; kind: string; content: string; createdAt?: string };
type MemberSummary = { personId: string; name: string; studentNo?: string };
type PageResponse<T> = { items: T[]; page: number; size: number; total: number };

const ASSIGN_TEXT: Record<string, string> = {
  PENDING: "待回应",
  ACCEPTED: "已接受",
  DECLINED: "已拒绝",
  CONFIRMED: "已确认",
  CANCELLED: "已取消",
};
const KIND_TEXT: Record<string, string> = { BIAOGAO: "拔高", PUJI: "普及" };
const LOG_TEXT: Record<string, string> = { TASK: "任务", MENTORING: "指导", REVIEW: "复盘", OTHER: "其他" };

export function MentorshipPage() {
  const { can, me } = useAuth();
  const [terms, setTerms] = useState<TermView[]>([]);
  const [termId, setTermId] = useState("");
  const [groups, setGroups] = useState<GroupView[]>([]);
  const [selected, setSelected] = useState<GroupView | null>(null);
  const [assignments, setAssignments] = useState<AssignmentView[]>([]);
  const [logs, setLogs] = useState<LogView[]>([]);
  const [activeAssignment, setActiveAssignment] = useState<string | null>(null);

  const [kind, setKind] = useState("BIAOGAO");
  const [name, setName] = useState("");
  const [mentorId, setMentorId] = useState("");
  const [capacity, setCapacity] = useState("");
  const [menteeId, setMenteeId] = useState("");
  const [members, setMembers] = useState<MemberSummary[]>([]);
  const [logKind, setLogKind] = useState("MENTORING");
  const [logContent, setLogContent] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const canManage = can("member:assess");

  const loadGroups = useCallback(async (target: string) => {
    try {
      setGroups(await api<GroupView[]>(`/api/v1/mentorship/groups${target ? `?termId=${target}` : ""}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, []);

  const loadAssignments = useCallback(async (groupId: string) => {
    try {
      setAssignments(await api<AssignmentView[]>(`/api/v1/mentorship/assignments?groupId=${groupId}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, []);

  useEffect(() => {
    void (async () => {
      try {
        setTerms(await api<TermView[]>("/api/v1/org/terms"));
      } catch {
        /* 忽略 */
      }
      await loadGroups("");
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function searchMembers() {
    try {
      const data = await api<PageResponse<MemberSummary>>("/api/v1/members?keyword=&page=0&size=50");
      setMembers(data.items);
    } catch (e) {
      setError(errorText(e));
    }
  }

  async function createGroup() {
    if (!termId || !name.trim() || !mentorId) {
      setError("请填写学期、分组名称与师傅");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api("/api/v1/mentorship/groups", {
        method: "POST",
        body: JSON.stringify({
          termId,
          kind,
          name,
          mentorPersonId: mentorId,
          capacity: capacity ? Number(capacity) : null,
          note: "按 BR-08/BR-09 组建",
        }),
      });
      setNotice("分组已创建（DRAFT）。拔高上限 3 人，普及建议 5–7 人（仅提示）。");
      setName("");
      await loadGroups(termId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function requestMentee() {
    if (!selected || !menteeId) {
      setError("请选择分组与新生");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/mentorship/groups/${selected.id}/assignments`, {
        method: "POST",
        body: JSON.stringify({ menteePersonId: menteeId, note: "双向选择邀请" }),
      });
      setNotice("邀请已发出，等待学生本人回应。");
      await loadAssignments(selected.id);
      await loadGroups(termId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function respond(id: string, decision: string) {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/mentorship/assignments/${id}/respond`, {
        method: "POST",
        body: JSON.stringify({ decision, note: decision === "ACCEPT" ? "同意结对" : "暂不接受" }),
      });
      setNotice(decision === "ACCEPT" ? "已接受邀请，等待导师确认。" : "已拒绝邀请。");
      if (selected) await loadAssignments(selected.id);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function confirmAssignment(id: string) {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/mentorship/assignments/${id}/confirm`, {
        method: "POST",
        body: JSON.stringify({ note: "确认师徒关系" }),
      });
      setNotice("师徒关系已确认（确认后计入带徒人数）。");
      if (selected) await loadAssignments(selected.id);
      await loadGroups(termId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function openLogs(id: string) {
    setActiveAssignment(id);
    try {
      setLogs(await api<LogView[]>(`/api/v1/mentorship/assignments/${id}/logs`));
    } catch (e) {
      setError(errorText(e));
    }
  }

  async function addLog() {
    if (!activeAssignment || !logContent.trim()) {
      setError("请填写指导记录内容");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/mentorship/assignments/${activeAssignment}/logs`, {
        method: "POST",
        body: JSON.stringify({
          occurredOn: new Date().toISOString().slice(0, 10),
          kind: logKind,
          content: logContent,
        }),
      });
      setLogContent("");
      setNotice("指导记录已追加。");
      setLogs(await api<LogView[]>(`/api/v1/mentorship/assignments/${activeAssignment}/logs`));
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="page">
      <header className="header">
        <p className="eyebrow">FR-16 · 拔高与普及分组</p>
        <h2>双向选择与指导记录</h2>
        <p className="muted">
          BR-09：拔高师傅带徒上限 3 人（第 4 名会被阻止）；普及助理教练建议 5–7 人（偏离只提示）。指导记录只追加。
        </p>
      </header>

      <article className="card">
        <div className="toolbar">
          <label className="field">
            <span>学期</span>
            <select value={termId} onChange={(e) => setTermId(e.target.value)}>
              <option value="">全部</option>
              {terms.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}（{t.code}）
                </option>
              ))}
            </select>
          </label>
          <button className="ghost" onClick={() => void loadGroups(termId)} disabled={busy}>
            刷新分组
          </button>
          <button className="ghost" onClick={() => void searchMembers()} disabled={busy}>
            加载人员
          </button>
        </div>
        {error && <p className="error">{error}</p>}
        {notice && <p className="ok">{notice}</p>}
        <table>
          <thead>
            <tr>
              <th>分组</th>
              <th>类型</th>
              <th>师傅</th>
              <th>容量</th>
              <th>带徒人数</th>
              <th>提示</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {groups.map((g) => (
              <tr key={g.id}>
                <td>{g.name}</td>
                <td>{KIND_TEXT[g.kind] ?? g.kind}</td>
                <td>{g.mentorName ?? g.mentorPersonId}</td>
                <td>{g.capacity}</td>
                <td>
                  {g.activeCount}/{g.capacity}
                </td>
                <td className="small muted">{g.warnings.join("；") || "—"}</td>
                <td>
                  <button
                    className="ghost"
                    onClick={() => {
                      setSelected(g);
                      void loadAssignments(g.id);
                    }}
                  >
                    查看师徒
                  </button>
                </td>
              </tr>
            ))}
            {groups.length === 0 && (
              <tr>
                <td colSpan={7} className="muted">
                  暂无分组。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </article>

      {canManage && (
        <article className="card">
          <h3>新建分组</h3>
          <div className="toolbar">
            <label className="field">
              <span>类型</span>
              <select value={kind} onChange={(e) => setKind(e.target.value)}>
                <option value="BIAOGAO">拔高组（≤3 人）</option>
                <option value="PUJI">普及组（建议 5–7 人）</option>
              </select>
            </label>
            <label className="field">
              <span>名称</span>
              <input value={name} onChange={(e) => setName(e.target.value)} placeholder="如：拔高一组" />
            </label>
            <label className="field">
              <span>师傅 personId</span>
              <input value={mentorId} onChange={(e) => setMentorId(e.target.value)} />
            </label>
            <label className="field">
              <span>容量（可选）</span>
              <input value={capacity} onChange={(e) => setCapacity(e.target.value)} inputMode="numeric" />
            </label>
            <button className="primary" onClick={() => void createGroup()} disabled={busy}>
              创建分组
            </button>
          </div>
          {members.length > 0 && (
            <p className="small muted">
              人员参考：
              {members.slice(0, 6).map((m) => `${m.name}=${m.personId}`).join("；")}……
              {me?.personId ? `（你=${me.personId}）` : ""}
            </p>
          )}
        </article>
      )}

      {selected && (
        <article className="card">
          <h3>{selected.name} · 师徒关系</h3>
          <div className="toolbar">
            <label className="field">
              <span>新生 personId</span>
              <input value={menteeId} onChange={(e) => setMenteeId(e.target.value)} />
            </label>
            <button className="primary" onClick={() => void requestMentee()} disabled={busy || !menteeId}>
              发出邀请
            </button>
          </div>
          <table>
            <thead>
              <tr>
                <th>学生</th>
                <th>状态</th>
                <th>发起时间</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {assignments.map((a) => (
                <tr key={a.id}>
                  <td>{a.menteeName ?? a.menteePersonId}</td>
                  <td>{ASSIGN_TEXT[a.status] ?? a.status}</td>
                  <td className="small muted">{a.requestedAt ?? "—"}</td>
                  <td>
                    {a.status === "PENDING" && (
                      <>
                        <button className="ghost" onClick={() => void respond(a.id, "ACCEPT")} disabled={busy}>
                          接受
                        </button>
                        <button className="ghost" onClick={() => void respond(a.id, "DECLINE")} disabled={busy}>
                          拒绝
                        </button>
                      </>
                    )}
                    {a.status === "ACCEPTED" && canManage && (
                      <button className="ghost" onClick={() => void confirmAssignment(a.id)} disabled={busy}>
                        确认结对
                      </button>
                    )}
                    <button className="ghost" onClick={() => void openLogs(a.id)} disabled={busy}>
                      指导记录
                    </button>
                  </td>
                </tr>
              ))}
              {assignments.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    暂无师徒关系。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
      )}

      {activeAssignment && (
        <article className="card">
          <h3>指导记录（只追加）</h3>
          <div className="toolbar">
            <label className="field">
              <span>类型</span>
              <select value={logKind} onChange={(e) => setLogKind(e.target.value)}>
                {Object.entries(LOG_TEXT).map(([key, label]) => (
                  <option key={key} value={key}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>内容</span>
              <input value={logContent} onChange={(e) => setLogContent(e.target.value)} placeholder="指导内容" />
            </label>
            <button className="primary" onClick={() => void addLog()} disabled={busy || !logContent.trim()}>
              追加记录
            </button>
          </div>
          <ul className="small">
            {logs.map((l) => (
              <li key={l.id}>
                {l.occurredOn} · {LOG_TEXT[l.kind] ?? l.kind} · {l.content}
              </li>
            ))}
            {logs.length === 0 && <li className="muted">暂无记录（确认结对后才能追加）。</li>}
          </ul>
        </article>
      )}
    </div>
  );
}