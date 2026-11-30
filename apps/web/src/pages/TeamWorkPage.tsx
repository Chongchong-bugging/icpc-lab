import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Team = { id: string; name: string; status: string; memberCount: number; seasonTermId?: string };
type Member = { id: string; personId: string; personName?: string; leftAt?: string };
type Category = { id: string; code: string; name: string };
type Division = { id: string; personId: string; personName: string; categoryId: string; categoryName: string; note: string | null };
type Progress = {
  personId: string;
  personName: string;
  assigned: number;
  completed: number;
  rate: number | null;
  categories: string[];
  warnings: string[];
};
type Report = {
  teamId: string;
  teamName: string;
  memberCount: number;
  assigned: number;
  completed: number;
  rate: number | null;
  divisionComplete: boolean;
  warnings: string[];
  members: Progress[];
};
type Mock = {
  id: string;
  teamId: string;
  teamName: string;
  name: string;
  heldAt: string;
  completed: boolean;
  fullMatch: boolean;
  formationNote: string | null;
  scoreSummary: string | null;
  reviewNote: string | null;
  meetingNote: string | null;
  analysisNote: string | null;
  checklist: Record<string, boolean>;
  formationSize: number;
};

/** FR-20 团队分工与能力报告 / FR-22 团队模拟赛（阵容、会议、复盘、检查清单）。 */
export function TeamWorkPage() {
  const { can } = useAuth();
  const [teams, setTeams] = useState<Team[]>([]);
  const [teamId, setTeamId] = useState("");
  const [members, setMembers] = useState<Member[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [divisions, setDivisions] = useState<Division[]>([]);
  const [report, setReport] = useState<Report | null>(null);
  const [mocks, setMocks] = useState<Mock[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [divisionPerson, setDivisionPerson] = useState("");
  const [divisionCategories, setDivisionCategories] = useState<Set<string>>(new Set());
  const [mockName, setMockName] = useState("");
  const [mockHeldAt, setMockHeldAt] = useState("");
  const [fullMatch, setFullMatch] = useState(true);
  const [checklist, setChecklist] = useState({ rules: true, roster: true, environment: true, review: false });
  const [reviewNote, setReviewNote] = useState("");

  const manager = can("team:manage");
  const writer = can("contest:write");

  useEffect(() => {
    void (async () => {
      try {
        const teamPage = await api<{ items: Team[] }>("/api/v1/teams?page=0&size=50");
        setTeams(teamPage.items);
        if (teamPage.items.length > 0) setTeamId((current) => current || teamPage.items[0].id);
        const rows = await api<Category[]>("/api/v1/algorithm-categories?includeInactive=false");
        setCategories(rows);
      } catch (ex) {
        setError(errorText(ex));
      }
    })();
  }, []);

  const load = useCallback(async () => {
    if (!teamId) return;
    try {
      const [memberRows, divisionRows, reportRow, mockRows] = await Promise.all([
        api<Member[]>(`/api/v1/teams/${teamId}/members`),
        api<Division[]>(`/api/v1/teams/${teamId}/divisions`),
        api<Report>(`/api/v1/teams/${teamId}/report`),
        api<Mock[]>("/api/v1/team-mock-sessions"),
      ]);
      setMembers(memberRows.filter((row) => !row.leftAt));
      setDivisions(divisionRows);
      setReport(reportRow);
      setMocks(mockRows.filter((row) => row.teamId === teamId));
      setError(null);
    } catch (ex) {
      setError(errorText(ex));
    }
  }, [teamId]);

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

  function toggleCategory(categoryId: string) {
    setDivisionCategories((current) => {
      const next = new Set(current);
      if (next.has(categoryId)) {
        next.delete(categoryId);
      } else {
        next.add(categoryId);
      }
      return next;
    });
  }

  return (
    <section>
      <header className="page-header">
        <div>
          <p className="eyebrow">P1-4 · FR-20 / FR-22</p>
          <h1>团队协作</h1>
        </div>
        <div className="toolbar">
          <select value={teamId} onChange={(event) => setTeamId(event.target.value)}>
            <option value="">选择队伍</option>
            {teams.map((team) => (
              <option key={team.id} value={team.id}>
                {team.name}（{team.memberCount} 人）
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

      {report && (
        <article className="card">
          <h3>团队能力报告</h3>
          <p className="muted">
            成员 {report.memberCount} 人 · 任务 {report.completed}/{report.assigned} · 完成率{" "}
            {report.rate === null ? "—" : `${Math.round(report.rate * 100)}%`} · 分工
            {report.divisionComplete ? "已覆盖" : "未覆盖"}
          </p>
          {report.warnings.map((warning) => (
            <p key={warning} className="muted small">
              ⚠ {warning}
            </p>
          ))}
          <table>
            <thead>
              <tr>
                <th>成员</th>
                <th>任务完成</th>
                <th>完成率</th>
                <th>负责知识点</th>
                <th>提示</th>
              </tr>
            </thead>
            <tbody>
              {report.members.map((member) => (
                <tr key={member.personId}>
                  <td>{member.personName}</td>
                  <td>
                    {member.completed}/{member.assigned}
                  </td>
                  <td>{member.rate === null ? "—" : `${Math.round(member.rate * 100)}%`}</td>
                  <td>{member.categories.length === 0 ? "未分工" : member.categories.join("、")}</td>
                  <td className="small">{member.warnings.join("；")}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}

      <article className="card">
        <h3>知识点分工</h3>
        {divisions.length === 0 ? (
          <p className="muted">尚未分工。</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>成员</th>
                <th>知识点</th>
                <th>说明</th>
              </tr>
            </thead>
            <tbody>
              {divisions.map((division) => (
                <tr key={division.id}>
                  <td>{division.personName}</td>
                  <td>{division.categoryName}</td>
                  <td className="small">{division.note ?? ""}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {manager && (
          <div className="grid">
            <label className="field">
              成员
              <select value={divisionPerson} onChange={(event) => setDivisionPerson(event.target.value)}>
                <option value="">选择成员</option>
                {members.map((member) => (
                  <option key={member.personId} value={member.personId}>
                    {member.personName ?? member.personId}
                  </option>
                ))}
              </select>
            </label>
            <div className="field">
              知识点
              <div className="endpoints">
                {categories.map((category) => (
                  <label key={category.id} className="small">
                    <input
                      type="checkbox"
                      checked={divisionCategories.has(category.id)}
                      onChange={() => toggleCategory(category.id)}
                    />
                    {` `}
                    {category.name}
                  </label>
                ))}
              </div>
            </div>
          </div>
        )}
        {manager && (
          <button
            type="button"
            className="primary"
            disabled={busy || !divisionPerson || divisionCategories.size === 0}
            onClick={() =>
              void act(
                () =>
                  api(`/api/v1/teams/${teamId}/divisions`, {
                    method: "POST",
                    body: JSON.stringify({
                      personId: divisionPerson,
                      categoryIds: [...divisionCategories],
                      note: "团队知识点分工（FR-20）",
                    }),
                  }),
                "分工已保存。",
              )
            }
          >
            保存分工
          </button>
        )}
      </article>

      <article className="card">
        <h3>团队模拟赛与复盘</h3>
        {mocks.length === 0 ? (
          <p className="muted">暂无模拟赛记录。</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>名称</th>
                <th>时间</th>
                <th>阵容</th>
                <th>全程</th>
                <th>检查清单</th>
                <th>会议/复盘</th>
              </tr>
            </thead>
            <tbody>
              {mocks.map((mock) => (
                <tr key={mock.id}>
                  <td>{mock.name}</td>
                  <td>{new Date(mock.heldAt).toLocaleString("zh-CN")}</td>
                  <td>{mock.formationSize} 人</td>
                  <td>{mock.fullMatch ? "是" : "未完成全程"}</td>
                  <td className="small">
                    {Object.entries(mock.checklist ?? {})
                      .map(([key, value]) => `${key}:${value ? "✓" : "✗"}`)
                      .join(" ")}
                  </td>
                  <td className="small">
                    {[mock.meetingNote, mock.reviewNote, mock.analysisNote].filter(Boolean).join("；") || "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {writer && (
          <div className="grid">
            <label className="field">
              名称
              <input value={mockName} onChange={(event) => setMockName(event.target.value)} />
            </label>
            <label className="field">
              时间
              <input type="datetime-local" value={mockHeldAt} onChange={(event) => setMockHeldAt(event.target.value)} />
            </label>
            <div className="field">
              检查清单
              <div className="endpoints">
                {(
                  [
                    ["rules", "规则确认"],
                    ["roster", "阵容确认"],
                    ["environment", "环境确认"],
                    ["review", "赛后复盘"],
                  ] as const
                ).map(([key, label]) => (
                  <label key={key} className="small">
                    <input
                      type="checkbox"
                      checked={checklist[key]}
                      onChange={(event) => setChecklist({ ...checklist, [key]: event.target.checked })}
                    />
                    {` `}
                    {label}
                  </label>
                ))}
              </div>
            </div>
            <label className="field">
              是否完成全程
              <select value={fullMatch ? "yes" : "no"} onChange={(event) => setFullMatch(event.target.value === "yes")}>
                <option value="yes">是</option>
                <option value="no">否</option>
              </select>
            </label>
            <label className="field">
              复盘记录
              <input value={reviewNote} onChange={(event) => setReviewNote(event.target.value)} />
            </label>
          </div>
        )}
        {writer && (
          <button
            type="button"
            className="primary"
            disabled={busy || !mockName.trim() || !mockHeldAt}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/team-mock-sessions", {
                    method: "POST",
                    body: JSON.stringify({
                      termId: teams.find((team) => team.id === teamId)?.seasonTermId ?? null,
                      teamId,
                      name: mockName.trim(),
                      heldAt: new Date(mockHeldAt).toISOString(),
                      completed: true,
                      fullMatch,
                      formationNote: "按当前阵容",
                      scoreSummary: null,
                      reviewNote: reviewNote.trim() || null,
                      formation: members.map((member) => member.personId),
                      checklist,
                      meetingNote: null,
                      analysisNote: null,
                    }),
                  }),
                "模拟赛已记录。",
              )
            }
          >
            记录模拟赛
          </button>
        )}
      </article>
    </section>
  );
}