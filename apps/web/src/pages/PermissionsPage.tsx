import { PERMISSION_CODES, PERMISSION_LABELS, ROLE_CODES } from "@icpc/shared";
import { useAuth } from "../auth";

export function PermissionsPage() {
  const { me, can } = useAuth();
  const granted = new Set(me?.permissions ?? []);

  return (
    <main>
      <header className="header">
        <p className="eyebrow">权限基线</p>
        <h1>权限与角色</h1>
        <p className="subtitle">
          服务端枚举为权威（{me?.permissionCatalogSize ?? PERMISSION_CODES.length} 个权限码、{ROLE_CODES.length} 个角色）；
          本页只展示当前账号的授权情况。
        </p>
      </header>

      <section className="card">
        <h2>当前角色</h2>
        <ul className="roles">
          {(me?.roles ?? []).map((role) => (
            <li key={role}>{role}</li>
          ))}
        </ul>
      </section>

      <section className="card">
        <h2>权限码（{granted.size} 个已授权）</h2>
        <table className="table">
          <thead>
            <tr>
              <th>权限码</th>
              <th>名称</th>
              <th>授权</th>
            </tr>
          </thead>
          <tbody>
            {PERMISSION_CODES.map((code) => (
              <tr key={code}>
                <td>
                  <code>{code}</code>
                </td>
                <td>{PERMISSION_LABELS[code] ?? "-"}</td>
                <td>{can(code) ? <span className="ok">已授权</span> : <span className="muted">—</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </main>
  );
}