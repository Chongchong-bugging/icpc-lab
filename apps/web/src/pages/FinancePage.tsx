import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Term = { id: string; code: string; name: string };
type Entry = {
  id: string;
  termCode: string;
  occurredOn: string;
  category: string;
  amount: number;
  description: string;
  creatorName: string;
  status: string;
  pendingApprovals: number;
  note: string | null;
};
type Disclosure = { id: string; termCode: string; title: string; content: string };
type Summary = { total: number; pending: number; categories: { category: string; total: number; count: number }[] };

const CATEGORIES = ["EQUIPMENT", "TRAVEL", "COMPETITION", "DAILY", "SERVICE", "OTHER"] as const;
const STATUS_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  PENDING: "审批中",
  APPROVED: "已通过",
  REJECTED: "已驳回",
};

export function FinancePage() {
  const { can } = useAuth();
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [entries, setEntries] = useState<Entry[]>([]);
  const [disclosures, setDisclosures] = useState<Disclosure[]>([]);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [form, setForm] = useState({ category: "COMPETITION", amount: "100", description: "" });
  const [title, setTitle] = useState("");
  const [content, setContent] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async (nextTermId: string) => {
    if (!nextTermId) {
      return;
    }
    try {
      const [entryRows, disclosureRows, summaryRow] = await Promise.all([
        api<Entry[]>(`/api/v1/finance/entries?termId=${nextTermId}`),
        api<Disclosure[]>(`/api/v1/finance/disclosures?termId=${nextTermId}`),
        api<Summary>(`/api/v1/finance/summary?termId=${nextTermId}`),
      ]);
      setEntries(entryRows);
      setDisclosures(disclosureRows);
      setSummary(summaryRow);
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    api<Term[]>("/api/v1/org/terms")
      .then((rows) => {
        setTerms(rows);
        if (rows.length > 0) {
          setTermId(rows[0].id);
          void load(rows[0].id);
        }
      })
      .catch((caught: unknown) => setError(errorText(caught)));
  }, [load]);

  const createEntry = async () => {
    if (!termId) {
      return;
    }
    try {
      await api<Entry>("/api/v1/finance/entries", {
        method: "POST",
        body: JSON.stringify({
          termId,
          category: form.category,
          amount: Number(form.amount),
          description: form.description,
        }),
      });
      setMessage("财务条目已保存为草稿，提交后进入审批。");
      setForm({ ...form, description: "" });
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const submitEntry = async (id: string) => {
    try {
      const entry = await api<Entry>(`/api/v1/finance/entries/${id}/submit`, { method: "POST" });
      setMessage(
        entry.pendingApprovals > 1
          ? "已提交：超过 500 元，需会长与指导老师共同审批。"
          : "已提交：需会长审批。",
      );
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const decide = async (id: string, decision: string) => {
    try {
      await api<Entry>(`/api/v1/finance/entries/${id}/decision`, {
        method: "POST",
        body: JSON.stringify({ decision, comment: decision === "REJECT" ? "材料不足" : null }),
      });
      setMessage(decision === "APPROVE" ? "已同意该条目。" : "已驳回该条目。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const publishDisclosure = async () => {
    if (!termId || !title.trim()) {
      return;
    }
    try {
      await api<Disclosure>("/api/v1/finance/disclosures", {
        method: "POST",
        body: JSON.stringify({ termId, title, content }),
      });
      setMessage("财务公示已发布。");
      setTitle("");
      setContent("");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-31 财务</p>
          <h2>财务账簿与审批</h2>
        </div>
        <label className="field">
          学期
          <select
            value={termId}
            onChange={(event) => {
              setTermId(event.target.value);
              void load(event.target.value);
            }}
          >
            {terms.map((term) => (
              <option key={term.id} value={term.id}>
                {term.code} {term.name}
              </option>
            ))}
          </select>
        </label>
      </header>

      {summary && (
        <article className="card">
          <h3>汇总</h3>
          <p>
            已通过合计 {summary.total} 元；待审批 {summary.pending} 条。
          </p>
          <ul>
            {summary.categories.map((row) => (
              <li key={row.category}>
                {row.category}：{row.total} 元（{row.count} 笔）
              </li>
            ))}
          </ul>
        </article>
      )}

      <article className="card">
        <h3>新建财务条目</h3>
        <label className="field">
          分类
          <select value={form.category} onChange={(event) => setForm({ ...form, category: event.target.value })}>
            {CATEGORIES.map((category) => (
              <option key={category} value={category}>
                {category}
              </option>
            ))}
          </select>
        </label>
        <label className="field">
          金额
          <input value={form.amount} onChange={(event) => setForm({ ...form, amount: event.target.value })} />
        </label>
        <label className="field">
          事由
          <input
            value={form.description}
            onChange={(event) => setForm({ ...form, description: event.target.value })}
            placeholder="如：校赛报名费"
          />
        </label>
        <button className="primary" onClick={createEntry} disabled={!form.description.trim()}>
          保存草稿
        </button>
      </article>

      <article className="card">
        <h3>账簿</h3>
        <table>
          <thead>
            <tr>
              <th>日期</th>
              <th>分类</th>
              <th>金额</th>
              <th>事由</th>
              <th>经手人</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {entries.map((entry) => (
              <tr key={entry.id}>
                <td>{entry.occurredOn}</td>
                <td>{entry.category}</td>
                <td>{entry.amount}</td>
                <td>{entry.description}</td>
                <td>{entry.creatorName}</td>
                <td>{STATUS_TEXT[entry.status] ?? entry.status}</td>
                <td>
                  {entry.status === "DRAFT" && (
                    <button className="ghost" onClick={() => submitEntry(entry.id)}>
                      提交
                    </button>
                  )}
                  {entry.status === "PENDING" && can("report:read") && (
                    <>
                      <button className="ghost" onClick={() => decide(entry.id, "APPROVE")}>
                        同意
                      </button>
                      <button className="ghost" onClick={() => decide(entry.id, "REJECT")}>
                        驳回
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      <article className="card">
        <h3>财务公示</h3>
        <label className="field">
          标题
          <input value={title} onChange={(event) => setTitle(event.target.value)} placeholder="如：2026 秋季账目" />
        </label>
        <label className="field">
          内容
          <textarea value={content} onChange={(event) => setContent(event.target.value)} rows={3} />
        </label>
        <button className="primary" onClick={publishDisclosure} disabled={!title.trim()}>
          发布公示
        </button>
        <ul>
          {disclosures.map((row) => (
            <li key={row.id}>
              {row.title}：{row.content}
            </li>
          ))}
        </ul>
      </article>

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}