import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Report = { jobType: string; title: string; headers: string[]; formats: string[] };
type JobView = {
  id: string;
  jobType: string;
  format: string;
  filtersJson?: string;
  status: string;
  requestedBy?: string;
  requestedAt?: string;
  approvedBy?: string;
  approvedAt?: string;
  rejectReason?: string;
  rowCount?: number;
  fileId?: string;
  errorMessage?: string;
};
type DownloadView = { id: string; jobType: string; status: string; rowCount: number; originalName?: string; downloadUrl: string };

const STATUS_TEXT: Record<string, string> = {
  PENDING: "待审批",
  APPROVED: "已批准",
  REJECTED: "已驳回",
  COMPLETED: "已生成",
  FAILED: "生成失败",
};

export function ExportsPage() {
  const { can } = useAuth();
  const [catalog, setCatalog] = useState<Report[]>([]);
  const [mine, setMine] = useState<JobView[]>([]);
  const [pending, setPending] = useState<JobView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [jobType, setJobType] = useState("");
  const [filtersJson, setFiltersJson] = useState("");
  const [reasons, setReasons] = useState<Record<string, string>>({});

  const load = useCallback(async () => {
    try {
      const requests: Promise<unknown>[] = [api<JobView[]>("/api/v1/exports")];
      if (can("export:approve")) {
        requests.push(api<JobView[]>("/api/v1/exports/all?status=PENDING"));
      }
      const [myJobs, pendingJobs] = (await Promise.all(requests)) as [JobView[], JobView[] | undefined];
      setMine(myJobs);
      setPending(pendingJobs ?? []);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [can]);

  useEffect(() => {
    void load();
    api<Report[]>("/api/v1/exports/catalog")
      .then((list) => {
        setCatalog(list);
        if (list.length > 0) {
          setJobType(list[0].jobType);
        }
      })
      .catch((cause: unknown) => setError(errorText(cause)));
  }, [load]);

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

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-30 · 竞赛与导出</p>
        <h1>报表导出</h1>
        <p className="muted">
          导出需单独授权：申请 → 审批（申请人不得自批）→ 惰性生成 CSV。导出与页面同源、同等权限，范围在服务端冻结。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <div className="grid">
        <article className="card">
          <h2>申请导出</h2>
          {catalog.length === 0 && <p className="muted">当前角色没有可用的报表。</p>}
          {catalog.length > 0 && (
            <>
              <label className="field">
                <span className="muted small">报表</span>
                <select value={jobType} onChange={(event) => setJobType(event.target.value)}>
                  {catalog.map((report) => (
                    <option key={report.jobType} value={report.jobType}>
                      {report.title}
                    </option>
                  ))}
                </select>
              </label>
              <p className="muted small">列：{(catalog.find((item) => item.jobType === jobType)?.headers ?? []).join(" / ")}</p>
              <label className="field">
                <span className="muted small">筛选条件 JSON（可选，如 {"{\"from\":\"2026-09-01\"}"}）</span>
                <textarea rows={3} value={filtersJson} onChange={(event) => setFiltersJson(event.target.value)} />
              </label>
              <button
                type="button"
                className="primary"
                disabled={busy || !jobType}
                onClick={() =>
                  void act(
                    () =>
                      api("/api/v1/exports", {
                        method: "POST",
                        body: JSON.stringify({ jobType, format: "CSV", filtersJson: filtersJson.trim() || null }),
                      }),
                    "导出申请已提交，等待审批。",
                  )
                }
              >
                提交申请
              </button>
            </>
          )}
        </article>

        <article className="card">
          <h2>我的导出</h2>
          <table>
            <thead>
              <tr>
                <th>报表</th>
                <th>状态</th>
                <th>行数</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {mine.map((job) => (
                <tr key={job.id}>
                  <td>{job.jobType}</td>
                  <td>
                    {STATUS_TEXT[job.status] ?? job.status}
                    {job.rejectReason && <span className="muted small">（{job.rejectReason}）</span>}
                  </td>
                  <td>{job.rowCount ?? "—"}</td>
                  <td>
                    {job.status !== "REJECTED" && job.status !== "PENDING" && (
                      <button
                        type="button"
                        className="ghost"
                        disabled={busy}
                        onClick={() =>
                          void api<DownloadView>(`/api/v1/exports/${job.id}/download`)
                            .then((body) => {
                              window.open(body.downloadUrl, "_blank", "noopener");
                              setNotice(`已生成 ${body.rowCount} 行，开始下载。`);
                              return load();
                            })
                            .catch((cause: unknown) => setError(errorText(cause)))
                        }
                      >
                        下载
                      </button>
                    )}
                  </td>
                </tr>
              ))}
              {mine.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    暂无导出记录。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
      </div>

      {can("export:approve") && (
        <article className="card">
          <h2>待审批导出</h2>
          <table>
            <thead>
              <tr>
                <th>报表</th>
                <th>申请时间</th>
                <th>驳回原因</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {pending.map((job) => (
                <tr key={job.id}>
                  <td>{job.jobType}</td>
                  <td>{job.requestedAt ?? "—"}</td>
                  <td>
                    <input
                      placeholder="驳回时必填"
                      value={reasons[job.id] ?? ""}
                      onChange={(event) => setReasons((prev) => ({ ...prev, [job.id]: event.target.value }))}
                    />
                  </td>
                  <td>
                    <button
                      type="button"
                      className="primary"
                      disabled={busy}
                      onClick={() =>
                        void act(() => api(`/api/v1/exports/${job.id}/approve`, { method: "POST" }), "已批准导出。")
                      }
                    >
                      批准
                    </button>
                    <button
                      type="button"
                      className="ghost"
                      disabled={busy || !(reasons[job.id] ?? "").trim()}
                      onClick={() =>
                        void act(
                          () =>
                            api(`/api/v1/exports/${job.id}/reject`, {
                              method: "POST",
                              body: JSON.stringify({ reason: reasons[job.id] }),
                            }),
                          "已驳回导出。",
                        )
                      }
                    >
                      驳回
                    </button>
                  </td>
                </tr>
              ))}
              {pending.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    没有待审批的导出。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </article>
      )}
    </section>
  );
}