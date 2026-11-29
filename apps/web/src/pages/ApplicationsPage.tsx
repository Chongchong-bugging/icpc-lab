import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type VersionView = {
  versionNo: number;
  snapshot?: string;
  changeSummary?: string;
  createdAt?: string;
};

type ReviewView = {
  versionNo: number;
  decision?: string;
  comment?: string;
  reason?: string;
  reviewedAt?: string;
};

type ApplicationView = {
  id: string;
  type: string;
  status: string;
  currentVersion: number;
  channel?: string;
  submittedAt?: string;
  decidedAt?: string;
  effectiveAt?: string;
  versions?: VersionView[];
  reviews?: ReviewView[];
};

const TYPE_TEXT: Record<string, string> = {
  JOIN: "入会",
  TRANSFER: "转入",
  EXIT: "退出",
};

const STATUS_TEXT: Record<string, string> = {
  DRAFT: "草稿",
  SUBMITTED: "已提交",
  PROCESSING: "审核中",
  APPROVED: "已通过",
  REJECTED: "已驳回",
  RETURNED: "退回修改",
  WITHDRAWN: "已撤回",
  EFFECTED: "已生效",
};

const DECISION_TEXT: Record<string, string> = {
  APPROVE: "通过",
  REJECT: "驳回",
  RETURN: "退回修改",
};

