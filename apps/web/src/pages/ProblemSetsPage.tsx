import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Term = { id: string; name: string };
type Item = { problemId: string; problemCode: string; problemTitle: string; sortOrder: number };
type Assignment = { id: string; targetType: string; targetId: string; targetName: string; note: string | null };
type ProblemSet = {
  id: string;
  termId: string;
  name: string;
  description: string | null;
  status: string;
  versionNo: number;
  publishedAt: string | null;
  items: Item[];
  assignments: Assignment[];
};
type Version = { versionNo: number; reason: string; createdAt: string };
type Problem = { id: string; code: string; title: string; active: boolean };

/** FR-08 题单与训练资料：按个人/指导小组/队伍分配，发布后冻结并保留版本。 */
export function ProblemSetsPage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [sets, setSets] = useState<ProblemSet[]>([]);
  const [problems, setProblems] = useState<Problem[]>([]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [versions, setVersions] = useState<Version[]>([]);
  const [versionSetId, setVersionSetId] = useState("");
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [assignType, setAssignType] = useState("TEAM");
  const [assignId, setAssignId] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const writable = can("problem:write");

  const load = useCallback(async () => {
    try {
      const query = termId ? `?termId=${termId}` : "";
      const [setRows, problemRows] = await Promise.all([
        api<ProblemSet[]>(`/api/v1/problem-sets${query}`),
        api<{ items: Problem[] }>("/api/v1/problems?active=true&page=0&size=50"),
      ]);
      setSets(setRows);
      setProblems(problemRows.items);
      setError(null);
    } catch (ex) {
      setError(errorText(ex));
    }
  }, [termId]);

  useEffect(() => {
    void (async () => {
      try {
        const rows = await api<Term[]>("/api/v1/org/terms");
        setTerms(rows);
        if (rows.length > 0) setTermId((current) => current || rows[0].id);
      } catch (ex) {
        setError(errorText(ex));
      }
    })();
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(action: () => Promise<unknown>, message: string) {
    setBusy(true);
    try {
      await action();
      setNotice(message);
      await load();
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  function toggle(problemId: string) {
    setSelected((current) => {
      const next = new Set(current);
      if (next.has(problemId)) {
        next.delete(problemId);
      } else {
        next.add(problemId);
      }
      return next;
    });
  }

  return (
    <section>
      <header className="page-header">
        <div>
          <p className="eyebrow">P1-4 · FR-08</p>
          <h1>题单与资料</h1>
        </div>
        <div className="toolbar">
          <select value={termId} onChange={(event) => setTermId(event.target.value)}>
            <option value="">选择学期</option>
            {terms.map((term) => (
              <option key={term.id} value={term.id}>
                {term.name}
              </option>
            ))}
          </select>
          <button type="button" className="ghost" disabled={busy} onClick={() => void load()}>
            刷新
          </button>
        </div>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {writable && (
        <article className="card">
          <h3>新建题单（草稿 → 发布冻结）</h3>
          <div className="grid">
            <label className="field">
              名称
              <input value={name} onChange={(event) => setName(event.target.value)} placeholder="如：暑假基础题单" />
            </label>
            <label className="field">
              说明
              <input
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                placeholder="训练思路或资料链接"
              />
            </label>
          </div>
          <p className="muted">勾选题目组成题单（已选 {selected.size} 题）</p>
          <div className="endpoints">
            {problems.map((problem) => (
              <label key={problem.id} className="small">
                <input
                  type="checkbox"
                  checked={selected.has(problem.id)}
                  onChange={() => toggle(problem.id)}
                />
                {` `}
                {problem.code} {problem.title}
              </label>
            ))}
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !termId || !name.trim() || selected.size === 0}
            onClick={() =>
              void act(
                async () => {
                  await api("/api/v1/problem-sets", {
                    method: "POST",
                    body: JSON.stringify({
                      termId,
                      name: name.trim(),
                      description: description.trim() || null,
                      problemIds: [...selected],
                    }),
                  });
                  setSelected(new Set());
                  setName("");
                  setDescription("");
                },
                "题单已创建（草稿）。",
              )
            }
          >
            创建题单
          </button>
        </article>
      )}

      <article className="card">
        <h3>题单列表</h3>
        <table>
          <thead>
            <tr>
              <th>名称</th>
              <th>状态</th>
              <th>题目数</th>
              <th>分配对象</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {sets.map((set) => (
              <tr key={set.id}>
                <td>
                  {set.name}
                  <div className="muted small">{set.description ?? ""}</div>
                </td>
                <td>{set.status === "PUBLISHED" ? "已发布" : set.status === "ARCHIVED" ? "已归档" : "草稿"}</td>
                <td>{set.items.length}</td>
                <td>
                  {set.assignments.length === 0
                    ? "—"
                    : set.assignments.map((item) => `${item.targetType}:${item.targetName}`).join("；")}
                </td>
                <td>
                  {writable && set.status === "DRAFT" && (
                    <button
                      type="button"
                      className="ghost"
                      disabled={busy}
                      onClick={() =>
                        void act(
                          () =>
                            api(`/api/v1/problem-sets/${set.id}/publish`, {
                              method: "POST",
                              body: JSON.stringify({ reason: "发布题单（FR-08 保留已发布版本）" }),
                            }),
                          "题单已发布。",
                        )
                      }
                    >
                      发布
                    </button>
                  )}
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy}
                    onClick={() =>
                      void act(async () => {
                        const rows = await api<Version[]>(`/api/v1/problem-sets/${set.id}/versions`);
                        setVersions(rows);
                        setVersionSetId(set.id);
                      }, "已加载版本历史。")
                    }
                  >
                    版本
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      {writable && (
        <article className="card">
          <h3>分配题单</h3>
          <div className="toolbar">
            <select value={assignType} onChange={(event) => setAssignType(event.target.value)}>
              <option value="TEAM">队伍</option>
              <option value="PERSON">个人</option>
              <option value="GROUP">指导小组</option>
            </select>
            <input
              placeholder="对象 ID（队伍/个人/小组）"
              value={assignId}
              onChange={(event) => setAssignId(event.target.value)}
            />
            <select
              value={versionSetId}
              onChange={(event) => setVersionSetId(event.target.value)}
              aria-label="目标题单"
            >
              <option value="">选择题单</option>
              {sets.map((set) => (
                <option key={set.id} value={set.id}>
                  {set.name}
                </option>
              ))}
            </select>
            <button
              type="button"
              className="ghost"
              disabled={busy || !assignId.trim() || !versionSetId}
              onClick={() =>
                void act(
                  () =>
                    api(`/api/v1/problem-sets/${versionSetId}/assignments`, {
                      method: "POST",
                      body: JSON.stringify({ targetType: assignType, targetId: assignId.trim() }),
                    }),
                  "题单已分配。",
                )
              }
            >
              分配
            </button>
          </div>
        </article>
      )}

      {versions.length > 0 && (
        <article className="card">
          <h3>版本历史</h3>
          <table>
            <thead>
              <tr>
                <th>版本</th>
                <th>原因</th>
                <th>时间</th>
              </tr>
            </thead>
            <tbody>
              {versions.map((row) => (
                <tr key={row.versionNo}>
                  <td>v{row.versionNo}</td>
                  <td>{row.reason}</td>
                  <td>{new Date(row.createdAt).toLocaleString("zh-CN")}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}
    </section>
  );
}