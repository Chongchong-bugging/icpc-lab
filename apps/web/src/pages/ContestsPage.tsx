import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type ContestType = { id: string; code: string; name: string; active: boolean };
type ContestView = {
  id: string;
  seasonTermId?: string;
  contestTypeCode: string;
  contestTypeName?: string;
  name: string;
  registrationMode: string;
  batch?: string;
  registrationOpenAt?: string;
  registrationCloseAt?: string;
  status: string;
};
type RegistrationView = {
  id: string;
  contestId: string;
  subjectType: string;
  personId?: string;
  personName?: string;
  teamId?: string;
  teamName?: string;
  status: string;
  versionNo: number;
  note?: string;
  submittedAt?: string;
};
type RegistrationStats = { byStatus: Record<string, number>; total: number; teamCount: number; personCount: number };
type ResultView = {
  id: string;
  registrationId: string;
  subjectKey?: string;
  rankNo?: number;
  score?: number;
  award?: string;
  awardLevel?: string;
  revision: number;
  status: string;
  personName?: string;
  teamName?: string;
};
type AwardSummary = { totalAwards: number; teamAwards: number; personTimes: number; lines: { award?: string; level?: string; count: number; personTimes: number }[] };

const REG_STATUS_TEXT: Record<string, string> = {
  SUBMITTED: "校内待审",
  PENDING_EXTERNAL: "待外部确认",
  CONFIRMED: "已确认报名",
  REJECTED: "已驳回",
  WITHDRAWN: "已撤回",
};

