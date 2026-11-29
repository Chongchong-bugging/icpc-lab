import { useState, type FormEvent } from "react";
import { useAuth } from "../auth";

export function LoginPage() {
  const { login, error } = useAuth();
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    try {
      await login(username.trim(), password);
    } catch {
      // 错误信息由 AuthProvider 保存并展示
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="page login">
      <header className="header">
        <p className="eyebrow">SCUEC ICPC LAB</p>
        <h1>实验室管理系统</h1>
        <p className="subtitle">请使用实验室账号登录。权限以服务端返回为准，前端只做展示与入口过滤。</p>
      </header>

      <form className="card" onSubmit={onSubmit}>
        <h2>登录</h2>
        <label className="field">
          <span>用户名</span>
          <input
            name="username"
            autoComplete="username"
            value={username}
            onChange={(event) => setUsername(event.target.value)}
            required
          />
        </label>
        <label className="field">
          <span>密码</span>
          <input
            name="password"
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required
          />
        </label>
        {error && <p className="error" role="alert">{error}</p>}
        <button type="submit" className="primary" disabled={submitting}>
          {submitting ? "登录中…" : "登录"}
        </button>
      </form>
    </main>
  );
}