import { useEffect, useState } from "react";
import { api, errorText } from "../api";

type Semester = {
  id: string;
  code?: string;
  name?: string;
  startDate?: string;
  endDate?: string;
};

type Registration = {
  id: string;
  personId: string;
  personName?: string;
  semesterId: string;
  status: string;
  assessment?: string;
  note?: string;
  assessedAt?: string;
};

const STATUS_TEXT: Record<string, string> = {
  PENDING: "待注册",
  REGISTERED: "已注册",
  DECLINED: "本学期不注册",
};

export function RegistrationsPage() {
  const [semesters, setSemesters] = useState<Semester[]>([]);
  const [semesterId, setSemesterId] = useState<string>("");
  const [rows, setRows] = useState<Registration[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let alive = true;
    api<Semester[]>("/api/v1/org/semesters")
      .then((list) => {
        if (!alive) {
          return;
        }
        setSemesters(list);
        if (list.length > 0) {
          setSemesterId(list[0].id);
        }
      })
      .catch((cause: unknown) => {
        if (alive) {
          setError(errorText(cause));
        }
      });
    return () => {
      alive = false;
    };
  }, []);

  const reload = async (target: string) => {
    if (!target) {
      return;
    }
    try {
      const list = await api<Registration[]>(`/api/v1/semester-registrations?semesterId=${target}`);
      setRows(list);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  useEffect(() => {
    void reload(semesterId);
  }, [semesterId]);

  const act = async (fn: () => Promise<unknown>) => {
    setBusy(true);
    try {
      await fn();
      await reload(semesterId);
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
        <h1>学期注册</h1>
        <p className="muted">每学期需本人确认注册；未注册不参与该学期的训练与考核。</p>
      </header>

      <div className="toolbar">
        <label className="field">
          <span className="muted small">学期</span>
          <select value={semesterId} onChange={(event) => setSemesterId(event.target.value)}>
            {semesters.map((semester) => (
              <option key={semester.id} value={semester.id}>
                {semester.name ?? semester.code ?? semester.id}
                {semester.startDate ? `（${semester.startDate} 起）` : ""}
              </option>
            ))}
          </select>
        </label>
        <button
          type="button"
          className="primary"
          disabled={busy || !semesterId}
          onClick={() =>
            void act(() =>
              api("/api/v1/semester-registrations", {
                method: "POST",
                body: JSON.stringify({ semesterId }),
              }),
            )
          }
        >
          确认注册
        </button>
      </div>

      {error && <p className="error">{error}</p>}

      <table>
        <thead>
          <tr>
            <th>成员</th>
            <th>学期</th>
            <th>状态</th>
            <th>考核</th>
            <th>备注</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.id}>
              <td>{row.personName ?? row.personId}</td>
              <td>{semesters.find((semester) => semester.id === row.semesterId)?.name ?? row.semesterId}</td>
              <td>{STATUS_TEXT[row.status] ?? row.status}</td>
              <td>{row.assessment ?? "—"}</td>
              <td>{row.note ?? "—"}</td>
              <td>
                {row.status === "REGISTERED" && (
                  <button
                    type="button"
                    className="ghost"
                    disabled={busy}
                    onClick={() =>
                      void act(() =>
                        api(`/api/v1/semester-registrations/${row.id}/decline`, {
                          method: "POST",
                        }),
                      )
                    }
                  >
                    本学期不注册
                  </button>
                )}
              </td>
            </tr>
          ))}
          {rows.length === 0 && (
            <tr>
              <td colSpan={6} className="muted">
                该学期暂无注册记录。
              </td>
            </tr>
          )}
        </tbody>
      </table>
    </section>
  );
}