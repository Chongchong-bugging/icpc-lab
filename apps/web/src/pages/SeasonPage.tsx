import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Term = { id: string; code: string; name: string };
type Entry = {
  id: string;
  teamId: string;
  teamName: string;
  rankNo: number | null;
  points: number | null;
  selected: boolean;
  note: string | null;
};
type Ranking = {
  id: string;
  name: string;
  method: string;
  ruleNote: string | null;
  status: string;
  entryCount: number;
  selectedCount: number;
  entries: Entry[];
};
type Quota = { id: string; station: string; quota: number; note: string | null };
type Preparation = {
  id: string;
  teamId: string;
  teamName: string;
  station: string;
  status: string;
  mockCount: number;
  mocksLast7Days: number;
  warnings: string[];
};
type Mock = {
  id: string;
  teamName: string;
  name: string;
  heldAt: string;
  completed: boolean;
  scoreSummary: string | null;
  reviewNote: string | null;
};
type Material = { id: string; station: string; title: string; url: string | null; note: string | null };

/** P1-3 赛季：内部排序（FR-27，公式未确认前人工登记）、赛站名额、备战与每周模拟赛提示（FR-28）。 */
export function SeasonPage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [rankings, setRankings] = useState<Ranking[]>([]);
  const [quotas, setQuotas] = useState<Quota[]>([]);
  const [preparations, setPreparations] = useState<Preparation[]>([]);
  const [mocks, setMocks] = useState<Mock[]>([]);
  const [materials, setMaterials] = useState<Material[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [rankingName, setRankingName] = useState("");
  const [rankingId, setRankingId] = useState("");
  const [entryTeamId, setEntryTeamId] = useState("");
  const [entryRank, setEntryRank] = useState("1");
  const [station, setStation] = useState("武汉站");
  const [quota, setQuota] = useState("2");
  const [mockTeamId, setMockTeamId] = useState("");
  const [mockName, setMockName] = useState("");
  const [mockScore, setMockScore] = useState("");
  const [mockReview, setMockReview] = useState("");
  const [materialTitle, setMaterialTitle] = useState("");
  const [materialUrl, setMaterialUrl] = useState("");
  const [summary, setSummary] = useState("");

  const writable = can("contest:write");
  const load = useCallback(async () => {
    if (!termId) return;
    try {
      const [rankingRows, quotaRows, prepRows, mockRows, materialRows] = await Promise.all([
        api<Ranking[]>(`/api/v1/season-rankings?termId=${termId}`),
        api<Quota[]>(`/api/v1/station-quotas?termId=${termId}`),
        api<Preparation[]>(`/api/v1/season-preparations?termId=${termId}`),
        api<Mock[]>(`/api/v1/team-mocks?termId=${termId}`),
        api<Material[]>(`/api/v1/station-materials?termId=${termId}`),
      ]);
      setRankings(rankingRows);
      setQuotas(quotaRows);
      setPreparations(prepRows);
      setMocks(mockRows);
      setMaterials(materialRows);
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

  return (
    <section>
      <header className="page-header">
        <div>
          <p className="eyebrow">P1-3 · FR-27 / FR-28</p>
          <h1>赛季与备战</h1>
        </div>
        <div className="toolbar">
          <select value={termId} onChange={(event) => setTermId(event.target.value)}>
            <option value="">选择赛季</option>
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

      <div className="grid">
        <article className="card">
          <h3>内部排序（FR-27）</h3>
          <p className="muted">
            排序公式尚未确认（Q-08），当前只登记人工名次与依据；确认后不可修改，需另建版本。
          </p>
          {writable && (
            <div className="toolbar">
              <input
                placeholder="排序名称"
                value={rankingName}
                onChange={(event) => setRankingName(event.target.value)}
              />
              <button
                type="button"
                className="primary"
                disabled={busy || !rankingName.trim()}
                onClick={() =>
                  void act(
                    async () => {
                      const created = await api<Ranking>("/api/v1/season-rankings", {
                        method: "POST",
                        body: JSON.stringify({
                          termId,
                          name: rankingName.trim(),
                          ruleNote: "公式未确认，人工登记名次与依据",
                        }),
                      });
                      setRankingId(created.id);
                    },
                    "排序已创建（草稿）。",
                  )
                }
              >
                新建排序
              </button>
            </div>
          )}
          <table>
            <thead>
              <tr>
                <th>名称</th>
                <th>状态</th>
                <th>队伍数</th>
                <th>入选</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {rankings.map((ranking) => (
                <tr key={ranking.id}>
                  <td>{ranking.name}</td>
                  <td>{ranking.status === "CONFIRMED" ? "已确认" : "草案"}</td>
                  <td>{ranking.entryCount}</td>
                  <td>{ranking.selectedCount}</td>
                  <td>
                    {writable && ranking.status === "DRAFT" && (
                      <button
                        type="button"
                        className="ghost"
                        disabled={busy}
                        onClick={() =>
                          void act(
                            () =>
                              api(`/api/v1/season-rankings/${ranking.id}/confirm`, {
                                method: "POST",
                                body: JSON.stringify({ reason: "负责人确认排序" }),
                              }),
                            "排序已确认。",
                          )
                        }
                      >
                        确认
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {writable && (
            <div className="toolbar">
              <select value={rankingId} onChange={(event) => setRankingId(event.target.value)}>
                <option value="">选择排序</option>
                {rankings.map((ranking) => (
                  <option key={ranking.id} value={ranking.id}>
                    {ranking.name}
                  </option>
                ))}
              </select>
              <input
                placeholder="队伍 ID"
                value={entryTeamId}
                onChange={(event) => setEntryTeamId(event.target.value)}
              />
              <input
                placeholder="名次"
                value={entryRank}
                onChange={(event) => setEntryRank(event.target.value)}
              />
              <button
                type="button"
                className="ghost"
                disabled={busy || !rankingId || !entryTeamId.trim()}
                onClick={() =>
                  void act(
                    () =>
                      api(`/api/v1/season-rankings/${rankingId}/entries`, {
                        method: "POST",
                        body: JSON.stringify({
                          teamId: entryTeamId.trim(),
                          rankNo: Number(entryRank) || null,
                          selected: true,
                          note: "人工登记",
                        }),
                      }),
                    "已登记队伍名次。",
                  )
                }
              >
                登记名次
              </button>
            </div>
          )}
        </article>

        <article className="card">
          <h3>赛站名额（FR-27）</h3>
          {writable && (
            <div className="toolbar">
              <input placeholder="赛站" value={station} onChange={(event) => setStation(event.target.value)} />
              <input placeholder="名额" value={quota} onChange={(event) => setQuota(event.target.value)} />
              <button
                type="button"
                className="primary"
                disabled={busy || !station.trim()}
                onClick={() =>
                  void act(
                    () =>
                      api("/api/v1/station-quotas", {
                        method: "POST",
                        body: JSON.stringify({
                          termId,
                          station: station.trim(),
                          quota: Number(quota) || 1,
                        }),
                      }),
                    "名额已保存。",
                  )
                }
              >
                保存名额
              </button>
            </div>
          )}
          <table>
            <thead>
              <tr>
                <th>赛站</th>
                <th>名额</th>
              </tr>
            </thead>
            <tbody>
              {quotas.map((row) => (
                <tr key={row.id}>
                  <td>{row.station}</td>
                  <td>{row.quota}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      </div>

      <article className="card">
        <h3>备战与每周模拟赛（FR-28 / BR-17）</h3>
        <p className="muted">每周至少 3 次模拟赛为提示项，不阻断训练；模拟赛需关联复盘记录。</p>
        <table>
          <thead>
            <tr>
              <th>队伍</th>
              <th>赛站</th>
              <th>状态</th>
              <th>近 7 天模拟赛</th>
              <th>提示</th>
            </tr>
          </thead>
          <tbody>
            {preparations.map((row) => (
              <tr key={row.id}>
                <td>{row.teamName}</td>
                <td>{row.station}</td>
                <td>{row.status}</td>
                <td>{row.mocksLast7Days}</td>
                <td>{row.warnings.join("；") || "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
        {writable && (
          <div className="toolbar">
            <input
              placeholder="队伍 ID"
              value={mockTeamId}
              onChange={(event) => setMockTeamId(event.target.value)}
            />
            <input placeholder="模拟赛名称" value={mockName} onChange={(event) => setMockName(event.target.value)} />
            <input placeholder="成绩摘要" value={mockScore} onChange={(event) => setMockScore(event.target.value)} />
            <input placeholder="复盘记录" value={mockReview} onChange={(event) => setMockReview(event.target.value)} />
            <button
              type="button"
              className="ghost"
              disabled={busy || !mockTeamId.trim() || !mockName.trim()}
              onClick={() =>
                void act(
                  () =>
                    api("/api/v1/team-mocks", {
                      method: "POST",
                      body: JSON.stringify({
                        termId,
                        teamId: mockTeamId.trim(),
                        name: mockName.trim(),
                        heldAt: new Date().toISOString(),
                        completed: true,
                        scoreSummary: mockScore,
                        reviewNote: mockReview,
                      }),
                    }),
                  "模拟赛已记录。",
                )
              }
            >
              记录模拟赛
            </button>
          </div>
        )}
        <table>
          <thead>
            <tr>
              <th>队伍</th>
              <th>名称</th>
              <th>时间</th>
              <th>成绩</th>
              <th>复盘</th>
            </tr>
          </thead>
          <tbody>
            {mocks.map((row) => (
              <tr key={row.id}>
                <td>{row.teamName}</td>
                <td>{row.name}</td>
                <td>{new Date(row.heldAt).toLocaleString("zh-CN")}</td>
                <td>{row.scoreSummary ?? "—"}</td>
                <td>{row.reviewNote ?? "—"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      <div className="grid">
        <article className="card">
          <h3>赛站资料</h3>
          {writable && (
            <div className="toolbar">
              <input
                placeholder="资料标题"
                value={materialTitle}
                onChange={(event) => setMaterialTitle(event.target.value)}
              />
              <input
                placeholder="链接"
                value={materialUrl}
                onChange={(event) => setMaterialUrl(event.target.value)}
              />
              <button
                type="button"
                className="ghost"
                disabled={busy || !materialTitle.trim()}
                onClick={() =>
                  void act(
                    () =>
                      api("/api/v1/station-materials", {
                        method: "POST",
                        body: JSON.stringify({
                          termId,
                          station,
                          title: materialTitle.trim(),
                          url: materialUrl.trim(),
                        }),
                      }),
                    "资料已归档。",
                  )
                }
              >
                添加资料
              </button>
            </div>
          )}
          <table>
            <thead>
              <tr>
                <th>赛站</th>
                <th>标题</th>
                <th>链接</th>
              </tr>
            </thead>
            <tbody>
              {materials.map((row) => (
                <tr key={row.id}>
                  <td>{row.station}</td>
                  <td>{row.title}</td>
                  <td>{row.url ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h3>赛后总结</h3>
          {writable && (
            <>
              <textarea
                rows={4}
                placeholder="赛站总结（成绩、问题、改进）"
                value={summary}
                onChange={(event) => setSummary(event.target.value)}
              />
              <button
                type="button"
                className="primary"
                disabled={busy || !summary.trim()}
                onClick={() =>
                  void act(
                    () =>
                      api("/api/v1/season-summaries", {
                        method: "POST",
                        body: JSON.stringify({ termId, station, content: summary.trim() }),
                      }),
                    "赛站总结已归档。",
                  )
                }
              >
                保存总结
              </button>
            </>
          )}
          <p className="muted">总结与名额、排序一起构成赛季复盘依据（FR-28 验收）。</p>
        </article>
      </div>
    </section>
  );
}