import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type AccountView = {
  accountId: string;
  personId: string;
  username: string;
  displayName: string;
  studentNo?: string;
  status: string;
  failedAttempts: number;
  lockedUntil?: string;
  lastLoginAt?: string;
  mustChangePassword: boolean;
  roles: string[];
};
type RoleView = { code: string; name: string; description?: string; active: boolean; permissions: string[] };
type AssignmentView = { id: string; personId: string; roleCode: string; scopeType: string; scopeId?: string; grantedAt?: string; reason?: string };
type RuleView = { key: string; value: string; mode: string; description?: string; version: number; sourceClause?: string };
type AuditView = {
  id: string;
  occurredAt: string;
  actorName?: string;
  action: string;
  objectType?: string;
  objectId?: string;
  reason?: string;
  requestId?: string;
  ip?: string;
};
type BackupView = {
  id: string;
  fileId: string;
  formatVersion: number;
  tableCount: number;
  rowCount: number;
  sha256: string;
  status: string;
  verifyMessage?: string;
  creatorName?: string;
  createdAt: string;
  verifiedAt?: string;
};
type VerifyView = {
  id: string;
  ok: boolean;
  tableCount: number;
  rowCount: number;
  checks: { name: string; passed: boolean; detail?: string }[];
  message: string;
};

type Tab = "accounts" | "roles" | "rules" | "audit" | "backups";

const MODE_TEXT: Record<string, string> = { BLOCK: "阻断", WARN: "提示" };
const BACKUP_STATUS: Record<string, string> = { CREATED: "已生成", VERIFIED: "校验通过", FAILED: "校验失败" };

