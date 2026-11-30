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
  active: boolean;
  algorithms: AlgorithmRow[];
  tags: TagView[];
};
type CategoryView = { id: string; code: string; name: string; parentId?: string; stage?: number; active: boolean };

const TAG_TYPES: Record<string, string> = {
  SOURCE: "来源",
  SKILL: "技能",
  CONTEST: "赛事",
  OTHER: "其他",
};

export function ProblemsPage() {
  const { can } = useAuth();
  const canWrite = can("problem:write");
  const canTag = can("category:write");

  const [problems, setProblems] = useState<ProblemView[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [keyword, setKeyword] = useState("");
  const [tags, setTags] = useState<TagView[]>([]);
  const [categories, setCategories] = useState<CategoryView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [code, setCode] = useState("");
  const [title, setTitle] = useState("");
  const [source, setSource] = useState("");
  const [link, setLink] = useState("");
  const [difficulty, setDifficulty] = useState("");
  const [statement, setStatement] = useState("");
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
      const body = await api<PageResponse<ProblemView>>(`/api/v1/problems?${query.toString()}`);
      setProblems(body.items);
      setTotal(body.total);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [page, keyword]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    api<TagView[]>("/api/v1/tags")
      .then(setTags)
      .catch(() => setTags([]));
    api<CategoryView[]>("/api/v1/algorithm-categories")
      .then((list) => setCategories(list.filter((item) => item.active)))
      .catch(() => setCategories([]));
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
    setPrimaryCategoryId("");
    setSecondaryCategoryId("");
    setTagIds([]);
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
            algorithms,
            tagIds,
            reason: "题目录入",
          }),
        }),
      "题目已创建（恰一主算法）。",
    ).then((ok) => {
      if (ok) {
        resetForm();
      }
    });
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

  const toggleTag = (id: string) =>
    setTagIds((current) => (current.includes(id) ? current.filter((item) => item !== id) : [...current, id]));

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">题库</p>
          <h2>题目与标签</h2>
        </div>
        <div className="form">
          <input placeholder="搜索编码/标题" value={keyword} onChange={(e) => setKeyword(e.target.value)} />
          <button className="ghost" type="button" onClick={() => setPage(0)}>
            搜索
          </button>
        </div>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {canWrite && (
        <article className="card">
          <h3>新增题目</h3>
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
          <h3>
            题目列表（{total}）
          </h3>
          <div className="form">
            <button className="ghost" type="button" disabled={page === 0} onClick={() => setPage((current) => current - 1)}>
              上一页
            </button>
            <span className="muted small">
              {page + 1} / {totalPages}
            </span>
            <button className="ghost" type="button" disabled={page + 1 >= totalPages} onClick={() => setPage((current) => current + 1)}>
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
              <th>标签</th>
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
                  {item.algorithms.map((algorithm) => `${algorithm.categoryCode || algorithm.categoryName}${algorithm.primary ? "（主）" : ""}`).join("、") ||
                    "-"}
                </td>
                <td>{item.tags.map((tag) => tag.name).join("、") || "-"}</td>
                <td>{item.active ? "启用" : "停用"}</td>
                <td>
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