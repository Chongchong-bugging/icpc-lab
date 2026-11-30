import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type TermView = { id: string; code: string; name: string };
type EvaluationView = {
  id: string;
  personId: string;
  termId: string;
  potentialLevel: string;
  comment?: string;
  evaluatorPersonId: string;
  evaluatorDepartment?: string;
  createdAt?: string;
};
type EntryView = {
  id: string;
  personId: string;
  personName?: string;
  rankNo?: number | null;
  score?: number | null;
  selected: boolean;
};
type SelectionView = {
  id: string;
  termId: string;
  name: string;
  heldOn?: string;
  note?: string;
  entries: EntryView[];
};
type DevelopmentView = {
  id: string;
  personId: string;
  termId: string;
  department?: string;
  category: string;
  content: string;
  recordDate?: string;
};

const LEVEL_TEXT: Record<string, string> = { HIGH: "高潜力", NORMAL: "正常", LOW: "需补强" };
const CATEGORY_TEXT: Record<string, string> = {
  PROJECT: "项目",
  SERVICE: "服务",
  CONTRIBUTION: "贡献",
  OTHER: "其他",
};

export function NewbieProfilePage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<TermView[]>([]);
  const [termId, setTermId] = useState("");
  const [personId, setPersonId] = useState("");
  const [evaluations, setEvaluations] = useState<EvaluationView[]>([]);
  const [level, setLevel] = useState("NORMAL");
  const [comment, setComment] = useState("");
  const [department, setDepartment] = useState("培训部");

  const [selections, setSelections] = useState<SelectionView[]>([]);
  const [selectionName, setSelectionName] = useState("");
  const [entryPersonId, setEntryPersonId] = useState("");
  const [entryRank, setEntryRank] = useState("");
  const [activeSelection, setActiveSelection] = useState<SelectionView | null>(null);

  const [developments, setDevelopments] = useState<DevelopmentView[]>([]);
  const [devCategory, setDevCategory] = useState("PROJECT");
  const [devDepartment, setDevDepartment] = useState("开发部");
  const [devContent, setDevContent] = useState("");

  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const canManage = can("member:assess");
  const canConfirm = can("member:write");

  const loadProfile = useCallback(async () => {
    if (!personId) return;
    const query = termId ? `?termId=${termId}` : "";
    try {
      const potential = await api<{ evaluations: EvaluationView[] }>(
        `/api/v1/newbies/${personId}/potential${query}`,
      );
      setEvaluations(potential.evaluations ?? []);
      setDevelopments(await api<DevelopmentView[]>(`/api/v1/newbies/${personId}/developments${query}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, [personId, termId]);

  const loadSelections = useCallback(async () => {
    try {
      setSelections(await api<SelectionView[]>(`/api/v1/newbie-selections${termId ? `?termId=${termId}` : ""}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, [termId]);

  useEffect(() => {
    void (async () => {
      try {
        setTerms(await api<TermView[]>("/api/v1/org/terms"));
      } catch {
        /* 忽略 */
      }
      await loadSelections();
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function saveEvaluation() {
    if (!personId || !termId) {
      setError("请填写新生 personId 与学期");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api(`/api/v1/newbies/${personId}/evaluations`, {
        method: "POST",
        body: JSON.stringify({ termId, potentialLevel: level, comment, department }),
      });
      setNotice("潜力评价已记录（同一评价人同学期只能评价一次）。");
      setComment("");
      await loadProfile();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function createSelection() {
    if (!termId || !selectionName.trim()) {
      setError("请填写学期与选拔名称");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api("/api/v1/newbie-selections", {
        method: "POST",
        body: JSON.stringify({
          termId,
          name: selectionName,
          heldOn: new Date().toISOString().slice(0, 10),
          note: "新生内部选拔赛（BR-08）",
        }),
      });
      setNotice("选拔已创建，可录入参赛新生。");
      setSelectionName("");
      await loadSelections();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function addEntry() {
    if (!activeSelection || !entryPersonId) {
      setError("请选择选拔与新生");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const updated = await api<SelectionView>(`/api/v1/newbie-selections/${activeSelection.id}/entries`, {
        method: "POST",
        body: JSON.stringify({
          personId: entryPersonId,
          rankNo: entryRank ? Number(entryRank) : null,
          score: null,
          note: "选拔成绩",
        }),
      });
      setActiveSelection(updated);
      setEntryPersonId("");
      setEntryRank("");
      await loadSelections();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function confirmSelection() {
    if (!activeSelection) return;
    setBusy(true);
    setError(null);
    try {
      const updated = await api<SelectionView>(`/api/v1/newbie-selections/${activeSelection.id}/confirm`, {
        method: "POST",
        body: JSON.stringify({ applyRecommended: true, note: "按 BR-08 建议名额（约 15 人，可说明调整）" }),
      });
      setActiveSelection(updated);
      setNotice("选拔已确认，推荐名单已标记。");
      await loadSelections();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function addDevelopment() {
    if (!personId || !termId || !devContent.trim()) {
      setError("请填写新生、学期与发展记录内容");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/newbies/${personId}/developments`, {
        method: "POST",
        body: JSON.stringify({
          termId,
          department: devDepartment,
          category: devCategory,
          content: devContent,
          recordDate: new Date().toISOString().slice(0, 10),
        }),
      });
      setDevContent("");
      setNotice("发展记录已登记（非竞赛发展同样留痕）。");
      await loadProfile();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="page">
      <header className="header">
        <p className="eyebrow">FR-16 / FR-17 · 新生综合评价与选拔</p>
        <h2>潜力档案、内部选拔与非竞赛发展</h2>
        <p className="muted">
          潜力评价按评价人留痕；内部选拔按名次推荐（BR-08 约 15 人为参考，可说明调整）；发展记录覆盖开发部与办公室。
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
          <label className="field">
            <span>新生 personId</span>
            <input value={personId} onChange={(e) => setPersonId(e.target.value)} />
          </label>
          <button className="ghost" onClick={() => void loadProfile()} disabled={busy || !personId}>
            加载档案
          </button>
        </div>
        {error && <p className="error">{error}</p>}
        {notice && <p className="ok">{notice}</p>}
      </article>

      {canManage && (
        <article className="card">
          <h3>潜力评价</h3>
          <div className="toolbar">
            <label className="field">
              <span>潜力等级</span>
              <select value={level} onChange={(e) => setLevel(e.target.value)}>
                {Object.entries(LEVEL_TEXT).map(([key, label]) => (
                  <option key={key} value={key}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>评价部门</span>
              <select value={department} onChange={(e) => setDepartment(e.target.value)}>
                <option value="培训部">培训部</option>
                <option value="开发部">开发部</option>
                <option value="办公室">办公室</option>
              </select>
            </label>
            <label className="field">
              <span>评语</span>
              <input value={comment} onChange={(e) => setComment(e.target.value)} placeholder="结合平时表现与比赛成绩" />
            </label>
            <button className="primary" onClick={() => void saveEvaluation()} disabled={busy}>
              提交评价
            </button>
          </div>
          <ul className="small">
            {evaluations.map((e) => (
              <li key={e.id}>
                {LEVEL_TEXT[e.potentialLevel] ?? e.potentialLevel} · {e.evaluatorDepartment ?? "—"} ·{" "}
                {e.comment ?? "无评语"} · {e.createdAt ?? ""}
              </li>
            ))}
            {evaluations.length === 0 && <li className="muted">暂无评价。</li>}
          </ul>
        </article>
      )}

      <article className="card">
        <h3>内部选拔</h3>
        {canManage && (
          <div className="toolbar">
            <label className="field">
              <span>名称</span>
              <input value={selectionName} onChange={(e) => setSelectionName(e.target.value)} placeholder="如：第一学期选拔赛" />
            </label>
            <button className="primary" onClick={() => void createSelection()} disabled={busy}>
              创建选拔
            </button>
          </div>
        )}
        <table>
          <thead>
            <tr>
              <th>选拔</th>
              <th>日期</th>
              <th>参赛人数</th>
              <th>已入选</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {selections.map((s) => (
              <tr key={s.id}>
                <td>{s.name}</td>
                <td className="small muted">{s.heldOn ?? "—"}</td>
                <td>{s.entries.length}</td>
                <td>{s.entries.filter((e) => e.selected).length}</td>
                <td>
                  <button className="ghost" onClick={() => setActiveSelection(s)} disabled={busy}>
                    明细
                  </button>
                </td>
              </tr>
            ))}
            {selections.length === 0 && (
              <tr>
                <td colSpan={5} className="muted">
                  暂无选拔。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </article>

      {activeSelection && (
        <article className="card">
          <h3>{activeSelection.name} · 参赛与推荐</h3>
          {canManage && (
            <div className="toolbar">
              <label className="field">
                <span>新生 personId</span>
                <input value={entryPersonId} onChange={(e) => setEntryPersonId(e.target.value)} />
              </label>
              <label className="field">
                <span>名次</span>
                <input value={entryRank} onChange={(e) => setEntryRank(e.target.value)} inputMode="numeric" />
              </label>
              <button className="ghost" onClick={() => void addEntry()} disabled={busy || !entryPersonId}>
                录入参赛
              </button>
              {canConfirm && (
                <button className="primary" onClick={() => void confirmSelection()} disabled={busy}>
                  确认并推荐前 15 名
                </button>
              )}
            </div>
          )}
          <table>
            <thead>
              <tr>
                <th>名次</th>
                <th>新生</th>
                <th>成绩</th>
                <th>入选</th>
              </tr>
            </thead>
            <tbody>
              {activeSelection.entries.map((e) => (
                <tr key={e.id}>
                  <td>{e.rankNo ?? "—"}</td>
                  <td>{e.personName ?? e.personId}</td>
                  <td>{e.score ?? "—"}</td>
                  <td>{e.selected ? "推荐" : "—"}</td>
                </tr>
              ))}
              {activeSelection.entries.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    暂无参赛记录。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
      )}

      <article className="card">
        <h3>非竞赛发展记录</h3>
        {canManage && (
          <div className="toolbar">
            <label className="field">
              <span>部门</span>
              <select value={devDepartment} onChange={(e) => setDevDepartment(e.target.value)}>
                <option value="开发部">开发部</option>
                <option value="办公室">办公室</option>
              </select>
            </label>
            <label className="field">
              <span>类别</span>
              <select value={devCategory} onChange={(e) => setDevCategory(e.target.value)}>
                {Object.entries(CATEGORY_TEXT).map(([key, label]) => (
                  <option key={key} value={key}>
                    {label}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>内容</span>
              <input value={devContent} onChange={(e) => setDevContent(e.target.value)} />
            </label>
            <button className="primary" onClick={() => void addDevelopment()} disabled={busy}>
              登记记录
            </button>
          </div>
        )}
        <ul className="small">
          {developments.map((d) => (
            <li key={d.id}>
              {d.recordDate ?? ""} · {d.department ?? "—"} · {CATEGORY_TEXT[d.category] ?? d.category} · {d.content}
            </li>
          ))}
          {developments.length === 0 && <li className="muted">暂无发展记录。</li>}
        </ul>
      </article>
    </div>
  );
}