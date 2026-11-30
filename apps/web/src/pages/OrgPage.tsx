import { useCallback, useEffect, useMemo, useState } from "react";
import { api, errorText } from "../api";
import { useAuth } from "../auth";

type Department = { id: string; code: string; name: string; parentId?: string; sortOrder?: number; active: boolean };
type Position = { id: string; code: string; name: string; level?: number; active: boolean };
type Term = { id: string; code: string; name: string; startDate?: string; endDate?: string; active: boolean };
type Semester = {
  id: string;
  code: string;
  name: string;
  termId: string;
  startDate?: string;
  endDate?: string;
  sortOrder?: number;
  active: boolean;
};
type Assignment = {
  id: string;
  personId: string;
  positionId?: string;
  departmentId?: string;
  termId?: string;
  startDate?: string;
  endDate?: string;
  status: string;
  reason?: string;
  endedAt?: string;
};
type MemberSummary = { personId: string; name: string; studentNo?: string; departmentName?: string };

const ASSIGN_STATUS: Record<string, string> = { ACTIVE: "在任", ENDED: "已结束" };

export function OrgPage() {
  const { can } = useAuth();
  const canWrite = can("org:write");
  const canAssign = can("position:assign");

  const [departments, setDepartments] = useState<Department[]>([]);
  const [positions, setPositions] = useState<Position[]>([]);
  const [terms, setTerms] = useState<Term[]>([]);
  const [semesters, setSemesters] = useState<Semester[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [members, setMembers] = useState<MemberSummary[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const [deptCode, setDeptCode] = useState("");
  const [deptName, setDeptName] = useState("");
  const [positionCode, setPositionCode] = useState("");
  const [positionName, setPositionName] = useState("");
  const [termCode, setTermCode] = useState("");
  const [termName, setTermName] = useState("");
  const [termStart, setTermStart] = useState("");
  const [termEnd, setTermEnd] = useState("");
  const [semesterCode, setSemesterCode] = useState("");
  const [semesterName, setSemesterName] = useState("");
  const [semesterTermId, setSemesterTermId] = useState("");
  const [semesterStart, setSemesterStart] = useState("");
  const [semesterEnd, setSemesterEnd] = useState("");

  const [assignPersonId, setAssignPersonId] = useState("");
  const [assignPositionCode, setAssignPositionCode] = useState("");
  const [assignDeptId, setAssignDeptId] = useState("");
  const [assignTermId, setAssignTermId] = useState("");
  const [assignStart, setAssignStart] = useState("");
  const [assignEnd, setAssignEnd] = useState("");
  const [assignReason, setAssignReason] = useState("");
  const [filterPersonId, setFilterPersonId] = useState("");

  const loadOrg = useCallback(async () => {
    try {
      const [dept, pos, term, semester] = await Promise.all([
        api<Department[]>("/api/v1/org/departments"),
        api<Position[]>("/api/v1/org/positions"),
        api<Term[]>("/api/v1/org/terms"),
        api<Semester[]>("/api/v1/org/semesters"),
      ]);
      setDepartments(dept);
      setPositions(pos);
      setTerms(term);
      setSemesters(semester);
      setError(null);
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  const loadAssignments = useCallback(async (personId: string) => {
    try {
      const query = personId ? `?personId=${personId}` : "";
      setAssignments(await api<Assignment[]>(`/api/v1/org/position-assignments${query}`));
    } catch (cause) {
      setError(errorText(cause));
    }
  }, []);

  useEffect(() => {
    void loadOrg();
    void loadAssignments("");
    api<MemberSummary[]>("/api/v1/members?keyword=")
      .then(setMembers)
      .catch(() => setMembers([]));
  }, [loadOrg, loadAssignments]);

  const memberName = useMemo(() => {
    const map = new Map(members.map((member) => [member.personId, member.name]));
    return (personId: string) => map.get(personId) ?? personId;
  }, [members]);

  const act = async (fn: () => Promise<unknown>, message: string) => {
    setBusy(true);
    setNotice(null);
    try {
      await fn();
      setNotice(message);
      await loadOrg();
      await loadAssignments(filterPersonId);
    } catch (cause) {
      setError(errorText(cause));
    } finally {
      setBusy(false);
    }
  };

  const createDepartment = () =>
    act(
      () =>
        api("/api/v1/org/departments", {
          method: "POST",
          body: JSON.stringify({ code: deptCode.trim(), name: deptName.trim() }),
        }),
      "部门已创建。",
    );

  const createPosition = () =>
    act(
      () =>
        api("/api/v1/org/positions", {
          method: "POST",
          body: JSON.stringify({ code: positionCode.trim(), name: positionName.trim() }),
        }),
      "岗位已创建。",
    );

  const createTerm = () =>
    act(
      () =>
        api("/api/v1/org/terms", {
          method: "POST",
          body: JSON.stringify({
            code: termCode.trim(),
            name: termName.trim(),
            startDate: termStart || null,
            endDate: termEnd || null,
          }),
        }),
      "届次已创建。",
    );

  const createSemester = () =>
    act(
      () =>
        api("/api/v1/org/semesters", {
          method: "POST",
          body: JSON.stringify({
            code: semesterCode.trim(),
            name: semesterName.trim(),
            termId: semesterTermId,
            startDate: semesterStart || null,
            endDate: semesterEnd || null,
          }),
        }),
      "学期已创建。",
    );

  const assignPosition = () =>
    act(
      () =>
        api("/api/v1/org/position-assignments", {
          method: "POST",
          body: JSON.stringify({
            personId: assignPersonId,
            positionCode: assignPositionCode,
            departmentId: assignDeptId || null,
            termId: assignTermId || null,
            startDate: assignStart || null,
            endDate: assignEnd || null,
            reason: assignReason.trim() || null,
          }),
        }),
      "任职已登记（角色按岗位自动授权）。",
    );

  const endAssignment = (id: string) => {
    const reason = window.prompt("结束任职原因（必填，进入审计）：", "");
    if (!reason || !reason.trim()) {
      return;
    }
    return act(
      () =>
        api(`/api/v1/org/position-assignments/${id}/end`, {
          method: "POST",
          body: JSON.stringify({ reason: reason.trim() }),
        }),
      "任职已结束，授予角色已回收。",
    );
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">管理域</p>
          <h2>组织管理</h2>
        </div>
        <button className="ghost" type="button" onClick={() => void loadOrg()} disabled={busy}>
          刷新
        </button>
      </header>

      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      <div className="grid">
        <article className="card">
          <h3>部门</h3>
          {canWrite && (
            <div className="form">
              <input placeholder="代码（DEP-CODE）" value={deptCode} onChange={(e) => setDeptCode(e.target.value)} />
              <input placeholder="名称" value={deptName} onChange={(e) => setDeptName(e.target.value)} />
              <button className="primary" type="button" disabled={busy || !deptCode.trim() || !deptName.trim()} onClick={() => void createDepartment()}>
                新增部门
              </button>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>代码</th>
                <th>名称</th>
                <th>状态</th>
              </tr>
            </thead>
            <tbody>
              {departments.map((item) => (
                <tr key={item.id}>
                  <td>{item.code}</td>
                  <td>{item.name}</td>
                  <td>{item.active ? "启用" : "停用"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h3>岗位</h3>
          {canWrite && (
            <div className="form">
              <input placeholder="代码（如 PRESIDENT）" value={positionCode} onChange={(e) => setPositionCode(e.target.value)} />
              <input placeholder="名称" value={positionName} onChange={(e) => setPositionName(e.target.value)} />
              <button className="primary" type="button" disabled={busy || !positionCode.trim() || !positionName.trim()} onClick={() => void createPosition()}>
                新增岗位
              </button>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>代码</th>
                <th>名称</th>
                <th>层级</th>
              </tr>
            </thead>
            <tbody>
              {positions.map((item) => (
                <tr key={item.id}>
                  <td>{item.code}</td>
                  <td>{item.name}</td>
                  <td>{item.level ?? "-"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h3>届次</h3>
          {canWrite && (
            <div className="form">
              <input placeholder="代码（如 2026-FALL）" value={termCode} onChange={(e) => setTermCode(e.target.value)} />
              <input placeholder="名称" value={termName} onChange={(e) => setTermName(e.target.value)} />
              <input type="date" value={termStart} onChange={(e) => setTermStart(e.target.value)} />
              <input type="date" value={termEnd} onChange={(e) => setTermEnd(e.target.value)} />
              <button className="primary" type="button" disabled={busy || !termCode.trim() || !termName.trim()} onClick={() => void createTerm()}>
                新增届次
              </button>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>代码</th>
                <th>名称</th>
                <th>起止</th>
              </tr>
            </thead>
            <tbody>
              {terms.map((item) => (
                <tr key={item.id}>
                  <td>{item.code}</td>
                  <td>{item.name}</td>
                  <td>
                    {item.startDate ?? "-"} ~ {item.endDate ?? "-"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>

        <article className="card">
          <h3>学期</h3>
          {canWrite && (
            <div className="form">
              <input placeholder="代码" value={semesterCode} onChange={(e) => setSemesterCode(e.target.value)} />
              <input placeholder="名称" value={semesterName} onChange={(e) => setSemesterName(e.target.value)} />
              <select value={semesterTermId} onChange={(e) => setSemesterTermId(e.target.value)}>
                <option value="">选择届次</option>
                {terms.map((term) => (
                  <option key={term.id} value={term.id}>
                    {term.name}
                  </option>
                ))}
              </select>
              <input type="date" value={semesterStart} onChange={(e) => setSemesterStart(e.target.value)} />
              <input type="date" value={semesterEnd} onChange={(e) => setSemesterEnd(e.target.value)} />
              <button
                className="primary"
                type="button"
                disabled={busy || !semesterCode.trim() || !semesterName.trim() || !semesterTermId}
                onClick={() => void createSemester()}
              >
                新增学期
              </button>
            </div>
          )}
          <table className="table">
            <thead>
              <tr>
                <th>代码</th>
                <th>名称</th>
                <th>起止</th>
              </tr>
            </thead>
            <tbody>
              {semesters.map((item) => (
                <tr key={item.id}>
                  <td>{item.code}</td>
                  <td>{item.name}</td>
                  <td>
                    {item.startDate ?? "-"} ~ {item.endDate ?? "-"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </article>
      </div>

      <article className="card">
        <header className="toolbar">
          <h3>任职</h3>
          <div className="form">
            <input
              placeholder="按人员筛选（可选）"
              value={filterPersonId}
              onChange={(e) => setFilterPersonId(e.target.value)}
            />
            <button className="ghost" type="button" onClick={() => void loadAssignments(filterPersonId)}>
              查询
            </button>
          </div>
        </header>
        {canAssign && (
          <div className="form">
            <select value={assignPersonId} onChange={(e) => setAssignPersonId(e.target.value)}>
              <option value="">选择人员</option>
              {members.map((member) => (
                <option key={member.personId} value={member.personId}>
                  {member.name}
                  {member.studentNo ? `（${member.studentNo}）` : ""}
                </option>
              ))}
            </select>
            <select value={assignPositionCode} onChange={(e) => setAssignPositionCode(e.target.value)}>
              <option value="">选择岗位</option>
              {positions.map((item) => (
                <option key={item.id} value={item.code}>
                  {item.name}
                </option>
              ))}
            </select>
            <select value={assignDeptId} onChange={(e) => setAssignDeptId(e.target.value)}>
              <option value="">部门（可选）</option>
              {departments.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name}
                </option>
              ))}
            </select>
            <select value={assignTermId} onChange={(e) => setAssignTermId(e.target.value)}>
              <option value="">届次（可选）</option>
              {terms.map((item) => (
                <option key={item.id} value={item.id}>
                  {item.name}
                </option>
              ))}
            </select>
            <input type="date" value={assignStart} onChange={(e) => setAssignStart(e.target.value)} />
            <input type="date" value={assignEnd} onChange={(e) => setAssignEnd(e.target.value)} />
            <input placeholder="原因（审计留痕）" value={assignReason} onChange={(e) => setAssignReason(e.target.value)} />
            <button
              className="primary"
              type="button"
              disabled={busy || !assignPersonId || !assignPositionCode}
              onClick={() => void assignPosition()}
            >
              登记任职
            </button>
          </div>
        )}
        <table className="table">
          <thead>
            <tr>
              <th>人员</th>
              <th>岗位</th>
              <th>起止</th>
              <th>状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {assignments.map((item) => {
              const position = positions.find((candidate) => candidate.id === item.positionId);
              return (
                <tr key={item.id}>
                  <td>{memberName(item.personId)}</td>
                  <td>{position?.name ?? item.positionId ?? "-"}</td>
                  <td>
                    {item.startDate ?? "-"} ~ {item.endDate ?? "至今"}
                  </td>
                  <td>{ASSIGN_STATUS[item.status] ?? item.status}</td>
                  <td>
                    {canAssign && item.status === "ACTIVE" && (
                      <button className="ghost" type="button" disabled={busy} onClick={() => void endAssignment(item.id)}>
                        结束任职
                      </button>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </article>
    </section>
  );
}