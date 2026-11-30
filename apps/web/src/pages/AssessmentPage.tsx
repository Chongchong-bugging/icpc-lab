import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type TermView = { id: string; code: string; name: string };
type SemesterView = { id: string; code: string; name: string; termId: string };
type RuleView = {
  id: string;
  termId: string;
  name: string;
  versionNo: number;
  ruleJson: string;
  status: string;
  publishedAt?: string;
  createdAt: string;
};
type ResultView = {
  id: string;
  personId: string;
  personName?: string;
  tasksDone: number;
  tasksTotal: number;
  attendanceRate?: number | null;
  contestPoints?: number | null;
  score?: number | null;
  level?: string | null;
  suggestion?: string | null;
};
type RunView = {
  id: string;
  ruleId: string;
  ruleName?: string;
  ruleVersion: number;
  semesterId: string;
  periodType: string;
  periodStart: string;
  periodEnd: string;
  status: string;
  resultCount: number;
  generatedAt?: string;
  confirmedAt?: string;
};
type RunDetail = { run: RunView; results: ResultView[] };

const RULE_TEMPLATE = `{
  "weights": { "attendance": 0.4, "tasks": 0.4, "contest": 0.2 },
  "thresholds": { "excellent": 85, "good": 70, "qualified": 60 },
  "observingBelow": 50
}`;

const LEVEL_TEXT: Record<string, string> = {
  EXCELLENT: "优秀",
  GOOD: "良好",
  QUALIFIED: "合格",
  OBSERVING: "观察",
  FAILED: "未达标",
};

