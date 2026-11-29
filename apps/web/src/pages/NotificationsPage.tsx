import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";

type Notification = {
  id: string;
  type: string;
  title: string;
  body?: string;
  bizType?: string;
  bizId?: string;
  read: boolean;
  createdAt?: string;
};

export function NotificationsPage() {
  const [rows, setRows] = useState<Notification[]>([]);
  const [unread, setUnread] = useState(0);
  const [onlyUnread, setOnlyUnread] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const reload = useCallback(async () => {
    try {
      const [list, counter] = await Promise.all([
        api<Notification[]>(`/api/v1/notifications?unreadOnly=${onlyUnread ? "true" : "false"}`),
        api<{ unread: number }>("/api/v1/notifications/unread-count"),
      ]);
      setRows(list);
      setUnread(counter.unread);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [onlyUnread]);

  useEffect(() => {
    void reload();
  }, [reload]);

  const act = async (fn: () => Promise<unknown>) => {
    setBusy(true);
    try {
      await fn();
      await reload();
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-28 · 个人域</p>
        <h1>通知</h1>
        <p className="muted">站内通知记录与业务动作一一对应，不随业务数据删除而消失。</p>
      </header>

      {error && <p className="error">{error}</p>}

      <div className="toolbar">
        <label className="field">
          <span className="muted small">筛选</span>
          <select value={onlyUnread ? "unread" : "all"} onChange={(event) => setOnlyUnread(event.target.value === "unread")}>
            <option value="all">全部</option>
            <option value="unread">仅未读（{unread}）</option>
          </select>
        </label>
        <button
          type="button"
          className="ghost"
          disabled={busy || unread === 0}
          onClick={() => void act(() => api("/api/v1/notifications/read-all", { method: "POST" }))}
        >
          全部标为已读
        </button>
      </div>

      {rows.length === 0 && <p className="muted">没有通知。</p>}

      {rows.map((row) => (
        <article key={row.id} className="panel">
          <div className="toolbar">
            <strong className={row.read ? "muted" : undefined}>{row.title}</strong>
            <span className="small muted">
              {row.type} · {row.createdAt ?? "—"}
            </span>
            {!row.read && (
              <button
                type="button"
                className="ghost"
                disabled={busy}
                onClick={() => void act(() => api(`/api/v1/notifications/${row.id}/read`, { method: "POST" }))}
              >
                标为已读
              </button>
            )}
          </div>
          {row.body && <p className="small">{row.body}</p>}
          {row.bizType && (
            <p className="muted small">
              关联业务：{row.bizType} / {row.bizId}
            </p>
          )}
        </article>
      ))}
    </section>
  );
}