export function ApplicationsPage() {
  const { can } = useAuth();
  const [mine, setMine] = useState<ApplicationView[]>([]);
  const [pending, setPending] = useState<ApplicationView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [type, setType] = useState("JOIN");
  const [channel, setChannel] = useState("GENERAL");
  const [form, setForm] = useState("");
  const [reason, setReason] = useState("");
  const [comments, setComments] = useState<Record<string, string>>({});

  const reload = useCallback(async () => {
    try {
      const list = await api<ApplicationView[]>("/api/v1/applications/mine");
      setMine(list);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
    if (can("application:review")) {
      try {
        setPending(await api<ApplicationView[]>("/api/v1/applications/pending"));
      } catch (cause) {
        setError(errorText(cause));
      }
    }
  }, [can]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await reload();
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const create = async () => {
    if (!form.trim()) {
      setError("申请材料不能为空（JSON 或说明文字）");
      return;
    }
    await act(
      () =>
        api("/api/v1/applications", {
          method: "POST",
          body: JSON.stringify({ type, channel, form, reason }),
        }),
      "申请草稿已创建，请提交审核。",
    );
    setForm("");
    setReason("");
  };

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-28 · 个人域</p>
        <h1>入会 / 退出申请</h1>
        <p className="muted">
          草稿可修改，提交后进入审批；退回的申请可修改后重新提交。申请人与审批人不能是同一人。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {can("application:create") && (
        <article className="card">
          <h2>新建申请</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">类型</span>
              <select value={type} onChange={(event) => setType(event.target.value)}>
                <option value="JOIN">入会</option>
                <option value="TRANSFER">转入</option>
                <option value="EXIT">退出（需提前 15 个工作日告知）</option>
              </select>
            </label>
            <label className="field">
              <span className="muted small">渠道</span>
              <input value={channel} onChange={(event) => setChannel(event.target.value)} />
            </label>
          </div>
          <label className="field">
            <span className="muted small">材料 / 表单（文本或 JSON）</span>
            <textarea rows={4} value={form} onChange={(event) => setForm(event.target.value)} />
          </label>
          <label className="field">
            <span className="muted small">申请说明</span>
            <input value={reason} onChange={(event) => setReason(event.target.value)} />
          </label>
          <button type="button" className="primary" disabled={busy} onClick={() => void create()}>
            保存草稿
          </button>
        </article>
      )}

      <article className="card">
        <h2>我的申请</h2>
        {mine.length === 0 && <p className="muted">暂无申请记录。</p>}
        {mine.map((application) => {
          const editable = application.status === "DRAFT" || application.status === "RETURNED";
          return (
            <div key={application.id} className="panel">
              <div className="toolbar">
                <strong>
                  {TYPE_TEXT[application.type] ?? application.type} · v{application.currentVersion}
                </strong>
                <span className="small">{STATUS_TEXT[application.status] ?? application.status}</span>
                {editable && (
                  <button
                    type="button"
                    className="primary"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () => api(`/api/v1/applications/${application.id}/submit`, { method: "POST" }),
                        "已提交，等待审批。",
                      )
                    }
                  >
                    提交
                  </button>
                )}
                {(application.status === "SUBMITTED" || application.status === "PROCESSING") && (
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/applications/${application.id}/withdraw`, {
                            method: "POST",
                            body: JSON.stringify({ reason: "本人撤回" }),
                          }),
                        "已撤回。",
                      )
                    }
                  >
                    撤回
                  </button>
                )}
                {application.status === "APPROVED" && can("member:write") && (
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/applications/${application.id}/effect`, {
                            method: "POST",
                            body: JSON.stringify({ reason: "审批通过后生效" }),
                          }),
                        "已生效。",
                      )
                    }
                  >
                    生效
                  </button>
                )}
              </div>
              <p className="muted small">
                提交：{application.submittedAt ?? "—"} · 审批：{application.decidedAt ?? "—"} · 生效：
                {application.effectiveAt ?? "—"}
              </p>
              {(application.versions ?? []).length > 0 && (
                <table>
                  <thead>
                    <tr>
                      <th>版本</th>
                      <th>变更说明</th>
                      <th>时间</th>
                      <th>材料</th>
                    </tr>
                  </thead>
                  <tbody>
                    {(application.versions ?? []).map((version) => (
                      <tr key={version.versionNo}>
                        <td>v{version.versionNo}</td>
                        <td>{version.changeSummary ?? "—"}</td>
                        <td>{version.createdAt ?? "—"}</td>
                        <td className="small">{version.snapshot ?? "—"}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
              {(application.reviews ?? []).length > 0 && (
                <p className="small muted">
                  {application.reviews
                    ?.map(
                      (review) =>
                        `v${review.versionNo} ${DECISION_TEXT[review.decision ?? ""] ?? review.decision ?? ""}：${
                          review.comment ?? "—"
                        }`,
                    )
                    .join("；")}
                </p>
              )}
            </div>
          );
        })}
      </article>

      {can("application:review") && (
        <article className="card">
          <h2>待我审批</h2>
          {pending.length === 0 && <p className="muted">暂无待审批申请。</p>}
          {pending.map((application) => (
            <div key={application.id} className="panel">
              <div className="toolbar">
                <strong>
                  {TYPE_TEXT[application.type] ?? application.type} · v{application.currentVersion}
                </strong>
                <span className="small">{STATUS_TEXT[application.status] ?? application.status}</span>
              </div>
              <label className="field">
                <span className="muted small">审批意见</span>
                <input
                  value={comments[application.id] ?? ""}
                  onChange={(event) =>
                    setComments((current) => ({ ...current, [application.id]: event.target.value }))
                  }
                />
              </label>
              <div className="toolbar">
                {(["APPROVE", "RETURN", "REJECT"] as const).map((decision) => (
                  <button
                    key={decision}
                    type="button"
                    className={decision === "APPROVE" ? "primary" : "ghost"}
                    disabled={busy}
                    onClick={() =>
                      void act(
                        () =>
                          api(`/api/v1/applications/${application.id}/review`, {
                            method: "POST",
                            body: JSON.stringify({
                              decision,
                              comment: comments[application.id] ?? "",
                              reason: DECISION_TEXT[decision],
                            }),
                          }),
                        `已${DECISION_TEXT[decision]}。`,
                      )
                    }
                  >
                    {DECISION_TEXT[decision]}
                  </button>
                ))}
              </div>
            </div>
          ))}
        </article>
      )}
    </section>
  );
}