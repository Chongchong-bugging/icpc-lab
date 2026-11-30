import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type DimensionView = {
  dimensionId: string;
  dimensionCode: string;
  dimensionName: string;
  score?: number | null;
  level?: string | null;
  problemsDone?: number | null;
  contestBest?: number | null;
  manualScore?: number | null;
  evidence?: string | null;
};

type AbilityReport = {
  personId: string;
  personName?: string;
  termId?: string;
  termCode?: string;
  termName?: string;
  assessmentId?: string | null;
  periodStart?: string;
  periodEnd?: string;
  method?: string;
  status: string;
  overall?: number | null;
  assessedCount: number;
  warnings: string[];
  dimensions: DimensionView[];
};

type TermView = { id: string; code: string; name: string };
type MemberSummary = { personId: string; name: string; studentNo?: string };
type PageResponse<T> = { items: T[]; page: number; size: number; total: number };

const LEVEL_TEXT: Record<string, string> = { STRONG: "强", NORMAL: "中", WEAK: "弱" };
const statusText: Record<string, string> = {
  PREVIEW: "实时预览（未存档）",
  DRAFT: "草稿",
  CONFIRMED: "已确认",
};

export function AbilityPage() {
  const { can, me } = useAuth();
  const [terms, setTerms] = useState<TermView[]>([]);
  const [termId, setTermId] = useState("");
  const [report, setReport] = useState<AbilityReport | null>(null);
  const [personId, setPersonId] = useState("");
  const [keyword, setKeyword] = useState("");
  const [members, setMembers] = useState<MemberSummary[]>([]);
  const [periodStart, setPeriodStart] = useState("");
  const [periodEnd, setPeriodEnd] = useState("");
  const [method, setMethod] = useState("AUTO");
  const [manualScores, setManualScores] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const assessor = can("member:assess");

  const load = useCallback(
    async (targetTerm?: string) => {
      setError(null);
      try {
        const query = targetTerm ? `?termId=${targetTerm}` : "";
        const data = await api<AbilityReport>(`/api/v1/ability/me${query}`);
        setReport(data);
        setTermId(targetTerm ?? data.termId ?? "");
        if (!periodStart && data.periodStart) setPeriodStart(data.periodStart);
        if (!periodEnd && data.periodEnd) setPeriodEnd(data.periodEnd);
      } catch (e) {
        setError(errorText(e));
      }
    },
    [periodEnd, periodStart],
  );

  useEffect(() => {
    void (async () => {
      try {
        setTerms(await api<TermView[]>("/api/v1/org/terms"));
      } catch {
        /* 无组织权限时不阻塞 */
      }
      await load();
    })();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function loadMemberReport() {
    if (!personId) {
      setError("请先选择人员");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const query = termId ? `?termId=${termId}` : "";
      setReport(await api<AbilityReport>(`/api/v1/ability/persons/${personId}${query}`));
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function searchMembers() {
    try {
      const data = await api<PageResponse<MemberSummary>>(
        `/api/v1/members?keyword=${encodeURIComponent(keyword)}&page=0&size=20`,
      );
      setMembers(data.items);
      if (data.items.length === 1) setPersonId(data.items[0].personId);
    } catch (e) {
      setError(errorText(e));
    }
  }

  async function createAssessment() {
    if (!personId) {
      setError("请先选择人员");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const query = termId ? `?personId=${personId}&termId=${termId}` : `?personId=${personId}`;
      await api("/api/v1/ability/assessments" + query, {
        method: "POST",
        body: JSON.stringify({
          periodStart: periodStart || null,
          periodEnd: periodEnd || null,
          method,
          note: "按 FR-13 能力测评维度生成",
        }),
      });
      setNotice("测评草稿已生成，可补录人工分后确认。");
      await loadMemberReport();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function saveManual(dimensionId: string) {
    if (!report?.assessmentId) {
      setError("请先生成测评草稿");
      return;
    }
    const value = Number(manualScores[dimensionId]);
    if (Number.isNaN(value) || value < 0 || value > 100) {
      setError("人工分需在 0–100 之间");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/ability/assessments/${report.assessmentId}/scores/${dimensionId}`, {
        method: "PUT",
        body: JSON.stringify({ score: value, evidence: "人工评价（含题目/比赛/评价）" }),
      });
      setNotice("人工分已保存。");
      await loadMemberReport();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  async function confirm() {
    if (!report?.assessmentId) return;
    setBusy(true);
    setError(null);
    try {
      await api(`/api/v1/ability/assessments/${report.assessmentId}/confirm`, {
        method: "POST",
        body: JSON.stringify({ note: "测评结果已核实" }),
      });
      setNotice("测评已确认，之后不可再改写（历史不可改写）。");
      await loadMemberReport();
    } catch (e) {
      setError(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="page">
      <header className="header">
        <p className="eyebrow">FR-13 · 个人能力测评</p>
        <h2>能力多边形与证据</h2>
        <p className="muted">
          维度取顶层算法知识点；每个维度可追溯到已完成题目、比赛名次或人工评价，缺数据标为「未评估」。
        </p>
      </header>

      <article className="card">
        <div className="toolbar">
          <label className="field">
            <span>学期</span>
            <select value={termId} onChange={(e) => setTermId(e.target.value)}>
              <option value="">（最近一项）</option>
              {terms.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.name}（{t.code}）
                </option>
              ))}
            </select>
          </label>
          <button className="primary" onClick={() => void load(termId)} disabled={busy}>
            刷新我的能力
          </button>
          {assessor && (
            <>
              <label className="field">
                <span>查看他人</span>
                <input
                  value={keyword}
                  onChange={(e) => setKeyword(e.target.value)}
                  placeholder="姓名或学号"
                />
              </label>
              <button className="ghost" onClick={() => void searchMembers()} disabled={busy}>
                搜索人员
              </button>
              {members.length > 0 && (
                <select value={personId} onChange={(e) => setPersonId(e.target.value)}>
                  <option value="">选择人员</option>
                  {members.map((m) => (
                    <option key={m.personId} value={m.personId}>
                      {m.name}（{m.studentNo ?? "无学号"}）
                    </option>
                  ))}
                </select>
              )}
              <button className="ghost" onClick={() => void loadMemberReport()} disabled={busy || !personId}>
                查看其能力
              </button>
            </>
          )}
        </div>
        {error && <p className="error">{error}</p>}
        {notice && <p className="ok">{notice}</p>}
        {report && (
          <p className="muted small">
            对象：{report.personName ?? me?.displayName ?? "本人"} · 状态：
            {statusText[report.status] ?? report.status} · 周期：
            {report.periodStart ?? "—"} ~ {report.periodEnd ?? "—"} · 已评估维度 {report.assessedCount}/
            {report.dimensions.length}
            {report.overall != null ? ` · 综合 ${report.overall}` : ""}
          </p>
        )}
        {report?.warnings?.length ? (
          <ul className="small muted">
            {report.warnings.map((w) => (
              <li key={w}>{w}</li>
            ))}
          </ul>
        ) : null}
      </article>

      {assessor && (
        <article className="card">
          <h3>测评记录（导师 / 部长）</h3>
          <div className="toolbar">
            <label className="field">
              <span>周期开始</span>
              <input type="date" value={periodStart} onChange={(e) => setPeriodStart(e.target.value)} />
            </label>
            <label className="field">
              <span>周期结束</span>
              <input type="date" value={periodEnd} onChange={(e) => setPeriodEnd(e.target.value)} />
            </label>
            <label className="field">
              <span>方式</span>
              <select value={method} onChange={(e) => setMethod(e.target.value)}>
                <option value="AUTO">自动统计数据</option>
                <option value="MANUAL">人工评价</option>
                <option value="MIXED">自动 + 人工</option>
              </select>
            </label>
            <button className="primary" onClick={() => void createAssessment()} disabled={busy || !personId}>
              生成测评草稿
            </button>
            <button className="ghost" onClick={() => void confirm()} disabled={busy || !report?.assessmentId}>
              确认测评（冻结）
            </button>
          </div>
        </article>
      )}

      <article className="card">
        <h3>维度明细</h3>
        {!report && <p className="muted">暂无数据。</p>}
        {report && (
          <table>
            <thead>
              <tr>
                <th>维度</th>
                <th>得分</th>
                <th>等级</th>
                <th>完成题目</th>
                <th>最佳名次</th>
                <th>人工分</th>
                <th>证据</th>
                {assessor && <th>录入人工分</th>}
              </tr>
            </thead>
            <tbody>
              {report.dimensions.map((d) => (
                <tr key={d.dimensionId}>
                  <td>{d.dimensionName}</td>
                  <td>{d.score ?? "未评估"}</td>
                  <td>{d.level ? (LEVEL_TEXT[d.level] ?? d.level) : "—"}</td>
                  <td>{d.problemsDone ?? 0}</td>
                  <td>{d.contestBest ?? "—"}</td>
                  <td>{d.manualScore ?? "—"}</td>
                  <td className="small muted">{d.evidence ?? "—"}</td>
                  {assessor && (
                    <td>
                      <input
                        value={manualScores[d.dimensionId] ?? ""}
                        onChange={(e) => setManualScores({ ...manualScores, [d.dimensionId]: e.target.value })}
                        placeholder="0-100"
                        inputMode="numeric"
                      />
                      <button
                        className="ghost"
                        onClick={() => void saveManual(d.dimensionId)}
                        disabled={busy || !report.assessmentId}
                      >
                        保存
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </article>
    </div>
  );
}