export function ContestsPage() {
  const { can } = useAuth();
  const [types, setTypes] = useState<ContestType[]>([]);
  const [contests, setContests] = useState<ContestView[]>([]);
  const [selected, setSelected] = useState<string | null>(null);
  const [registrations, setRegistrations] = useState<RegistrationView[]>([]);
const [myRegs, setMyRegs] = useState<RegistrationView[]>([]);
  const [stats, setStats] = useState<RegistrationStats | null>(null);
  const [results, setResults] = useState<ResultView[]>([]);
  const [awards, setAwards] = useState<AwardSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [name, setName] = useState("");
  const [typeCode, setTypeCode] = useState("");
  const [mode, setMode] = useState("PERSON");
  const [openAt, setOpenAt] = useState("");
  const [closeAt, setCloseAt] = useState("");
  const [termId, setTermId] = useState("");

  const [teamId, setTeamId] = useState("");
  const [formJson, setFormJson] = useState("");
  const [rankNo, setRankNo] = useState("");
  const [score, setScore] = useState("");
  const [award, setAward] = useState("");
  const [registrationId, setRegistrationId] = useState("");

  const load = useCallback(async () => {
    try {
      const body = await api<PageResponse<ContestView>>("/api/v1/contests?page=0&size=50");
      setContests(body.items);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void load();
    api<{ items: RegistrationView[] }>("/api/v1/registrations/mine")
      .then((page) => setMyRegs(page.items ?? []))
      .catch(() => setMyRegs([]));
    api<ContestType[]>("/api/v1/contest-types")
      .then((list) => {
        setTypes(list);
        const first = list.find((item) => item.active) ?? list[0];
        if (first) {
          setTypeCode(first.code);
        }
      })
      .catch((cause: unknown) => setError(errorText(cause)));
  }, [load]);

  const openContest = async (id: string) => {
    setSelected(id);
    try {
      const requests: Promise<unknown>[] = [api<ResultView[]>(`/api/v1/contests/${id}/results`)];
      if (can("registration:review")) {
        requests.push(api<PageResponse<RegistrationView>>(`/api/v1/contests/${id}/registrations?page=0&size=50`));
        requests.push(api<RegistrationStats>(`/api/v1/contests/${id}/registration-stats`));
      }
      const [resultList, registrationPage, statsBody] = (await Promise.all(requests)) as [
        ResultView[],
        PageResponse<RegistrationView> | undefined,
        RegistrationStats | undefined,
      ];
      setResults(resultList);
      setRegistrations(registrationPage?.items ?? []);
      setStats(statsBody ?? null);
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
      await load();
      if (selected) {
        await openContest(selected);
      }
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const current = contests.find((contest) => contest.id === selected);

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-30 · 竞赛与导出</p>
        <h1>竞赛与报名</h1>
        <p className="muted">
          校内审核通过不等于报名成功：无主办方回执时显示「待外部确认」，取得回执后才置为「已确认报名」。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {can("contest:write") && (
        <article className="card">
          <h2>创建竞赛</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">名称</span>
              <input value={name} onChange={(event) => setName(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">类型</span>
              <select value={typeCode} onChange={(event) => setTypeCode(event.target.value)}>
                {types.map((item) => (
                  <option key={item.id} value={item.code}>
                    {item.name}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span className="muted small">报名模式</span>
              <select value={mode} onChange={(event) => setMode(event.target.value)}>
                <option value="PERSON">个人报名</option>
                <option value="TEAM">团队报名</option>
              </select>
            </label>
            <label className="field">
              <span className="muted small">学期 termId</span>
              <input value={termId} onChange={(event) => setTermId(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">开始</span>
              <input type="datetime-local" value={openAt} onChange={(event) => setOpenAt(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">截止</span>
              <input type="datetime-local" value={closeAt} onChange={(event) => setCloseAt(event.target.value)} />
            </label>
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !name.trim() || !typeCode || !openAt || !closeAt}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/contests", {
                    method: "POST",
                    body: JSON.stringify({
                      seasonTermId: termId.trim() || null,
                      contestTypeCode: typeCode,
                      name,
                      registrationMode: mode,
                      registrationOpenAt: new Date(openAt).toISOString(),
                      registrationCloseAt: new Date(closeAt).toISOString(),
                      fieldsJson: "{}",
                      eligibilityJson: "{}",
                      reason: "创建赛事",
                    }),
                  }),
                "竞赛已创建（草稿）。",
              )
            }
          >
            创建
          </button>
        </article>
      )}

      <div className="grid">
        <article className="card">
          <h2>竞赛列表</h2>
          <table>
            <thead>
              <tr>
                <th>名称</th>
                <th>类型</th>
                <th>模式</th>
                <th>状态</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {contests.map((contest) => (
                <tr key={contest.id}>
                  <td>{contest.name}</td>
                  <td>{contest.contestTypeName ?? contest.contestTypeCode}</td>
                  <td>{contest.registrationMode === "TEAM" ? "团队" : "个人"}</td>
                  <td>{contest.status}</td>
                  <td>
                    <button type="button" className="ghost" onClick={() => void openContest(contest.id)}>
                      查看
                    </button>
                  </td>
                </tr>
              ))}
              {contests.length === 0 && (
                <tr>
                  <td colSpan={5} className="muted">
                    暂无竞赛。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h2>我的报名</h2>
          <p className="small">按当前账号显示本人或本队报名；状态区分校内审核与主办方确认（DOM-28）。</p>
          <table>
            <thead>
              <tr>
                <th>竞赛</th>
                <th>对象</th>
                <th>状态</th>
                <th>版本</th>
                <th>提交时间</th>
              </tr>
            </thead>
            <tbody>
              {myRegs.map((row) => (
                <tr key={row.id}>
                  <td>{contests.find((item) => item.id === row.contestId)?.name ?? row.contestId}</td>
                  <td>{row.teamName ?? row.personName ?? row.subjectType}</td>
                  <td>{REG_STATUS_TEXT[row.status] ?? row.status}</td>
                  <td>v{row.versionNo}</td>
                  <td>{row.submittedAt ?? "—"}</td>
                </tr>
              ))}
              {myRegs.length === 0 && (
                <tr>
                  <td colSpan={5} className="muted">
                    还没有报名记录。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
        <article className="card">
          <h2>报名与成绩</h2>
          {!current && <p className="muted">选择左侧竞赛查看报名与成绩。</p>}
          {current && (
            <>
              <p className="muted small">
                {current.name} · 截止 {current.registrationCloseAt ?? "—"}
              </p>

              {stats && (
                <p className="small">
                  报名合计 {stats.total}（队伍 {stats.teamCount} / 人员 {stats.personCount}）：
                  {Object.entries(stats.byStatus).map(([status, count]) => (
                    <span key={status} className="muted">
                      {" "}
                      {REG_STATUS_TEXT[status] ?? status} {count}
                    </span>
                  ))}
                </p>
              )}

              {can("registration:create") && (
                <div className="toolbar">
                  {current.registrationMode === "TEAM" && (
                    <input placeholder="队伍 teamId" value={teamId} onChange={(event) => setTeamId(event.target.value)} />
                  )}
                  <input placeholder="报名表单 JSON（可选）" value={formJson} onChange={(event) => setFormJson(event.target.value)} />
                  <button
                    type="button"
                    className="primary"
                    disabled={busy || (current.registrationMode === "TEAM" && !teamId.trim())}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/contests/${current.id}/registrations`, {
                            method: "POST",
                            body: JSON.stringify({
                              teamId: current.registrationMode === "TEAM" ? teamId.trim() : null,
                              formJson: formJson || "{}",
                              reason: "报名",
                            }),
                          }),
                        "已提交报名。",
                      )
                    }
                  >
                    报名
                  </button>
                </div>
              )}

              {registrations.length > 0 && (
                <table>
                  <thead>
                    <tr>
                      <th>报名主体</th>
                      <th>状态</th>
                      <th>版本</th>
                      <th>操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    {registrations.map((registration) => (
                      <tr key={registration.id}>
                        <td>{registration.personName ?? registration.teamName ?? registration.personId ?? registration.teamId}</td>
                        <td>{REG_STATUS_TEXT[registration.status] ?? registration.status}</td>
                        <td>v{registration.versionNo}</td>
                        <td>
                          {can("registration:review") && registration.status === "SUBMITTED" && (
                            <>
                              <button
                                type="button"
                                className="primary"
                                disabled={busy}
                                onClick={() =>
                                  void act(
                                    () =>
                                      api(`/api/v1/registrations/${registration.id}/review`, {
                                        method: "POST",
                                        body: JSON.stringify({ decision: "APPROVE", comment: "校内审核通过" }),
                                      }),
                                    "已通过校内审核，等待外部确认。",
                                  )
                                }
                              >
                                通过
                              </button>
                              <button
                                type="button"
                                className="ghost"
                                disabled={busy}
                                onClick={() =>
                                  void act(
                                    () =>
                                      api(`/api/v1/registrations/${registration.id}/review`, {
                                        method: "POST",
                                        body: JSON.stringify({ decision: "REJECT", comment: "不符合报名条件" }),
                                      }),
                                    "已驳回。",
                                  )
                                }
                              >
                                驳回
                              </button>
                            </>
                          )}
                          {(registration.status === "REJECTED" || registration.status === "SUBMITTED") && (
                            <button
                              type="button"
                              className="ghost"
                              disabled={busy}
                              onClick={() =>
                                void act(
                                  () =>
                                    api(`/api/v1/registrations/${registration.id}/supplement`, {
                                      method: "POST",
                                      body: JSON.stringify({
                                        formJson: "{}",
                                        reason: "补充报名材料（FR-25）",
                                      }),
                                    }),
                                  "已补正并重新提交，等待校内审核。",
                                )
                              }
                            >
                              补正重提
                            </button>
                          )}                          {registration.status === "PENDING_EXTERNAL" && (
                            <button
                              type="button"
                              className="ghost"
                              disabled={busy}
                              onClick={() =>
                                void act(
                                  () =>
                                    api(`/api/v1/registrations/${registration.id}/external-confirm`, {
                                      method: "POST",
                                      body: JSON.stringify({ confirmed: true, note: "收到主办方回执" }),
                                    }),
                                  "已确认外部报名成功。",
                                )
                              }
                            >
                              外部确认
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}

              <h3>成绩</h3>
              {can("result:write") && (
                <div className="toolbar">
                  <input placeholder="报名 id" value={registrationId} onChange={(event) => setRegistrationId(event.target.value)} />
                  <input placeholder="名次" value={rankNo} onChange={(event) => setRankNo(event.target.value)} />
                  <input placeholder="分数" value={score} onChange={(event) => setScore(event.target.value)} />
                  <input placeholder="奖项" value={award} onChange={(event) => setAward(event.target.value)} />
                  <button
                    type="button"
                    className="primary"
                    disabled={busy || !registrationId.trim()}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/contests/${current.id}/results`, {
                            method: "POST",
                            body: JSON.stringify({
                              registrationId: registrationId.trim(),
                              rankNo: rankNo ? Number(rankNo) : null,
                              score: score ? Number(score) : null,
                              award: award || null,
                              reason: "录入成绩",
                            }),
                          }),
                        "成绩已录入。",
                      )
                    }
                  >
                    录入成绩
                  </button>
                  {can("result:verify") && (
                    <button
                      type="button"
                      className="ghost"
                      disabled={busy}
                      onClick={() =>
                        void act(
                          () => api(`/api/v1/contests/${current.id}/results/publish`, { method: "POST" }),
                          "成绩已发布。",
                        )
                      }
                    >
                      发布成绩
                    </button>
                  )}
                </div>
              )}
              <table>
                <thead>
                  <tr>
                    <th>名次</th>
                    <th>主体</th>
                    <th>分数</th>
                    <th>奖项</th>
                    <th>版本</th>
                    <th>状态</th>
                  </tr>
                </thead>
                <tbody>
                  {results.map((result) => (
                    <tr key={result.id}>
                      <td>{result.rankNo ?? "—"}</td>
                      <td>{result.personName ?? result.teamName ?? "—"}</td>
                      <td>{result.score ?? "—"}</td>
                      <td>{result.award ?? "—"}</td>
                      <td>v{result.revision}</td>
                      <td>{result.status}</td>
                    </tr>
                  ))}
                  {results.length === 0 && (
                    <tr>
                      <td colSpan={6} className="muted">
                        暂无成绩。
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
              <button
                type="button"
                className="ghost"
                disabled={!selected}
                onClick={() =>
                  void api<AwardSummary>(`/api/v1/contests/${selected}/results/awards`)
                    .then(setAwards)
                    .catch((cause: unknown) => setError(errorText(cause)))
                }
              >
                统计奖项
              </button>
              {awards && (
                <p className="small">
                  奖项合计 {awards.totalAwards}（团队奖项 {awards.teamAwards}），涉及人次 {awards.personTimes}。
                  {awards.lines.map((line) => `${line.award ?? "未命名"}×${line.count} `).join("")}
                </p>
              )}
            </>
          )}
        </article>
      </div>
    </section>
  );
}