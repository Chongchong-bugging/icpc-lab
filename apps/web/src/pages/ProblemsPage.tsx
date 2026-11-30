import { useCallback, useEffect, useMemo, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type TagView = { id: string; name: string; type: string; active: boolean };
type AlgorithmRow = { categoryId: string; categoryCode: string; categoryName: string; primary: boolean };
type ProblemView = {
  id: string;
  code: string;
  title: string;
  source?: string;
  link?: string;
  difficulty?: string;
  statement?: string;
  solutionUrl?: string;
  active: boolean;
  reviewStatus?: string;
  versionNo?: number;
  algorithms: AlgorithmRow[];
  tags: TagView[];
};
type CategoryView = { id: string; code: string; name: string; parentId?: string; stage?: number; active: boolean };
type SavedView = { id: string; name: string; filtersJson: string; createdAt: string };
type CategoryStat = {
  id: string;
  code: string;
  name: string;
  total: number;
  easy: number;
  medium: number;
  hard: number;
  unknown: number;
  completed: number;
  rate?: number | null;
};
type StatsView = {
  personId: string;
  assessed: boolean;
  totalProblems: number;
  coverage?: number | null;
  categories: CategoryStat[];
  weak: string[];
};
type PersonStat = { id: string; name: string; total: number; completed: number; rate?: number | null };

const TAG_TYPES: Record<string, string> = {
  SOURCE: "来源",
  SKILL: "技能",
  CONTEST: "赛事",
  OTHER: "其他",
};

const REVIEW_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  PENDING_REVIEW: "待审核",
  APPROVED: "已通过",
  RETURNED: "已退回",
};

const pct = (rate?: number | null) => (rate === null || rate === undefined ? "未评估" : `${Math.round(rate * 100)}%`);

