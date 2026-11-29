import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";

type TodoView = {
  id: string;
  bizType: string;
  bizId: string;
  title: string;
  currentLevel: number;
  totalLevels: number;
  createdAt?: string;
};

type NodeView = {
  id: string;
  level: number;
  assigneePersonId?: string;
  decision?: string;
  comment?: string;
  decidedAt?: string;
};

type ApprovalDetail = {
  id: string;
  bizType: string;
  bizId: string;
  title: string;
  status: string;
  currentLevel: number;
  totalLevels: number;
  nodes?: NodeView[];
};

const BIZ_TEXT: Record<string, string> = {
  MEMBERSHIP_APPLICATION: "入会/退出申请",
  TEAM: "队伍",
  TRAINING_PLAN: "训练计划",
  NEWBIE_PLAN: "新生培养计划",
};

const DECISION_TEXT: Record<string, string> = {
  APPROVE: "通过",
  REJECT: "驳回",
  RETURN: "退回",
};

export function ApprovalsPage() {
  const [todos, setTodos] = useState<TodoView[]>([]);
  const [detail, setDetail] = useState<ApprovalDetail | null>(null);
  const [error, setError] = useState<string | null>(null);

  const reload = useCallback(async () => {
    try {
      setTodos(await api<TodoView[]>("/api/v1/approvals/todo"));
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void reload();
  }, [reload]);

  const open = async (id: string) => {
    try {
      setDetail(await api<ApprovalDetail>(`/api/v1/approvals/${id}`));
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  };

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-28 · 个人域</p>
        <h1>审批待办</h1>
        <p className="muted">
          审批按业务类型分流：申请类在各业务页面决定，本页用于查看流程与当前节点。申请人不得自批。
        </p>
      </header>

      {error && <p className="error">{error}</p>}

      <div className="grid">
        <article className="card">
          <div className="toolbar">
            <h2>待我处理</h2>
            <button type="button" className="ghost" onClick={() => void reload()}>
              刷新
            </button>
          </div>
          {todos.length === 0 && <p className="muted">当前没有待办。</p>}
          {todos.map((todo) => (
            <button key={todo.id} type="button" className="nav" onClick={() => void open(todo.id)}>
              [{BIZ_TEXT[todo.bizType] ?? todo.bizType}] {todo.title}（{todo.currentLevel}/{todo.totalLevels}）
            </button>
          ))}
        </article>

        <article className="card">
          <h2>流程详情</h2>
          {!detail && <p className="muted">选择左侧待办查看流程。</p>}
          {detail && (
            <>
              <div className="field">
                <span className="muted small">{BIZ_TEXT[detail.bizType] ?? detail.bizType}</span>
                <strong>{detail.title}</strong>
              </div>
              <p className="muted small">
                状态：{detail.status} · 节点：{detail.currentLevel}/{detail.totalLevels} · 业务 ID：
                {detail.bizId}
              </p>
              <table>
                <thead>
                  <tr>
                    <th>层级</th>
                    <th>处理人</th>
                    <th>决定</th>
                    <th>意见</th>
                  </tr>
                </thead>
                <tbody>
                  {(detail.nodes ?? []).map((node) => (
                    <tr key={node.id}>
                      <td>{node.level}</td>
                      <td className="small">{node.assigneePersonId ?? "—"}</td>
                      <td>{node.decision ? (DECISION_TEXT[node.decision] ?? node.decision) : "待处理"}</td>
                      <td>{node.comment ?? "—"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {detail.bizType === "MEMBERSHIP_APPLICATION" && (
                <p className="muted small">
                  该待办可在「入会申请」页的“待我审批”区域处理。
                  <ApiHint />
                </p>
              )}
            </>
          )}
        </article>
      </div>
    </section>
  );
}

function ApiHint() {
  return <span className="code"> /api/v1/applications/{`{id}`}/review</span>;
}