import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";

type Term = { id: string; code: string; name: string };
type Activity = {
  id: string;
  termCode: string;
  title: string;
  plannedOn: string | null;
  place: string | null;
  purpose: string | null;
  status: string;
  schoolApprovalRef: string | null;
  summary: string | null;
};

const STATUS_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  SUBMITTED: "待审核",
  APPROVED: "可开展",
  REJECTED: "已驳回",
  FINISHED: "已结束",
};

export function ActivitiesPage() {
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [rows, setRows] = useState<Activity[]>([]);
  const [form, setForm] = useState({ title: "", plannedOn: "", place: "", purpose: "" });
  const [refs, setRefs] = useState<Record<string, string>>({});
  const [summaries, setSummaries] = useState<Record<string, string>>({});
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async (nextTermId: string) => {
    if (!nextTermId) {
      return;
    }
    try {
      setRows(await api<Activity[]>(`/api/v1/activities?termId=${nextTermId}`));
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    api<Term[]>("/api/v1/org/terms")
      .then((terms2) => {
        setTerms(terms2);
        if (terms2.length > 0) {
          setTermId(terms2[0].id);
          void load(terms2[0].id);
        }
      })
      .catch((caught: unknown) => setError(errorText(caught)));
  }, [load]);

  const create = async () => {
    try {
      await api<Activity>("/api/v1/activities", {
        method: "POST",
        body: JSON.stringify({
          termId,
          title: form.title,
          plannedOn: form.plannedOn || null,
          place: form.place || null,
          purpose: form.purpose || null,
        }),
      });
      setMessage("活动已保存为草稿。");
      setForm({ title: "", plannedOn: "", place: "", purpose: "" });
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const submit = async (id: string) => {
    try {
      await api<Activity>(`/api/v1/activities/${id}/submit`, { method: "POST" });
      setMessage("已提交理事会审核。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const approve = async (id: string) => {
    try {
      await api<Activity>(`/api/v1/activities/${id}/approve`, {
        method: "POST",
        body: JSON.stringify({ schoolApprovalRef: refs[id] ?? "", note: null }),
      });
      setMessage("校方批准资料已登记，活动标记为可开展。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const finish = async (id: string) => {
    try {
      await api<Activity>(`/api/v1/activities/${id}/finish`, {
        method: "POST",
        body: JSON.stringify({ summary: summaries[id] ?? "" }),
      });
      setMessage("活动总结已归档。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-33 对外活动</p>
          <h2>活动策划与校方批准</h2>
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

      <article className="card">
        <h3>新建活动</h3>
        <label className="field">
          标题
          <input value={form.title} onChange={(event) => setForm({ ...form, title: event.target.value })} />
        </label>
        <label className="field">
          计划日期
          <input type="date" value={form.plannedOn} onChange={(event) => setForm({ ...form, plannedOn: event.target.value })} />
        </label>
        <label className="field">
          地点
          <input value={form.place} onChange={(event) => setForm({ ...form, place: event.target.value })} />
        </label>
        <label className="field">
          目的
          <input value={form.purpose} onChange={(event) => setForm({ ...form, purpose: event.target.value })} />
        </label>
        <button className="primary" onClick={create} disabled={!termId || !form.title.trim()}>
          保存草稿
        </button>
      </article>

      <article className="card">
        <h3>活动列表</h3>
        <table>
          <thead>
            <tr>
              <th>标题</th>
              <th>计划日期</th>
              <th>状态</th>
              <th>校方批准文号</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {rows.map((row) => (
              <tr key={row.id}>
                <td>{row.title}</td>
                <td>{row.plannedOn ?? "—"}</td>
                <td>{STATUS_TEXT[row.status] ?? row.status}</td>
                <td>{row.schoolApprovalRef ?? "未登记"}</td>
                <td>
                  {row.status === "DRAFT" && (
                    <button className="ghost" onClick={() => submit(row.id)}>
                      提交审核
                    </button>
                  )}
                  {row.status === "SUBMITTED" && (
                    <>
                      <input
                        placeholder="校方批准文号"
                        value={refs[row.id] ?? ""}
                        onChange={(event) => setRefs({ ...refs, [row.id]: event.target.value })}
                      />
                      <button className="ghost" onClick={() => approve(row.id)}>
                        登记批准
                      </button>
                    </>
                  )}
                  {row.status === "APPROVED" && (
                    <>
                      <input
                        placeholder="活动总结"
                        value={summaries[row.id] ?? ""}
                        onChange={(event) => setSummaries({ ...summaries, [row.id]: event.target.value })}
                      />
                      <button className="ghost" onClick={() => finish(row.id)}>
                        结束并归档
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </article>

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}