export function ProblemsPage() {
  const { can } = useAuth();
  const canWrite = can("problem:write");
  const canTag = can("category:write");

  const [problems, setProblems] = useState<ProblemView[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [keyword, setKeyword] = useState("");
  const [categoryFilter, setCategoryFilter] = useState("");
  const [difficultyFilter, setDifficultyFilter] = useState("");
  const [sourceFilter, setSourceFilter] = useState("");
  const [hasSolutionFilter, setHasSolutionFilter] = useState("");
  const [completedFilter, setCompletedFilter] = useState("");
  const [tags, setTags] = useState<TagView[]>([]);
  const [categories, setCategories] = useState<CategoryView[]>([]);
  const [views, setViews] = useState<SavedView[]>([]);
  const [viewName, setViewName] = useState("");
  const [stats, setStats] = useState<StatsView | null>(null);
  const [personStats, setPersonStats] = useState<PersonStat[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [code, setCode] = useState("");
  const [title, setTitle] = useState("");
  const [source, setSource] = useState("");
  const [link, setLink] = useState("");
  const [difficulty, setDifficulty] = useState("");
  const [statement, setStatement] = useState("");
  const [solutionUrl, setSolutionUrl] = useState("");
  const [primaryCategoryId, setPrimaryCategoryId] = useState("");
  const [secondaryCategoryId, setSecondaryCategoryId] = useState("");
  const [tagIds, setTagIds] = useState<string[]>([]);
  const [tagName, setTagName] = useState("");
  const [tagType, setTagType] = useState("SKILL");

  const pageSize = 10;

  const load = useCallback(async () => {
    try {
      const query = new URLSearchParams({ page: String(page), size: String(pageSize) });
      if (keyword.trim()) {
        query.set("keyword", keyword.trim());
      }
      if (categoryFilter) {
        query.set("categoryIds", categoryFilter);
      }
      if (difficultyFilter) {
        query.set("difficulty", difficultyFilter);
      }
      if (sourceFilter.trim()) {
        query.set("source", sourceFilter.trim());
      }
      if (hasSolutionFilter) {
        query.set("hasSolution", hasSolutionFilter);
      }
      if (completedFilter) {
        query.set("completed", completedFilter);
      }
      const body = await api<PageResponse<ProblemView>>(`/api/v1/problems/search?${query.toString()}`);
      setProblems(body.items);
      setTotal(body.total);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [page, keyword, categoryFilter, difficultyFilter, sourceFilter, hasSolutionFilter, completedFilter]);

  const loadInsight = useCallback(async () => {
    try {
      const query = new URLSearchParams();
      if (categoryFilter) {
        query.set("categoryId", categoryFilter);
      }
      const suffix = query.toString();
      const body = await api<StatsView>(`/api/v1/problems/stats${suffix ? `?${suffix}` : ""}`);
      setStats(body);
      if (categoryFilter) {
        setPersonStats(
          await api<PersonStat[]>(`/api/v1/problems/stats/persons?categoryId=${encodeURIComponent(categoryFilter)}`),
        );
      } else {
        setPersonStats([]);
      }
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [categoryFilter]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    void loadInsight();
  }, [loadInsight]);

  useEffect(() => {
    api<TagView[]>("/api/v1/tags")
      .then(setTags)
      .catch(() => setTags([]));
    api<CategoryView[]>("/api/v1/algorithm-categories")
      .then((list) => setCategories(list.filter((item) => item.active)))
      .catch(() => setCategories([]));
    api<SavedView[]>("/api/v1/problems/views")
      .then(setViews)
      .catch(() => setViews([]));
  }, []);

  const leaves = useMemo(() => categories.filter((item) => (item.stage ?? 1) === 3), [categories]);
  const totalPages = Math.max(1, Math.ceil(total / pageSize));

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await load();
      await loadInsight();
      return true;
    } catch (cause) {
      setError(errorText(cause));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const resetForm = () => {
    setCode("");
    setTitle("");
    setSource("");
    setLink("");
    setDifficulty("");
    setStatement("");
    setSolutionUrl("");
    setPrimaryCategoryId("");
    setSecondaryCategoryId("");
    setTagIds([]);
  };

  const resetFilters = () => {
    setKeyword("");
    setCategoryFilter("");
    setDifficultyFilter("");
    setSourceFilter("");
    setHasSolutionFilter("");
    setCompletedFilter("");
    setPage(0);
  };

  const createProblem = () => {
    const algorithms = [
      { categoryId: primaryCategoryId, primary: true },
      ...(secondaryCategoryId && secondaryCategoryId !== primaryCategoryId
        ? [{ categoryId: secondaryCategoryId, primary: false }]
        : []),
    ];
    void act(
      () =>
        api("/api/v1/problems", {
          method: "POST",
          body: JSON.stringify({
            code: code.trim(),
            title: title.trim(),
            source: source.trim() || null,
            link: link.trim() || null,
            difficulty: difficulty || null,
            statement: statement.trim() || null,
            solutionUrl: solutionUrl.trim() || null,
            algorithms,
            tagIds,
            reason: "题目录入",
          }),
        }),
      "题目已创建（草稿，待独立审核）。",
    ).then((ok) => {
      if (ok) {
        resetForm();
      }
    });
  };

  const submitProblem = (id: string) =>
    act(() => api(`/api/v1/problems/${id}/submit`, { method: "POST" }), "题目已提交审核。");

  const reviewProblem = (id: string, decision: "APPROVE" | "RETURN") => {
    const comment =
      decision === "RETURN" ? window.prompt("退回原因（必填，进入审计）：", "") ?? "" : window.prompt("审核意见（可选）：", "") ?? "";
    if (decision === "RETURN" && !comment.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/problems/${id}/review`, {
          method: "POST",
          body: JSON.stringify({ decision, comment: comment.trim() || null }),
        }),
      decision === "APPROVE" ? "题目已审核通过。" : "题目已退回。",
    );
  };

  const deactivate = (id: string) => {
    const reason = window.prompt("停用原因（已产生业务结果的题目不得物理删除）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/problems/${id}/deactivate`, {
          method: "POST",
          body: JSON.stringify({ reason: reason.trim() }),
        }),
      "题目已停用。",
    );
  };

  const createTag = () =>
    act(
      () =>
        api("/api/v1/tags", {
          method: "POST",
          body: JSON.stringify({ name: tagName.trim(), type: tagType }),
        }),
      "标签已创建。",
    );

  const saveView = () => {
    if (!viewName.trim()) {
      return;
    }
    const filters: Record<string, string> = {};
    if (keyword.trim()) {
      filters.keyword = keyword.trim();
    }
    if (categoryFilter) {
      filters.categoryId = categoryFilter;
    }
    if (difficultyFilter) {
      filters.difficulty = difficultyFilter;
    }
    if (sourceFilter.trim()) {
      filters.source = sourceFilter.trim();
    }
    if (hasSolutionFilter) {
      filters.hasSolution = hasSolutionFilter;
    }
    if (completedFilter) {
      filters.completed = completedFilter;
    }
    void act(
      () =>
        api("/api/v1/problems/views", {
          method: "POST",
          body: JSON.stringify({ name: viewName.trim(), filtersJson: JSON.stringify(filters) }),
        }),
      "检索视图已保存。",
    ).then(async (ok) => {
      if (ok) {
        setViewName("");
        setViews(await api<SavedView[]>("/api/v1/problems/views").catch(() => []));
      }
    });
  };

  const applyView = (view: SavedView) => {
    let parsed: Record<string, string> = {};
    try {
      parsed = JSON.parse(view.filtersJson) as Record<string, string>;
    } catch {
      parsed = {};
    }
    setKeyword(parsed.keyword ?? "");
    setCategoryFilter(parsed.categoryId ?? "");
    setDifficultyFilter(parsed.difficulty ?? "");
    setSourceFilter(parsed.source ?? "");
    setHasSolutionFilter(parsed.hasSolution ?? "");
    setCompletedFilter(parsed.completed ?? "");
    setPage(0);
  };

  const removeView = (id: string) =>
    act(async () => {
      await api(`/api/v1/problems/views/${id}`, { method: "DELETE" });
      setViews(await api<SavedView[]>("/api/v1/problems/views").catch(() => []));
    }, "检索视图已删除。");

  const toggleTag = (id: string) =>
    setTagIds((current) => (current.includes(id) ? current.filter((item) => item !== id) : [...current, id]));

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">题库</p>
          <h2>题目、检索与统计</h2>
        </div>
        <div className="form">
          <input placeholder="搜索编码/标题" value={keyword} onChange={(e) => setKeyword(e.target.value)} />
          <button className="ghost" type="button" onClick={() => setPage(0)}>
            搜索
          </button>
          <button className="ghost" type="button" onClick={resetFilters}>
            重置
          </button>
        </div>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <article className="card">
        <h3>组合检索（FR-44）</h3>
        <div className="form">
          <select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)}>
            <option value="">全部算法分类</option>
            {categories.map((item) => (
              <option key={item.id} value={item.id}>
                {"—".repeat(Math.max(0, (item.stage ?? 1) - 1))} {item.code} {item.name}
              </option>
            ))}
          </select>
          <select value={difficultyFilter} onChange={(e) => setDifficultyFilter(e.target.value)}>
            <option value="">全部难度</option>
            <option value="EASY">EASY</option>
            <option value="MEDIUM">MEDIUM</option>
            <option value="HARD">HARD</option>
          </select>
          <input placeholder="来源（如 Codeforces）" value={sourceFilter} onChange={(e) => setSourceFilter(e.target.value)} />
          <select value={hasSolutionFilter} onChange={(e) => setHasSolutionFilter(e.target.value)}>
            <option value="">题解：全部</option>
            <option value="true">有题解</option>
            <option value="false">无题解</option>
          </select>
          <select value={completedFilter} onChange={(e) => setCompletedFilter(e.target.value)}>
            <option value="">完成状态：全部</option>
            <option value="true">我已完成</option>
            <option value="false">我未完成</option>
          </select>
        </div>
        <div className="form">
          <input placeholder="视图名称" value={viewName} onChange={(e) => setViewName(e.target.value)} />
          <button className="ghost" type="button" disabled={busy || !viewName.trim()} onClick={saveView}>
            保存视图
          </button>
          {views.map((view) => (
            <span key={view.id} className="badge">
              <button className="ghost small" type="button" onClick={() => applyView(view)}>
                {view.name}
              </button>
              <button className="ghost small" type="button" disabled={busy} onClick={() => void removeView(view.id)}>
                删除
              </button>
            </span>
          ))}
        </div>
      </article>

      {canWrite && (
        <article className="card">
          <h3>新增题目（草稿 → 提交 → 独立审核）</h3>
          <div className="form">
            <input placeholder="编码（唯一）" value={code} onChange={(e) => setCode(e.target.value)} />
            <input placeholder="标题" value={title} onChange={(e) => setTitle(e.target.value)} />
            <input placeholder="来源（如 Codeforces）" value={source} onChange={(e) => setSource(e.target.value)} />
            <input placeholder="链接" value={link} onChange={(e) => setLink(e.target.value)} />
            <select value={difficulty} onChange={(e) => setDifficulty(e.target.value)}>
              <option value="">难度（可选）</option>
              <option value="EASY">EASY</option>
              <option value="MEDIUM">MEDIUM</option>
              <option value="HARD">HARD</option>
            </select>
            <select value={primaryCategoryId} onChange={(e) => setPrimaryCategoryId(e.target.value)}>
              <option value="">主算法（必填，唯一）</option>
              {leaves.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.code} {item.name}
                </option>
              ))}
            </select>
            <select value={secondaryCategoryId} onChange={(e) => setSecondaryCategoryId(e.target.value)}>
              <option value="">次算法（可选）</option>
              {leaves
                .filter((item) => item.id !== primaryCategoryId)
                .map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.code} {item.name}
                  </option>
                ))}
            </select>
            <input placeholder="题意摘要（可选）" value={statement} onChange={(e) => setStatement(e.target.value)} />
            <input placeholder="题解链接（可选）" value={solutionUrl} onChange={(e) => setSolutionUrl(e.target.value)} />
            <button
              className="primary"
              type="button"
              disabled={busy || !code.trim() || !title.trim() || !primaryCategoryId}
              onClick={() => void createProblem()}
            >
              录入题目
            </button>
          </div>
          <p className="muted small">目录无三级分类时，请先在「算法目录」建立到三级（DOM-18）。</p>
          <div className="form">
            {tags
              .filter((tag) => tag.active)
              .map((tag) => (
                <label key={tag.id} className="checkbox">
                  <input type="checkbox" checked={tagIds.includes(tag.id)} onChange={() => toggleTag(tag.id)} />
                  {tag.name}
                </label>
              ))}
          </div>
        </article>
      )}

      <article className="card">
        <header className="toolbar">
          <h3>题目列表（{total}）</h3>
          <div className="form">
            <button className="ghost" type="button" disabled={page === 0} onClick={() => setPage((current) => current - 1)}>
              上一页
            </button>
            <span className="muted small">
              {page + 1} / {totalPages}
            </span>
            <button
              className="ghost"
              type="button"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((current) => current + 1)}
            >
              下一页
            </button>
          </div>
        </header>
        <table className="table">
          <thead>
            <tr>
              <th>编码</th>
              <th>标题</th>
              <th>来源</th>
              <th>难度</th>
              <th>算法</th>
              <th>审核</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {problems.map((item) => (
              <tr key={item.id}>
                <td>{item.code}</td>
                <td>{item.title}</td>
                <td>{item.source ?? "-"}</td>
                <td>{item.difficulty ?? "-"}</td>
                <td>
                  {item.algorithms
                    .map((algorithm) => `${algorithm.categoryCode || algorithm.categoryName}${algorithm.primary ? "（主）" : ""}`)
                    .join("、") || "-"}
                </td>
                <td>
                  {REVIEW_TEXT[item.reviewStatus ?? ""] ?? item.reviewStatus ?? "-"}
                  {item.versionNo && item.versionNo > 1 ? ` v${item.versionNo}` : ""}
                </td>
                <td>{item.active ? "启用" : "停用"}</td>
                <td>
                  {canWrite && (item.reviewStatus === "DRAFT" || item.reviewStatus === "RETURNED") && (
                    <button className="ghost small" type="button" disabled={busy} onClick={() => void submitProblem(item.id)}>
                      提交审核
                    </button>
                  )}
                  {canWrite && item.reviewStatus === "PENDING_REVIEW" && (
                    <>
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void reviewProblem(item.id, "APPROVE")}>
                        通过
                      </button>
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void reviewProblem(item.id, "RETURN")}>
                        退回
                      </button>
                    </>
                  )}
                  {canWrite && item.active && (
                    <button className="ghost small" type="button" disabled={busy} onClick={() => void deactivate(item.id)}>
                      停用
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {problems.length === 0 && <p className="muted">暂无题目。</p>}
      </article>

      {stats && (
        <article className="card">
          <header className="toolbar">
            <h3>算法统计（FR-43）</h3>
            <span className={stats.assessed ? "badge" : "badge muted"}>{stats.assessed ? "已评估" : "未评估（无训练数据）"}</span>
          </header>
          <p className="muted small">
            已审核题目 {stats.totalProblems} 道；训练覆盖率 {pct(stats.coverage === null || stats.coverage === undefined ? null : stats.coverage)}；
            薄弱知识点 {stats.weak.length === 0 ? "无" : stats.weak.join("、")}
          </p>
          <table className="table">
            <thead>
              <tr>
                <th>分类</th>
                <th>题量</th>
                <th>EASY</th>
                <th>MEDIUM</th>
                <th>HARD</th>
                <th>未标难度</th>
                <th>我已完成</th>
                <th>完成率</th>
              </tr>
            </thead>
            <tbody>
              {stats.categories.map((item) => (
                <tr key={item.id}>
                  <td>{item.name}</td>
                  <td>{item.total}</td>
                  <td>{item.easy}</td>
                  <td>{item.medium}</td>
                  <td>{item.hard}</td>
                  <td>{item.unknown}</td>
                  <td>{item.completed}</td>
                  <td>{pct(item.rate)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {personStats.length > 0 && (
            <>
              <h4>人员下钻</h4>
              <table className="table">
                <thead>
                  <tr>
                    <th>成员</th>
                    <th>题量</th>
                    <th>已完成</th>
                    <th>完成率</th>
                  </tr>
                </thead>
                <tbody>
                  {personStats.map((item) => (
                    <tr key={item.id}>
                      <td>{item.name}</td>
                      <td>{item.total}</td>
                      <td>{item.completed}</td>
                      <td>{pct(item.rate)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </>
          )}
          <p className="muted small">完成状态以训练任务「计入完成」为准（Q-P1-02）；无训练任务时显示「未评估」。</p>
        </article>
      )}

      <article className="card">
        <h3>标签</h3>
        {canTag && (
          <div className="form">
            <input placeholder="标签名" value={tagName} onChange={(e) => setTagName(e.target.value)} />
            <select value={tagType} onChange={(e) => setTagType(e.target.value)}>
              {Object.entries(TAG_TYPES).map(([value, label]) => (
                <option key={value} value={value}>
                  {label}
                </option>
              ))}
            </select>
            <button className="primary" type="button" disabled={busy || !tagName.trim()} onClick={() => void createTag()}>
              新增标签
            </button>
          </div>
        )}
        <div className="form">
          {tags.map((tag) => (
            <span key={tag.id} className="badge">
              {tag.name} · {TAG_TYPES[tag.type] ?? tag.type}
              {tag.active ? "" : "（停用）"}
            </span>
          ))}
        </div>
      </article>
    </section>
  );
}