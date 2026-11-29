import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type TaskView = {
  id: string;
  planId?: string;
  kind: string;
  title: string;
  description?: string;
  targetType?: string;
  dueAt?: string;
  weekNo?: number;
  required: boolean;
};
type AssignmentView = {
  id: string;
  taskId: string;
  assigneeType: string;
  assigneeId: string;
  status: string;
  note?: string;
};
type CompletionRate = {
  assigneeType: string;
  assigneeId: string;
  requiredTotal: number;
  completedTotal: number;
  rate?: number | null;
  waivedIncluded: boolean;
  lateIncluded: boolean;
  pendingVerifyCount: number;
};

const KIND_TEXT: Record<string, string> = {
  WEEKLY: "周任务",
  PERSONAL: "个人任务",
  TEAM: "队伍任务",
  NEWBIE: "新生任务",
  WINTER: "寒假任务",
};

const STATUS_TEXT: Record<string, string> = {
  PENDING: "待完成",
  SUBMITTED: "待验收",
  VERIFIED: "已完成",
  WAIVED: "已免做",
  LATE: "逾期",
};

export function TasksPage() {
  const { can } = useAuth();
  const [tasks, setTasks] = useState<TaskView[]>([]);
  const [kind, setKind] = useState("");
  const [selected, setSelected] = useState<string | null>(null);
  const [assignments, setAssignments] = useState<AssignmentView[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [title, setTitle] = useState("");
  const [taskKind, setTaskKind] = useState("WEEKLY");
  const [dueAt, setDueAt] = useState("");
  const [weekNo, setWeekNo] = useState("");
  const [reason, setReason] = useState("");

  const [assigneeType, setAssigneeType] = useState("PERSON");
  const [assigneeId, setAssigneeId] = useState("");
  const [rate, setRate] = useState<CompletionRate | null>(null);

  const [winterPlanId, setWinterPlanId] = useState("");
  const [winterPrefix, setWinterPrefix] = useState("寒假训练");

  const load = useCallback(async () => {
    try {
      const query = kind ? `&kind=${kind}` : "";
      const body = await api<PageResponse<TaskView>>(`/api/v1/tasks?page=0&size=50${query}`);
      setTasks(body.items);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [kind]);

  useEffect(() => {
    void load();
  }, [load]);

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await load();
      if (selected) {
        setAssignments(await api<AssignmentView[]>(`/api/v1/tasks/${selected}/assignments`));
      }
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const openTask = async (id: string) => {
    setSelected(id);
    try {
      setAssignments(await api<AssignmentView[]>(`/api/v1/tasks/${id}/assignments`));
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  const createTask = () =>
    act(
      () =>
        api("/api/v1/tasks", {
          method: "POST",
          body: JSON.stringify({
            kind: taskKind,
            title,
            dueAt: dueAt ? new Date(dueAt).toISOString() : null,
            weekNo: weekNo ? Number(weekNo) : null,
            targetType: "PERSON",
            required: true,
            reason: reason || "创建训练任务",
          }),
        }),
      "任务已创建。",
    );

  const queryRate = async () => {
    try {
      const from = new Date();
      from.setDate(from.getDate() - 120);
      const to = new Date();
      to.setDate(to.getDate() + 1);
      setRate(
        await api<CompletionRate>(
          `/api/v1/tasks/completion-rate?assigneeType=${assigneeType}&assigneeId=${assigneeId}` +
            `&from=${encodeURIComponent(from.toISOString())}&to=${encodeURIComponent(to.toISOString())}`,
        ),
      );
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  const current = tasks.find((task) => task.id === selected);

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-29 · 训练域</p>
        <h1>训练任务</h1>
        <p className="muted">
          完成率按任务截止时间过滤；免做任务是否计入、逾期是否计入由规则决定，页面只展示口径与结果，不做自动处罚。
        </p>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {can("task:write") && (
        <article className="card">
          <h2>新建任务</h2>
          <div className="grid">
            <label className="field">
              <span className="muted small">标题</span>
              <input value={title} onChange={(event) => setTitle(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">类型</span>
              <select value={taskKind} onChange={(event) => setTaskKind(event.target.value)}>
                <option value="WEEKLY">周任务</option>
                <option value="PERSONAL">个人任务</option>
                <option value="TEAM">队伍任务</option>
                <option value="NEWBIE">新生任务</option>
                <option value="WINTER">寒假任务</option>
              </select>
            </label>
            <label className="field">
              <span className="muted small">截止时间</span>
              <input type="datetime-local" value={dueAt} onChange={(event) => setDueAt(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">周次（可选）</span>
              <input value={weekNo} onChange={(event) => setWeekNo(event.target.value)} />
            </label>
          </div>
          <label className="field">
            <span className="muted small">创建原因</span>
            <input value={reason} onChange={(event) => setReason(event.target.value)} />
          </label>
          <button type="button" className="primary" disabled={busy || !title.trim()} onClick={() => void createTask()}>
            创建
          </button>
        </article>
      )}

      {can("task:write") && (
        <article className="card">
          <h2>寒假周模板</h2>
          <p className="muted small">
            需绑定 WINTER 计划；模板按 <span className="code">rule_config.winter.weeks</span> 生成（默认 4 周），人工触发。
          </p>
          <div className="grid">
            <label className="field">
              <span className="muted small">寒假计划 planId</span>
              <input value={winterPlanId} onChange={(event) => setWinterPlanId(event.target.value)} />
            </label>
            <label className="field">
              <span className="muted small">标题前缀</span>
              <input value={winterPrefix} onChange={(event) => setWinterPrefix(event.target.value)} />
            </label>
          </div>
          <button
            type="button"
            className="primary"
            disabled={busy || !winterPlanId.trim()}
            onClick={() =>
              void act(
                () =>
                  api("/api/v1/tasks/winter-template", {
                    method: "POST",
                    body: JSON.stringify({
                      planId: winterPlanId.trim(),
                      titlePrefix: winterPrefix,
                      reason: "生成寒假周模板",
                    }),
                  }),
                "寒假模板已生成。",
              )
            }
          >
            生成模板
          </button>
        </article>
      )}

      <article className="card">
        <div className="toolbar">
          <label className="field">
            <span className="muted small">筛选</span>
            <select value={kind} onChange={(event) => setKind(event.target.value)}>
              <option value="">全部</option>
              {Object.entries(KIND_TEXT).map(([value, text]) => (
                <option key={value} value={value}>
                  {text}
                </option>
              ))}
            </select>
          </label>
          <button type="button" className="ghost" onClick={() => void load()}>
            刷新
          </button>
        </div>
        <table>
          <thead>
            <tr>
              <th>任务</th>
              <th>类型</th>
              <th>截止</th>
              <th>周次</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {tasks.map((task) => (
              <tr key={task.id}>
                <td>{task.title}</td>
                <td>{KIND_TEXT[task.kind] ?? task.kind}</td>
                <td className="small">{task.dueAt ?? "—"}</td>
                <td>{task.weekNo ?? "—"}</td>
                <td>
                  <button type="button" className="ghost" onClick={() => void openTask(task.id)}>
                    分配/明细
                  </button>
                </td>
              </tr>
            ))}
            {tasks.length === 0 && (
              <tr>
                <td colSpan={5} className="muted">
                  暂无任务。
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </article>

      {current && (
        <article className="card">
          <h2>分配与完成情况：{current.title}</h2>
          <table>
            <thead>
              <tr>
                <th>对象类型</th>
                <th>对象</th>
                <th>状态</th>
                <th>备注</th>
              </tr>
            </thead>
            <tbody>
              {assignments.map((assignment) => (
                <tr key={assignment.id}>
                  <td>{assignment.assigneeType}</td>
                  <td className="small">{assignment.assigneeId}</td>
                  <td>{STATUS_TEXT[assignment.status] ?? assignment.status}</td>
                  <td>{assignment.note ?? "—"}</td>
                </tr>
              ))}
              {assignments.length === 0 && (
                <tr>
                  <td colSpan={4} className="muted">
                    尚未分配。
                  </td>
                </tr>
              )}
            </tbody>
          </table>
          {can("task:assign") && (
            <div className="toolbar">
              <select value={assigneeType} onChange={(event) => setAssigneeType(event.target.value)}>
                <option value="PERSON">个人</option>
                <option value="TEAM">队伍</option>
              </select>
              <input placeholder="对象 ID" value={assigneeId} onChange={(event) => setAssigneeId(event.target.value)} />
              <button
                type="button"
                className="primary"
                disabled={busy || !assigneeId.trim()}
                onClick={() =>
                  void act(
                    () =>
                      api(`/api/v1/tasks/${current.id}/assign`, {
                        method: "POST",
                        body: JSON.stringify({
                          assigneeType,
                          assigneeIds: [assigneeId.trim()],
                          reason: "分配任务",
                        }),
                      }),
                    "已分配。",
                  )
                }
              >
                分配
              </button>
            </div>
          )}
        </article>
      )}

      <article className="card">
        <h2>完成率查询</h2>
        <p className="muted small">只提示口径，不自动处罚；分母为 0 时显示不适用。</p>
        <div className="toolbar">
          <select value={assigneeType} onChange={(event) => setAssigneeType(event.target.value)}>
            <option value="PERSON">个人</option>
            <option value="TEAM">队伍</option>
          </select>
          <input placeholder="对象 ID" value={assigneeId} onChange={(event) => setAssigneeId(event.target.value)} />
          <button type="button" className="ghost" disabled={!assigneeId.trim()} onClick={() => void queryRate()}>
            查询
          </button>
        </div>
        {rate && (
          <p className="small">
            应完成 {rate.requiredTotal}，已完成 {rate.completedTotal}，完成率{" "}
            {rate.rate === null || rate.rate === undefined ? "不适用" : `${(rate.rate * 100).toFixed(1)}%`}；免做计入
            {rate.waivedIncluded ? "是" : "否"}，逾期计入{rate.lateIncluded ? "是" : "否"}，待验收{" "}
            {rate.pendingVerifyCount}。
          </p>
        )}
      </article>
    </section>
  );
}