export function AdminPage() {
  const { can } = useAuth();
  const tabs = [
    { key: "accounts" as Tab, label: "账号", visible: can("account:read") },
    { key: "roles" as Tab, label: "角色", visible: can("role:read") },
    { key: "rules" as Tab, label: "规则", visible: can("rule:read") },
    { key: "audit" as Tab, label: "审计", visible: can("audit:read") },
    { key: "backups" as Tab, label: "备份", visible: can("system:config") },
  ].filter((tab) => tab.visible);

  const [tab, setTab] = useState<Tab>(tabs[0]?.key ?? "rules");
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [accounts, setAccounts] = useState<AccountView[]>([]);
  const [accountQuery, setAccountQuery] = useState("");
  const [newUsername, setNewUsername] = useState("");
  const [newDisplayName, setNewDisplayName] = useState("");
  const [newStudentNo, setNewStudentNo] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [newRole, setNewRole] = useState("MEMBER");
  const [newScope, setNewScope] = useState("SELF");

  const [roles, setRoles] = useState<RoleView[]>([]);
  const [assignPersonId, setAssignPersonId] = useState("");
  const [assignments, setAssignments] = useState<AssignmentView[]>([]);
  const [assignRoleCode, setAssignRoleCode] = useState("");
  const [assignScope, setAssignScope] = useState("GLOBAL");

  const [rules, setRules] = useState<RuleView[]>([]);

  const [objectType, setObjectType] = useState("");
  const [action, setAction] = useState("");
  const [audits, setAudits] = useState<AuditView[]>([]);
  const [auditTotal, setAuditTotal] = useState(0);

  const [backups, setBackups] = useState<BackupView[]>([]);
  const [verify, setVerify] = useState<VerifyView | null>(null);

  const loadAccounts = useCallback(async () => {
    if (!can("account:read")) {
      return;
    }
    const query = new URLSearchParams({ page: "0", size: "30" });
    if (accountQuery.trim()) {
      query.set("query", accountQuery.trim());
    }
    try {
      const body = await api<PageResponse<AccountView>>(`/api/v1/accounts?${query.toString()}`);
      setAccounts(body.items);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [accountQuery, can]);

  const loadRoles = useCallback(async () => {
    if (!can("role:read")) {
      return;
    }
    try {
      setRoles(await api<RoleView[]>("/api/v1/roles"));
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [can]);

  const loadRules = useCallback(async () => {
    try {
      setRules(await api<RuleView[]>("/api/v1/rules"));
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  const loadAudit = useCallback(async () => {
    const query = new URLSearchParams({ page: "0", size: "30" });
    if (objectType.trim()) {
      query.set("objectType", objectType.trim());
    }
    if (action.trim()) {
      query.set("action", action.trim());
    }
    try {
      const body = await api<PageResponse<AuditView>>(`/api/v1/audit-logs?${query.toString()}`);
      setAudits(body.items);
      setAuditTotal(body.total);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [objectType, action]);

  const loadBackups = useCallback(async () => {
    if (!can("system:config")) {
      return;
    }
    try {
      setBackups(await api<BackupView[]>("/api/v1/system/backups"));
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, [can]);

  useEffect(() => {
    if (tab === "accounts") {
      void loadAccounts();
    } else if (tab === "roles") {
      void loadRoles();
    } else if (tab === "rules") {
      void loadRules();
    } else if (tab === "audit") {
      void loadAudit();
    } else if (tab === "backups") {
      void loadBackups();
    }
  }, [tab, loadAccounts, loadRoles, loadRules, loadAudit, loadBackups]);

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      return true;
    } catch (cause) {
      setError(errorText(cause));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const createAccount = () => {
    void act(
      () =>
        api("/api/v1/accounts", {
          method: "POST",
          body: JSON.stringify({
            name: newDisplayName.trim(),
            studentNo: newStudentNo.trim() || null,
            username: newUsername.trim(),
            password: newPassword,
            roles: [{ roleCode: newRole, scopeType: newScope, scopeId: null }],
            reason: "管理域建号",
          }),
        }),
      "账号已创建（首次登录强制改密）。",
    ).then((ok) => {
      if (ok) {
        setNewUsername("");
        setNewDisplayName("");
        setNewStudentNo("");
        setNewPassword("");
        void loadAccounts();
      }
    });
  };

  const toggleAccount = (account: AccountView) =>
    act(
      () =>
        api(`/api/v1/accounts/${account.accountId}/${account.status === "ACTIVE" ? "disable" : "enable"}`, {
          method: "POST",
          body: JSON.stringify({ reason: "管理域操作" }),
        }),
      "账号状态已更新。",
    ).then(() => loadAccounts());

  const resetPassword = (account: AccountView) => {
    const password = window.prompt(`为 ${account.username} 设置新密码（至少 12 位）：`, "");
    if (!password) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/accounts/${account.accountId}/reset-password`, {
          method: "POST",
          body: JSON.stringify({ newPassword: password, reason: "管理员重置" }),
        }),
      "密码已重置，用户下次登录须改密。",
    );
  };

  const loadAssignments = () => {
    if (!assignPersonId.trim()) {
      setAssignments([]);
      return;
    }
    void act(
      async () => setAssignments(await api<AssignmentView[]>(`/api/v1/roles/assignments?personId=${assignPersonId.trim()}`)),
      "",
    );
  };

  const assignRole = () =>
    act(
      () =>
        api("/api/v1/roles/assignments", {
          method: "POST",
          body: JSON.stringify({
            personId: assignPersonId.trim(),
            roleCode: assignRoleCode,
            scopeType: assignScope,
            scopeId: null,
            reason: "管理域授权",
          }),
        }),
      "角色已授予（历史授权保留）。",
    ).then((ok) => {
      if (ok) {
        loadAssignments();
      }
    });

  const revokeRole = (id: string) => {
    const reason = window.prompt("撤销原因（进入审计）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/roles/assignments/${id}?reason=${encodeURIComponent(reason.trim())}`, { method: "DELETE" }),
      "授权已撤销。",
    ).then(() => loadAssignments());
  };

  const saveRule = (rule: RuleView) => {
    const value = window.prompt(`规则 ${rule.key} 的新值：`, rule.value);
    if (value == null) {
      return;
    }
    const mode = window.prompt("模式（BLOCK/WARN，未确认阈值只能提示）：", rule.mode);
    if (!mode) {
      return;
    }
    const reason = window.prompt("变更原因（进入审计与版本）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/rules/${encodeURIComponent(rule.key)}`, {
          method: "PUT",
          body: JSON.stringify({ value, mode, sourceClause: rule.sourceClause, reason: reason.trim() }),
        }),
      "规则已更新（版本 +1，旧值留痕）。",
    ).then(() => loadRules());
  };

  const createBackup = () =>
    act(() => api("/api/v1/system/backups", { method: "POST" }), "备份已生成（JSON 快照 + SHA-256）。").then((ok) => {
      if (ok) {
        void loadBackups();
      }
    });

  const verifyBackup = (id: string) =>
    act(async () => {
      const result = await api<VerifyView>(`/api/v1/system/backups/${id}/verify`, { method: "POST" });
      setVerify(result);
    }, "备份校验已执行。").then(() => loadBackups());

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">管理域</p>
          <h2>账号、角色、规则、审计与备份</h2>
        </div>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <div className="form">
        {tabs.map((item) => (
          <button
            key={item.key}
            type="button"
            className={tab === item.key ? "primary" : "ghost"}
            onClick={() => setTab(item.key)}
          >
            {item.label}
          </button>
        ))}
      </div>

      {tab === "accounts" && (
        <article className="card">
          <h3>账号</h3>
          <div className="form">
            <input placeholder="搜索用户名/姓名/学号" value={accountQuery} onChange={(e) => setAccountQuery(e.target.value)} />
            <button className="ghost" type="button" onClick={() => void loadAccounts()}>
              查询
            </button>
          </div>
          {can("account:write") && (
            <div className="form">
              <input placeholder="用户名" value={newUsername} onChange={(e) => setNewUsername(e.target.value)} />
              <input placeholder="姓名" value={newDisplayName} onChange={(e) => setNewDisplayName(e.target.value)} />
              <input placeholder="学号（可选）" value={newStudentNo} onChange={(e) => setNewStudentNo(e.target.value)} />
              <input type="password" placeholder="初始密码（≥12 位）" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
              <select value={newRole} onChange={(e) => setNewRole(e.target.value)}>
                {["MEMBER", "CAPTAIN", "MENTOR", "MINISTER", "PRESIDENT", "COUNCIL", "ADVISOR", "OFFICE", "APPLICANT"].map((code) => (
                  <option key={code} value={code}>
                    {code}
                  </option>
                ))}
              </select>
              <select value={newScope} onChange={(e) => setNewScope(e.target.value)}>
                {["SELF", "TEAM", "DEPARTMENT", "GLOBAL"].map((scope) => (
                  <option key={scope} value={scope}>
                    {scope}
                  </option>
                ))}
              </select>
              <button
                className="primary"
                type="button"
                disabled={busy || !newUsername.trim() || !newDisplayName.trim() || newPassword.length < 12}
                onClick={createAccount}
              >
                创建账号
              </button>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>用户名</th>
                <th>姓名</th>
                <th>学号</th>
                <th>角色</th>
                <th>状态</th>
                <th>最近登录</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {accounts.map((account) => (
                <tr key={account.accountId}>
                  <td>{account.username}</td>
                  <td>{account.displayName}</td>
                  <td>{account.studentNo ?? "-"}</td>
                  <td>{account.roles.join("、") || "-"}</td>
                  <td>{account.status}</td>
                  <td>{account.lastLoginAt ? new Date(account.lastLoginAt).toLocaleString("zh-CN") : "-"}</td>
                  <td>
                    {can("account:write") && (
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void toggleAccount(account)}>
                        {account.status === "ACTIVE" ? "停用" : "启用"}
                      </button>
                    )}
                    {can("account:reset") && (
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void resetPassword(account)}>
                        重置密码
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}

      {tab === "roles" && (
        <article className="card">
          <h3>角色与授权</h3>
          <div className="form">
            <input placeholder="人员 id（UUID）" value={assignPersonId} onChange={(e) => setAssignPersonId(e.target.value)} />
            <button className="ghost" type="button" disabled={!assignPersonId.trim()} onClick={loadAssignments}>
              查询授权
            </button>
            {can("role:assign") && (
              <>
                <select value={assignRoleCode} onChange={(e) => setAssignRoleCode(e.target.value)}>
                  <option value="">选择角色</option>
                  {roles.map((role) => (
                    <option key={role.code} value={role.code}>
                      {role.name}（{role.code}）
                    </option>
                  ))}
                </select>
                <select value={assignScope} onChange={(e) => setAssignScope(e.target.value)}>
                  {["SELF", "TEAM", "DEPARTMENT", "GLOBAL"].map((scope) => (
                    <option key={scope} value={scope}>
                      {scope}
                    </option>
                  ))}
                </select>
                <button className="primary" type="button" disabled={busy || !assignPersonId.trim() || !assignRoleCode} onClick={() => void assignRole()}>
                  授予
                </button>
              </>
            )}
          </div>
          {assignments.length > 0 && (
            <table className="table">
              <thead>
                <tr>
                  <th>角色</th>
                  <th>范围</th>
                  <th>授予时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {assignments.map((assignment) => (
                  <tr key={assignment.id}>
                    <td>{assignment.roleCode}</td>
                    <td>
                      {assignment.scopeType}
                      {assignment.scopeId ? ` · ${assignment.scopeId}` : ""}
                    </td>
                    <td>{assignment.grantedAt ? new Date(assignment.grantedAt).toLocaleString("zh-CN") : "-"}</td>
                    <td>
                      {can("role:assign") && (
                        <button className="ghost small" type="button" disabled={busy} onClick={() => void revokeRole(assignment.id)}>
                          撤销
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>角色</th>
                <th>名称</th>
                <th>权限数</th>
              </tr>
            </thead>
            <tbody>
              {roles.map((role) => (
                <tr key={role.code}>
                  <td>{role.code}</td>
                  <td>{role.name}</td>
                  <td>{role.permissions.length}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}

      {tab === "rules" && (
        <article className="card">
          <h3>规则键（未确认阈值只提示，不自动处罚）</h3>
          <table className="table">
            <thead>
              <tr>
                <th>键</th>
                <th>值</th>
                <th>模式</th>
                <th>版本</th>
                <th>说明</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {rules.map((rule) => (
                <tr key={rule.key}>
                  <td>{rule.key}</td>
                  <td>{rule.value}</td>
                  <td>{MODE_TEXT[rule.mode] ?? rule.mode}</td>
                  <td>{rule.version}</td>
                  <td className="muted small">{rule.description ?? rule.sourceClause ?? "-"}</td>
                  <td>
                    {can("rule:write") && (
                      <button className="ghost small" type="button" disabled={busy} onClick={() => void saveRule(rule)}>
                        修改
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}

      {tab === "audit" && (
        <article className="card">
          <header className="toolbar">
            <h3>审计日志（{auditTotal}，只追加）</h3>
          </header>
          <div className="form">
            <input placeholder="对象类型（如 contest）" value={objectType} onChange={(e) => setObjectType(e.target.value)} />
            <input placeholder="动作（如 export.approve）" value={action} onChange={(e) => setAction(e.target.value)} />
            <button className="ghost" type="button" onClick={() => void loadAudit()}>
              查询
            </button>
          </div>
          <table className="table">
            <thead>
              <tr>
                <th>时间</th>
                <th>操作者</th>
                <th>动作</th>
                <th>对象</th>
                <th>原因</th>
              </tr>
            </thead>
            <tbody>
              {audits.map((audit) => (
                <tr key={audit.id}>
                  <td>{new Date(audit.occurredAt).toLocaleString("zh-CN")}</td>
                  <td>{audit.actorName ?? "-"}</td>
                  <td>{audit.action}</td>
                  <td>
                    {audit.objectType ?? "-"}
                    {audit.objectId ? ` · ${audit.objectId}` : ""}
                  </td>
                  <td className="muted small">{audit.reason ?? "-"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      )}

      {tab === "backups" && (
        <article className="card">
          <header className="toolbar">
            <h3>逻辑备份与恢复前校验（NFR-06）</h3>
            <button className="primary" type="button" disabled={busy} onClick={() => void createBackup()}>
              新建备份
            </button>
          </header>
          <p className="muted small">
            备份为 JSON 逻辑快照（含 50 张核心表），校验只读不写业务数据；实际恢复由部署 runbook 在停机窗口执行。
          </p>
          {verify && (
            <div className="card">
              <h4>{verify.ok ? "校验通过" : "校验失败"}：{verify.message}</h4>
              <p className="muted small">
                表数 {verify.tableCount} · 行数 {verify.rowCount}
              </p>
              <ul>
                {verify.checks.map((check, index) => (
                  <li key={index}>
                    {check.passed ? "✓" : "✗"} {check.name}
                    {check.detail ? `：${check.detail}` : ""}
                  </li>
                ))}
              </ul>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>生成时间</th>
                <th>状态</th>
                <th>表数/行数</th>
                <th>SHA-256</th>
                <th>操作</th>
              </tr>
            </thead>
            <tbody>
              {backups.map((backup) => (
                <tr key={backup.id}>
                  <td>{new Date(backup.createdAt).toLocaleString("zh-CN")}</td>
                  <td>{BACKUP_STATUS[backup.status] ?? backup.status}</td>
                  <td>
                    {backup.tableCount} / {backup.rowCount}
                  </td>
                  <td className="code small">{backup.sha256.slice(0, 16)}…</td>
                  <td>
                    <button className="ghost small" type="button" disabled={busy} onClick={() => void verifyBackup(backup.id)}>
                      校验
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {backups.length === 0 && <p className="muted">暂无备份。</p>}
        </article>
      )}
    </section>
  );
}