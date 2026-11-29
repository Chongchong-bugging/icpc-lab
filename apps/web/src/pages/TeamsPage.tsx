import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type Term = { id: string; code?: string; name?: string; active?: boolean };
type TeamView = {
  id: string;
  code?: string;
  name: string;
  seasonTermId?: string;
  status: string;
  captainPersonId?: string;
  memberCount: number;
  publishedAt?: string;
};
type MemberView = {
  id: string;
  personId: string;
  personName?: string;
  role?: string;
  joinedAt?: string;
  leftAt?: string;
};

const STATUS_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  SUBMITTED: "待审核",
  CONFIRMED: "已确认",
  PUBLISHED: "已公示",
  REOPENED: "待重新确认",
};

export function TeamsPage() {
  const { can } = useAuth();
  const [teams, setTeams] = useState<TeamView[]>([]);
  const [terms, setTerms] = useState<Term[]>([]);
  const [selected, setSelected] = useState<string | null>(null);
  const [members, setMembers] = useState<MemberView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [newName, setNewName] = useState("");
  const [newTermId, setNewTermId] = useState("");
  const [memberId, setMemberId] = useState("");

  const loadTeams = useCallback(async () => {
    try {
      const body = await api<PageResponse<TeamView>>("/api/v1/teams?page=0&size=50");
      setTeams(body.items);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void loadTeams();
    api<Term[]>("/api/v1/org/terms")
      .then((list) => {
        setTerms(list);
        const active = list.find((term) => term.active) ?? list[0];
        if (active) {
          setNewTermId(active.id);
        }
      })
      .catch((cause: unknown) => setError(errorText(cause)));
  }, [loadTeams]);

  const openTeam = async (id: string) => {
    setSelected(id);
    try {
      setMembers(await api<MemberView[]>(`/api/v1/teams/${id}/members`));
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
      await loadTeams();
      if (selected) {
        await openTeam(selected);
      }
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const current = teams.find((team) => team.id === selected);

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-29 · 训练域</p>
        <h1>队伍</h1>
        <p className="muted">XCPC 队伍 3 人（可配规则）；确认后调整成员会回到待重新确认。提交后可在公示前撤回。</p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {can("team:create") && (
        <article className="card">
          <h2>新建队伍</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">队名</span>
              <input value={newName} onChange={(event) => setNewName(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">赛季</span>
              <select value={newTermId} onChange={(event) => setNewTermId(event.target.value)}>
                {terms.map((term) => (
                  <option key={term.id} value={term.id}>
                    {term.name ?? term.code ?? term.id}
                  </option>
                ))}
              </select>
            </label>
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !newName.trim() || !newTermId}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/teams", {
                    method: "POST",
                    body: JSON.stringify({ name: newName.trim(), seasonTermId: newTermId, reason: "建队" }),
                  }),
                "队伍已创建。",
              )
            }
          >
            创建
          </button>
        </article>
      )}

      <div className="grid">
        <article className="card">
          <h2>队伍列表</h2>
          <table>
            <thead>
              <tr>
                <th>队名</th>
                <th>状态</th>
                <th>人数</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {teams.map((team) => (
                <tr key={team.id}>
                  <td>
                    {team.name}
                    <span className="muted small"> {team.code}</span>
                  </td>
                  <td>{STATUS_TEXT[team.status] ?? team.status}</td>
                  <td>{team.memberCount}</td>
                  <td>
                    <button type="button" className="ghost" onClick={() => void openTeam(team.id)}>
                      查看
                    </button>
                  </td>
                </tr>
              ))}
              {teams.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    暂无队伍。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h2>队伍详情</h2>
          {!current && <p className="muted">选择左侧队伍查看成员。</p>}
          {current && (
            <>
              <p className="muted small">
                {current.name} · {STATUS_TEXT[current.status] ?? current.status} · 队长 {current.captainPersonId ?? "—"}
              </p>
              <table>
                <thead>
                  <tr>
                    <th>成员</th>
                    <th>角色</th>
                    <th>加入时间</th>
                  </tr>
                </thead>
                <tbody>
                  {members.map((member) => (
                    <tr key={member.id}>
                      <td>{member.personName ?? member.personId}</td>
                      <td>{member.role ?? "—"}</td>
                      <td>{member.joinedAt ?? "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>

              {can("team:manage") && current.status !== "PUBLISHED" && (
                <div className="toolbar">
                  <input
                    placeholder="成员 personId"
                    value={memberId}
                    onChange={(event) => setMemberId(event.target.value)}
                  />
                  <button
                    type="button"
                    className="primary"
                    disabled={busy || !memberId.trim()}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/teams/${current.id}/members`, {
                            method: "POST",
                            body: JSON.stringify({ personId: memberId.trim(), reason: "加入队伍" }),
                          }),
                        "成员已加入。",
                      )
                    }
                  >
                    添加成员
                  </button>
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy || !memberId.trim()}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/teams/${current.id}/members/${memberId.trim()}`, {
                            method: "DELETE",
                          }),
                        "成员已移出。",
                      )
                    }
                  >
                    移出成员
                  </button>
                </div>
              )}

              <div className="toolbar">
                {current.status === "DRAFT" && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () => api(`/api/v1/teams/${current.id}/submit`, { method: "POST" }),
                        "队伍已提交审核。",
                      )
                    }
                  >
                    提交确认
                  </button>
                )}
                {current.status === "SUBMITTED" && can("team:approve") && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/teams/${current.id}/approve`, {
                            method: "POST",
                            body: JSON.stringify({ decision: "APPROVE", comment: "审核通过" }),
                          }),
                        "审核通过。",
                      )
                    }
                  >
                    审核通过
                  </button>
                )}
                {current.status === "CONFIRMED" && can("team:approve") && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/teams/${current.id}/publish`, {
                            method: "POST",
                            body: JSON.stringify({ reason: "公示" }),
                          }),
                        "已公示。",
                      )
                    }
                  >
                    公示
                  </button>
                )}
              </div>
            </>
          )}
        </article>
      </div>
    </section>
  );
}