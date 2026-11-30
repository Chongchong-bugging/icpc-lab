import { useCallback, useEffect, useMemo, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type AttributeView = { id: string; code: string; name: string; valueType: string; required: boolean };
type RelationView = { id: string; prerequisiteId: string; prerequisiteName?: string; note?: string };
type CategoryView = {
  id: string;
  code: string;
  name: string;
  shortName?: string;
  description?: string;
  parentId?: string;
  stage?: number;
  suggestedDifficulty?: string;
  sortOrder?: number;
  active: boolean;
  mergedIntoId?: string;
  attributes: AttributeView[];
  relations: RelationView[];
};

const STAGE_TEXT: Record<number, string> = { 1: "一级", 2: "二级", 3: "三级" };
type RouteStep = {
  order: number;
  id: string;
  code: string;
  name: string;
  stage?: number | null;
  target: boolean;
  downstream: boolean;
  prerequisites: string[];
};
type RouteView = { categoryId: string; categoryName: string; steps: RouteStep[] };

export function CategoryPage() {
  const { can } = useAuth();
  const canWrite = can("category:write");

  const [categories, setCategories] = useState<CategoryView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [routeId, setRouteId] = useState("");
  const [route, setRoute] = useState<RouteView | null>(null);

  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [parentId, setParentId] = useState("");
  const [description, setDescription] = useState("");
  const [difficulty, setDifficulty] = useState("");

  const load = useCallback(async () => {
    try {
      setCategories(await api<CategoryView[]>("/api/v1/algorithm-categories"));
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const byId = useMemo(() => new Map(categories.map((item) => [item.id, item])), [categories]);

  const ordered = useMemo(() => {
    const children = new Map<string, CategoryView[]>();
    const roots: CategoryView[] = [];
    for (const item of categories) {
      if (item.parentId && byId.has(item.parentId)) {
        const bucket = children.get(item.parentId) ?? [];
        bucket.push(item);
        children.set(item.parentId, bucket);
      } else {
        roots.push(item);
      }
    }
    const sort = (list: CategoryView[]) =>
      list.sort((left, right) => (left.sortOrder ?? 0) - (right.sortOrder ?? 0) || left.code.localeCompare(right.code));
    const flat: CategoryView[] = [];
    const walk = (list: CategoryView[]) => {
      for (const item of sort(list)) {
        flat.push(item);
        const kids = children.get(item.id);
        if (kids && kids.length > 0) {
          walk(kids);
        }
      }
    };
    walk(roots);
    return flat;
  }, [categories, byId]);

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await load();
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const create = () =>
    act(
      () =>
        api("/api/v1/algorithm-categories", {
          method: "POST",
          body: JSON.stringify({
            code: code.trim(),
            name: name.trim(),
            parentId: parentId || null,
            description: description.trim() || null,
            suggestedDifficulty: difficulty || null,
          }),
        }),
      "分类已创建（目录最多三级）。",
    );

  const deactivate = (id: string) => {
    const reason = window.prompt("停用原因（进入审计；被引用的分类只能停用或合并）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/algorithm-categories/${id}/deactivate`, {
          method: "POST",
          body: JSON.stringify({ reason: reason.trim() }),
        }),
      "分类已停用。",
    );
  };

  const showRoute = async (id: string) => {
    if (!id) {
      return;
    }
    setRouteId(id);
    try {
      setRoute(await api<RouteView>(`/api/v1/algorithm-categories/${id}/route`));
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  const merge = (id: string) => {
    const target = window.prompt("合并目标分类 id（必须是同级分类）：", "");
    if (!target || !target.trim()) {
      return;
    }
    const reason = window.prompt("合并原因（进入审计）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/algorithm-categories/${id}/merge`, {
          method: "POST",
          body: JSON.stringify({ targetId: target.trim(), reason: reason.trim() }),
        }),
      "分类已合并，历史引用已指向目标分类。",
    );
  };

  const addRelation = (id: string) => {
    const prerequisite = window.prompt("前置分类 id：", "");
    if (!prerequisite || !prerequisite.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/algorithm-categories/${id}/relations`, {
          method: "POST",
          body: JSON.stringify({ prerequisiteId: prerequisite.trim() }),
        }),
      "前置关系已建立（成环会被拒绝）。",
    );
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">管理域</p>
          <h2>算法目录</h2>
        </div>
        <button className="ghost" type="button" onClick={() => void load()} disabled={busy}>
          刷新
        </button>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {canWrite && (
        <article className="card">
          <h3>新增分类</h3>
          <div className="form">
            <input placeholder="编码（如 DP-GRAPH）" value={code} onChange={(e) => setCode(e.target.value)} />
            <input placeholder="名称" value={name} onChange={(e) => setName(e.target.value)} />
            <select value={parentId} onChange={(e) => setParentId(e.target.value)}>
              <option value="">作为一级分类</option>
              {categories
                .filter((item) => item.active && (item.stage ?? 1) < 3)
                .map((item) => (
                  <option key={item.id} value={item.id}>
                    {item.code} {item.name}
                  </option>
                ))}
            </select>
            <select value={difficulty} onChange={(e) => setDifficulty(e.target.value)}>
              <option value="">难度提示（可选）</option>
              <option value="EASY">EASY</option>
              <option value="MEDIUM">MEDIUM</option>
              <option value="HARD">HARD</option>
            </select>
            <input placeholder="说明（可选）" value={description} onChange={(e) => setDescription(e.target.value)} />
            <button className="primary" type="button" disabled={busy || !code.trim() || !name.trim()} onClick={() => void create()}>
              新增
            </button>
          </div>
        </article>
      )}

      <article className="card">
        <h3>目录树</h3>
        <table className="table">
          <thead>
            <tr>
              <th>层级</th>
              <th>编码</th>
              <th>名称</th>
              <th>属性</th>
              <th>前置</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {ordered.map((item) => (
              <tr key={item.id}>
                <td>{STAGE_TEXT[item.stage ?? 1] ?? item.stage}</td>
                <td style={{ paddingLeft: `${((item.stage ?? 1) - 1) * 18 + 8}px` }}>{item.code}</td>
                <td>{item.name}</td>
                <td>{item.attributes.length > 0 ? item.attributes.map((attr) => attr.name).join("、") : "-"}</td>
                <td>
                  {item.relations.length > 0
                    ? item.relations.map((relation) => relation.prerequisiteName ?? relation.prerequisiteId).join("、")
                    : "-"}
                </td>
                <td>{item.mergedIntoId ? "已合并" : item.active ? "启用" : "停用"}</td>
                <td>
                  {canWrite && item.active && (
                    <>
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void addRelation(item.id)}>
                        前置
                      </button>
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void merge(item.id)}>
                        合并
                      </button>
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void deactivate(item.id)}>
                        停用
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {ordered.length === 0 && <p className="muted">目录为空，先建一级分类。</p>}
      </article>

      <article className="card">
        <h3>学习路线（FR-39）</h3>
        <div className="form">
          <select value={routeId} onChange={(e) => void showRoute(e.target.value)}>
            <option value="">选择知识点查看学习路线</option>
            {categories
              .filter((item) => item.active)
              .map((item) => (
                <option key={item.id} value={item.id}>
                  {item.code} {item.name}
                </option>
              ))}
          </select>
          <button className="ghost" type="button" disabled={!routeId} onClick={() => void showRoute(routeId)}>
            刷新路线
          </button>
        </div>
        {route && (
          <>
            <p className="muted small">
              目标：{route.categoryName}；路线按「前置 → 目标 → 直接后继」排序，环路在写入时即被拒绝（DOM-20）。
            </p>
            <table className="table">
              <thead>
                <tr>
                  <th>顺序</th>
                  <th>知识点</th>
                  <th>角色</th>
                  <th>前置</th>
                </tr>
              </thead>
              <tbody>
                {route.steps.map((step) => (
                  <tr key={step.id}>
                    <td>{step.order}</td>
                    <td>
                      {step.code} {step.name}
                    </td>
                    <td>{step.target ? "目标" : step.downstream ? "后继" : "前置"}</td>
                    <td>{step.prerequisites.length > 0 ? step.prerequisites.join("、") : "-"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </article>
    </section>
  );
}