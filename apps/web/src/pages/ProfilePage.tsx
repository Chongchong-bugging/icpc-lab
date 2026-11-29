import { useEffect, useState } from "react";
import { api, errorText } from "../api";

type Membership = {
  type?: string;
  lifecycle?: string;
  assessment?: string;
  joinedAt?: string;
  exitedAt?: string;
};

type Position = {
  id: string;
  positionName?: string;
  departmentName?: string;
  startDate?: string;
  endDate?: string;
};

type Profile = {
  personId: string;
  studentNo?: string;
  name?: string;
  gender?: string;
  departmentName?: string;
  major?: string;
  grade?: number;
  enrollmentYear?: number;
  email?: string;
  phone?: string;
  membership?: Membership;
  positions?: Position[];
};

const LIFECYCLE_TEXT: Record<string, string> = {
  PROBATION: "预备成员",
  FULL: "正式成员",
  EXITED: "已退出",
  EXPELLED: "已除名",
};

function Row({ label, value }: { label: string; value: string | number | undefined }) {
  return (
    <div className="field">
      <span className="muted small">{label}</span>
      <strong>{value ?? "—"}</strong>
    </div>
  );
}

export function ProfilePage() {
  const [profile, setProfile] = useState<Profile | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let alive = true;
    api<Profile>("/api/v1/members/me")
      .then((body) => {
        if (alive) {
          setProfile(body);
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

  if (error) {
    return <p className="error">{error}</p>;
  }
  if (!profile) {
    return <p className="muted">正在加载档案…</p>;
  }

  const membership = profile.membership;

  return (
    <section>
      <header className="page-header">
        <p className="eyebrow">WP-P0-28 · 个人域</p>
        <h1>我的档案</h1>
        <p className="muted">
          档案由管理员维护；本人只读。身份与任期留史，退出后仍可查阅历史记录。
        </p>
      </header>

      <div className="grid">
        <article className="card">
          <h2>基本信息</h2>
          <Row label="姓名" value={profile.name} />
          <Row label="学号" value={profile.studentNo} />
          <Row label="性别" value={profile.gender} />
          <Row label="学院" value={profile.departmentName} />
          <Row label="专业" value={profile.major} />
          <Row label="年级" value={profile.grade} />
          <Row label="入学年份" value={profile.enrollmentYear} />
          <Row label="邮箱" value={profile.email} />
          <Row label="手机" value={profile.phone} />
        </article>

        <article className="card">
          <h2>成员身份</h2>
          {membership ? (
            <>
              <Row label="成员类别" value={membership.type} />
              <Row
                label="生命周期"
                value={membership.lifecycle ? (LIFECYCLE_TEXT[membership.lifecycle] ?? membership.lifecycle) : undefined}
              />
              <Row label="考核结论" value={membership.assessment} />
              <Row label="加入时间" value={membership.joinedAt} />
              <Row label="退出时间" value={membership.exitedAt} />
            </>
          ) : (
            <p className="muted">尚未成为正式成员。可先在「入会申请」提交申请。</p>
          )}
        </article>

        <article className="card">
          <h2>现任职务</h2>
          {(profile.positions ?? []).length === 0 && <p className="muted">暂无在任职务。</p>}
          {(profile.positions ?? []).length > 0 && (
            <table>
              <thead>
                <tr>
                  <th>职务</th>
                  <th>部门</th>
                  <th>起始</th>
                  <th>结束</th>
                </tr>
              </thead>
              <tbody>
                {(profile.positions ?? []).map((position) => (
                  <tr key={position.id}>
                    <td>{position.positionName ?? "—"}</td>
                    <td>{position.departmentName ?? "—"}</td>
                    <td>{position.startDate ?? "—"}</td>
                    <td>{position.endDate ?? "在任"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </article>
      </div>
    </section>
  );
}