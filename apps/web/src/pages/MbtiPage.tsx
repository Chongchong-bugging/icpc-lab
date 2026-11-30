import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Mbti = {
  personId: string;
  personName: string;
  type: string;
  note: string | null;
  visibleScope: string;
  updatedAt: string | null;
};
type Recommendation = {
  personId: string;
  weaknesses: { categoryId: string; categoryName: string; total: number; completed: number; percent: number }[];
  items: {
    problemId: string;
    code: string;
    title: string;
    difficulty: number | null;
    categoryName: string;
    reason: string;
    pinned: boolean;
  }[];
  notes: string[];
};

const TYPES = [
  "INTJ", "INTP", "ENTJ", "ENTP", "INFJ", "INFP", "ENFJ", "ENFP",
  "ISTJ", "ISFJ", "ESTJ", "ESFJ", "ISTP", "ISFP", "ESTP", "ESFP",
];
const SCOPES: Record<string, string> = { SELF: "仅本人", ADVISOR: "指导老师可见", PUBLIC: "公开" };

export function MbtiPage() {
  const { me, can } = useAuth();
  const [mine, setMine] = useState<Mbti | null>(null);
  const [lookupId, setLookupId] = useState("");
  const [viewed, setViewed] = useState<Mbti | null>(null);
  const [form, setForm] = useState({ type: "INTJ", note: "", visibleScope: "SELF" });
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const loadMine = useCallback(async () => {
    try {
      setMine(await api<Mbti>("/api/v1/mbti/me"));
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    if (me) {
      void loadMine();
    }
  }, [me, loadMine]);

  const save = async () => {
    try {
      const saved = await api<Mbti>("/api/v1/mbti/me", {
        method: "PUT",
        body: JSON.stringify(form),
      });
      setMine(saved);
      setMessage("已保存（自愿填写，不作为资格或能力判断依据）。");
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const lookup = async () => {
    try {
      setViewed(await api<Mbti>(`/api/v1/mbti/persons/${lookupId}`));
      setError("");
    } catch (caught) {
      setViewed(null);
      setError(errorText(caught));
    }
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-35 MBTI</p>
          <h2>性格记录（自愿）</h2>
        </div>
      </header>

      <article className="card">
        <h3>我的记录</h3>
        {mine ? (
          <p className="muted">
            当前：{mine.type}（{SCOPES[mine.visibleScope] ?? mine.visibleScope}）
            {mine.note ? `；备注：${mine.note}` : ""}
          </p>
        ) : (
          <p className="muted">尚未填写。该信息自愿填写，不作为选拔或能力判断依据。</p>
        )}
        <label className="field">
          类型
          <select value={form.type} onChange={(event) => setForm({ ...form, type: event.target.value })}>
            {TYPES.map((type) => (
              <option key={type} value={type}>
                {type}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          备注
          <input value={form.note} onChange={(event) => setForm({ ...form, note: event.target.value })} />
        </label>
        <label className="field">
          可见范围
          <select
            value={form.visibleScope}
            onChange={(event) => setForm({ ...form, visibleScope: event.target.value })}
          >
            {Object.entries(SCOPES).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <button className="primary" onClick={save}>
          保存
        </button>
      </article>

      {can("member:read") && (
        <article className="card">
          <h3>查看他人记录</h3>
          <label className="field">
            人员 personId
            <input value={lookupId} onChange={(event) => setLookupId(event.target.value)} />
          </label>
          <button className="ghost" onClick={lookup} disabled={!lookupId.trim()}>
            查询
          </button>
          {viewed && (
            <p>
              {viewed.personName}：{viewed.type}（{SCOPES[viewed.visibleScope] ?? viewed.visibleScope}）
            </p>
          )}
        </article>
      )}

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}

export function RecommendationsPage() {
  const { can } = useAuth();
  const [mine, setMine] = useState<Recommendation | null>(null);
  const [personId, setPersonId] = useState("");
  const [manual, setManual] = useState<Recommendation | null>(null);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const loadMine = useCallback(async () => {
    try {
      setMine(await api<Recommendation>("/api/v1/recommendations/me"));
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    void loadMine();
  }, [loadMine]);

  const loadPerson = async () => {
    try {
      setManual(await api<Recommendation>(`/api/v1/recommendations/persons/${personId}`));
      setError("");
    } catch (caught) {
      setManual(null);
      setError(errorText(caught));
    }
  };

  const adjust = async (problemId: string, action: string) => {
    try {
      await api<void>("/api/v1/recommendations/adjustments", {
        method: "POST",
        body: JSON.stringify({
          problemId,
          action,
          reason: action === "HIDE" ? "已掌握，人工隐藏" : "重点关注，人工置顶",
        }),
      });
      setMessage(action === "HIDE" ? "已隐藏该推荐题。" : "已置顶该推荐题。");
      await loadMine();
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const renderList = (data: Recommendation | null) => {
    if (!data) {
      return null;
    }
    return (
      <>
        <h4>薄弱知识点</h4>
        <ul>
          {data.weaknesses.map((row) => (
            <li key={row.categoryId}>
              {row.categoryName}：完成率 {row.percent}%（{row.completed}/{row.total}）
            </li>
          ))}
        </ul>
        <h4>推荐题目</h4>
        <table>
          <thead>
            <tr>
              <th>编码</th>
              <th>标题</th>
              <th>知识点</th>
              <th>推荐依据</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((item) => (
              <tr key={item.problemId}>
                <td>{item.code}</td>
                <td>
                  {item.pinned ? "★ " : ""}
                  {item.title}
                </td>
                <td>{item.categoryName}</td>
                <td>{item.reason}</td>
                <td>
                  {can("problem:write") && (
                    <>
                      <button className="ghost" onClick={() => adjust(item.problemId, "PIN")}>
                        置顶
                      </button>
                      <button className="ghost" onClick={() => adjust(item.problemId, "HIDE")}>
                        隐藏
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {data.notes.length > 0 && (
          <ul>
            {data.notes.map((note) => (
              <li key={note} className="muted">
                {note}
              </li>
            ))}
          </ul>
        )}
      </>
    );
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-36 推荐</p>
          <h2>训练题推荐</h2>
        </div>
      </header>

      <article className="card">
        <h3>我的推荐</h3>
        {renderList(mine) ?? null}
      </article>

      {can("report:read") && (
        <article className="card">
          <h3>查看他人推荐</h3>
          <label className="field">
            人员 personId
            <input value={personId} onChange={(event) => setPersonId(event.target.value)} />
          </label>
          <button className="ghost" onClick={loadPerson} disabled={!personId.trim()}>
            查询
          </button>
          {renderList(manual)}
        </article>
      )}

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}