export function AssessmentPage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<TermView[]>([]);
  const [semesters, setSemesters] = useState<SemesterView[]>([]);
  const [termId, setTermId] = useState("");
  const [rules, setRules] = useState<RuleView[]>([]);
  const [semesterId, setSemesterId] = useState("");
  const [runs, setRuns] = useState<RunView[]>([]);
  const [detail, setDetail] = useState<RunDetail | null>(null);
  const [name, setName] = useState("");
  const [ruleJson, setRuleJson] = useState(RULE_TEMPLATE);
  const [newVersion, setNewVersion] = useState(false);
  const [periodType, setPeriodType] = useState("SEMESTER");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const canManage = can("member:assess");
  const canConfirm = can("member:write");

  const loadRules = useCallback(async (target: string) => {
    try {
      setRules(await api<RuleView[]>(`/api/v1/assessment/rules${target ? `?termId=${target}` : ""}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, []);

  const loadRuns = useCallback(async (target: string) => {
    if (!target) {
      setRuns([]);
      return;
    }
    try {
      setRuns(await api<RunView[]>(`/api/v1/assessment/runs?semesterId=${target}`));
    } catch (e) {
      setError(errorText(e));
    }
  }, []);

  useEffect(() => {
    void (async () => {
      try {
        setTerms(await api<TermView[]>("/api/v1/org/terms"));
      } catch {
        /* 无权限时不影响他人查看 */
      }
    })();
  }, []);

  useEffect(() => {
    void loadRules(termId);
  }, [termId, loadRules]);

  useEffect(() => {
    void (async () => {
      try {
        const list = await api<SemesterView[]>(
          `/api/v1/org/semesters${termId ? `?termId=${termId}` : ""}`,
        );
        setSemesters(list);
        if (list.length > 0 && !list.some((s) => s.id === semesterId)) {
          setSemesterId(list[0].id);
        }
      } catch {
        /* 忽略 */
      }
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [termId]);

  useEffect(() => {
    void loadRuns(semesterId);
  }, [semesterId, loadRuns]);

  async function createRule() {
    if (!termId) {
      setError("请先选择学期");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await api("/api/v1/assessment/rules", {
        method: "POST",
        body: JSON.stringify({
          termId,
          name,
          ruleJson,
          newVersion,
          reason: "按 FR-14 考核规则口径制定",
        }),
      });
      setNotice("规则已创建（草稿）。发布后不可修改，需改请创建新版本。");
      setName("");
      await loadRules(termId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function publish(id: string) {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/assessment/rules/${id}/publish`, {
        method: "POST",
        body: JSON.stringify({ reason: "部长确认发布" }),
      });
      setNotice("规则已发布（只读）。");
      await loadRules(termId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function generate(ruleId: string) {
    if (!semesterId) {
      setError("请先选择学期（semester）");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const created = await api<RunDetail>(
        `/api/v1/assessment/runs?ruleId=${ruleId}&semesterId=${semesterId}&periodType=${periodType}`,
        { method: "POST", body: JSON.stringify({ note: "生成考核结果（草稿）" }) },
      );
      setDetail(created);
      setNotice(`已生成 ${created.run.resultCount} 条考核结果，待有权人员确认。`);
      await loadRuns(semesterId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function confirm(id: string) {
    setBusy(true);
    setError(null);
    try {
      const confirmed = await api<RunDetail>(`/api/v1/assessment/runs/${id}/confirm`, {
        method: "POST",
        body: JSON.stringify({ note: "正式结果已确认" }),
      });
      setDetail(confirmed);
      setNotice("考核结果已确认（不可再改写）。");
      await loadRuns(semesterId);
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function openRun(id: string) {
    try {
      setDetail(await api<RunDetail>(`/api/v1/assessment/runs/${id}`));
    } catch (e) {
      setError(errorText(e));
    }
  }

  return (
    <div className="page">
      <header className="header">
        <p className="eyebrow">FR-14 · 考核与评优</p>
        <h2>月度 / 学期考核</h2>
        <p className="muted">
          考核规则按版本留痕，发布后只读；运行结果保留原始指标与规则版本，正式结果需有权人员确认。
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
          <button className="ghost" onClick={() => void loadRules(termId)} disabled={busy}>
            刷新规则
          </button>
        </div>
        {error && <p className="error">{error}</p>}
        {notice && <p className="ok">{notice}</p>}
        <table>
          <thead>
            <tr>
              <th>规则</th>
              <th>版本</th>
              <th>状态</th>
              <th>发布时间</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {rules.map((r) => (
              <tr key={r.id}>
                <td>{r.name}</td>
                <td>v{r.versionNo}</td>
                <td>{r.status === "PUBLISHED" ? "已发布" : r.status === "DRAFT" ? "草稿" : "已归档"}</td>
                <td className="small muted">{r.publishedAt ?? "—"}</td>
                <td>
                  {canManage && r.status === "DRAFT" && (
                    <button className="ghost" onClick={() => void publish(r.id)} disabled={busy}>
                      发布
                    </button>
                  )}
                  {canManage && r.status === "PUBLISHED" && (
                    <button className="ghost" onClick={() => void generate(r.id)} disabled={busy}>
                      运行考核
                    </button>
                  )}
                </td>
              </tr>
            ))}
            {rules.length === 0 && (
              <tr>
                <td colSpan={5} className="muted">
                  暂无考核规则。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </article>

      {canManage && (
        <article className="card">
          <h3>新建规则（草稿）</h3>
          <div className="toolbar">
            <label className="field">
              <span>名称</span>
              <input value={name} onChange={(e) => setName(e.target.value)} placeholder="如：2026 秋学期考核规则" />
            </label>
            <label className="field">
              <span>版本</span>
              <select value={newVersion ? "new" : "first"} onChange={(e) => setNewVersion(e.target.value === "new")}>
                <option value="first">首版</option>
                <option value="new">新版本（同名递增）</option>
              </select>
            </label>
            <button className="primary" onClick={() => void createRule()} disabled={busy || !name.trim()}>
              创建规则
            </button>
          </div>
          <label className="field">
            <span>规则 JSON（权重合计需为 1，阈值依次递减）</span>
            <textarea rows={8} value={ruleJson} onChange={(e) => setRuleJson(e.target.value)} />
          </label>
        </article>
      )}

      <article className="card">
        <div className="toolbar">
          <label className="field">
            <span>考核学期</span>
            <select value={semesterId} onChange={(e) => setSemesterId(e.target.value)}>
              <option value="">选择学期</option>
              {semesters.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}（{s.code}）
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            <span>周期类型</span>
            <select value={periodType} onChange={(e) => setPeriodType(e.target.value)}>
              <option value="SEMESTER">学期</option>
              <option value="MONTHLY">月度</option>
            </select>
          </label>
          <button className="ghost" onClick={() => void loadRuns(semesterId)} disabled={busy}>
            刷新运行
          </button>
        </div>
        <table>
          <thead>
            <tr>
              <th>规则</th>
              <th>周期</th>
              <th>状态</th>
              <th>人数</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {runs.map((run) => (
              <tr key={run.id}>
                <td>
                  {run.ruleName ?? run.ruleId}（v{run.ruleVersion}）
                </td>
                <td className="small muted">
                  {run.periodStart} ~ {run.periodEnd}
                </td>
                <td>{run.status === "CONFIRMED" ? "已确认" : "草稿"}</td>
                <td>{run.resultCount}</td>
                <td>
                  <button className="ghost" onClick={() => void openRun(run.id)} disabled={busy}>
                    查看
                  </button>
                  {canConfirm && run.status === "DRAFT" && (
                    <button className="ghost" onClick={() => void confirm(run.id)} disabled={busy}>
                      确认
                    </button>
                  )}
                </td>
              </tr>
            ))}
            {runs.length === 0 && (
              <tr>
                <td colSpan={5} className="muted">
                  暂无考核运行。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </article>

      {detail && (
        <article className="card">
          <h3>
            结果明细 · {detail.run.ruleName ?? detail.run.ruleId}（v{detail.run.ruleVersion}）
          </h3>
          <table>
            <thead>
              <tr>
                <th>人员</th>
                <th>任务</th>
                <th>出勤率</th>
                <th>竞赛分</th>
                <th>总分</th>
                <th>等级</th>
                <th>处理建议</th>
              </tr>
            </thead>
            <tbody>
              {detail.results.map((r) => (
                <tr key={r.id}>
                  <td>{r.personName ?? r.personId}</td>
                  <td>
                    {r.tasksDone}/{r.tasksTotal}
                  </td>
                  <td>{r.attendanceRate ?? "—"}</td>
                  <td>{r.contestPoints ?? "—"}</td>
                  <td>{r.score ?? "—"}</td>
                  <td>{r.level ? (LEVEL_TEXT[r.level] ?? r.level) : "—"}</td>
                  <td className="small muted">{r.suggestion ?? "—"}</td>
                </tr>
              ))}
              {detail.results.length === 0 && (
                <tr>
                  <td colSpan={7} className="muted">
                    该周期暂无人员数据（考核按当前在册会员生成）。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
      )}
    </div>
  );
}