import { useCallback, useEffect, useState } from "react";
import { api, errorText } from "../api";

type Term = { id: string; code: string; name: string };
type Meeting = {
  id: string;
  termCode: string;
  title: string;
  heldAt: string | null;
  location: string | null;
  minutes: string | null;
  creatorName: string;
};
type Election = {
  id: string;
  termCode: string;
  title: string;
  status: string;
  candidates: number;
  ballots: number;
};
type Candidate = { id: string; personId: string; name: string; statement: string | null; votes: number };
type Result = { candidateId: string; name: string; votes: number; ranked: number };

const STATUS_TEXT: Record<string, string> = {
  DRAFT: "筹备中",
  PUBLISHED: "投票中",
  CLOSED: "已结束",
};

export function GovernancePage() {
  const [terms, setTerms] = useState<Term[]>([]);
  const [termId, setTermId] = useState("");
  const [meetings, setMeetings] = useState<Meeting[]>([]);
  const [elections, setElections] = useState<Election[]>([]);
  const [candidates, setCandidates] = useState<Record<string, Candidate[]>>({});
  const [results, setResults] = useState<Record<string, Result[]>>({});
  const [meeting, setMeeting] = useState({ title: "", heldAt: "", location: "", minutes: "" });
  const [electionTitle, setElectionTitle] = useState("");
  const [candidatePerson, setCandidatePerson] = useState("");
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");

  const load = useCallback(async (nextTermId: string) => {
    if (!nextTermId) {
      return;
    }
    try {
      const [meetingRows, electionRows] = await Promise.all([
        api<Meeting[]>(`/api/v1/governance/meetings?termId=${nextTermId}`),
        api<Election[]>(`/api/v1/governance/elections?termId=${nextTermId}`),
      ]);
      setMeetings(meetingRows);
      setElections(electionRows);
      setError("");
    } catch (caught) {
      setError(errorText(caught));
    }
  }, []);

  useEffect(() => {
    api<Term[]>("/api/v1/org/terms")
      .then((rows) => {
        setTerms(rows);
        if (rows.length > 0) {
          setTermId(rows[0].id);
          void load(rows[0].id);
        }
      })
      .catch((caught: unknown) => setError(errorText(caught)));
  }, [load]);

  const createMeeting = async () => {
    try {
      await api<Meeting>("/api/v1/governance/meetings", {
        method: "POST",
        body: JSON.stringify({
          termId,
          title: meeting.title,
          heldAt: meeting.heldAt ? `${meeting.heldAt}:00+08:00` : null,
          location: meeting.location || null,
          minutes: meeting.minutes || null,
        }),
      });
      setMessage("会议记录已保存。");
      setMeeting({ title: "", heldAt: "", location: "", minutes: "" });
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const createElection = async () => {
    try {
      await api<Election>("/api/v1/governance/elections", {
        method: "POST",
        body: JSON.stringify({ termId, title: electionTitle }),
      });
      setMessage("换届已创建，登记候选人后公示。");
      setElectionTitle("");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const showCandidates = async (electionId: string) => {
    try {
      const rows = await api<Candidate[]>(`/api/v1/governance/elections/${electionId}/candidates`);
      setCandidates({ ...candidates, [electionId]: rows });
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const addCandidate = async (electionId: string) => {
    try {
      await api<Candidate>(`/api/v1/governance/elections/${electionId}/candidates`, {
        method: "POST",
        body: JSON.stringify({ personId: candidatePerson, statement: "愿意服务" }),
      });
      setMessage("候选人已登记。");
      setCandidatePerson("");
      await showCandidates(electionId);
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const publish = async (electionId: string) => {
    try {
      await api<Election>(`/api/v1/governance/elections/${electionId}/publish`, { method: "POST" });
      setMessage("换届已公示，进入投票期。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const vote = async (electionId: string, candidateId: string) => {
    try {
      await api<Candidate>(`/api/v1/governance/elections/${electionId}/ballots`, {
        method: "POST",
        body: JSON.stringify({ candidateId }),
      });
      setMessage("投票成功。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  const close = async (electionId: string) => {
    try {
      await api<Election>(`/api/v1/governance/elections/${electionId}/close`, { method: "POST" });
      const rows = await api<Result[]>(`/api/v1/governance/elections/${electionId}/results`);
      setResults({ ...results, [electionId]: rows });
      setMessage("投票已结束，结果已存档。");
      await load(termId);
    } catch (caught) {
      setError(errorText(caught));
    }
  };

  return (
    <section className="panel">
      <header className="toolbar">
        <div>
          <p className="eyebrow">FR-34 治理</p>
          <h2>会议与换届</h2>
        </div>
        <label className="field">
          学期
          <select
            value={termId}
            onChange={(event) => {
              setTermId(event.target.value);
              void load(event.target.value);
            }}
          >
            {terms.map((term) => (
              <option key={term.id} value={term.id}>
                {term.code} {term.name}
              </option>
            ))}
          </select>
        </label>
      </header>

      <article className="card">
        <h3>会议记录</h3>
        <label className="field">
          标题
          <input value={meeting.title} onChange={(event) => setMeeting({ ...meeting, title: event.target.value })} />
        </label>
        <label className="field">
          时间
          <input
            type="datetime-local"
            value={meeting.heldAt}
            onChange={(event) => setMeeting({ ...meeting, heldAt: event.target.value })}
          />
        </label>
        <label className="field">
          地点
          <input value={meeting.location} onChange={(event) => setMeeting({ ...meeting, location: event.target.value })} />
        </label>
        <label className="field">
          纪要
          <textarea rows={3} value={meeting.minutes} onChange={(event) => setMeeting({ ...meeting, minutes: event.target.value })} />
        </label>
        <button className="primary" onClick={createMeeting} disabled={!termId || !meeting.title.trim()}>
          保存会议
        </button>
        <ul>
          {meetings.map((row) => (
            <li key={row.id}>
              {row.title}（{row.heldAt ?? "时间待定"}）
            </li>
          ))}
        </ul>
      </article>

      <article className="card">
        <h3>换届</h3>
        <label className="field">
          换届名称
          <input value={electionTitle} onChange={(event) => setElectionTitle(event.target.value)} placeholder="如：2026 换届" />
        </label>
        <button className="primary" onClick={createElection} disabled={!termId || !electionTitle.trim()}>
          创建换届
        </button>
        <table>
          <thead>
            <tr>
              <th>名称</th>
              <th>状态</th>
              <th>候选人</th>
              <th>票数</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {elections.map((row) => (
              <tr key={row.id}>
                <td>{row.title}</td>
                <td>{STATUS_TEXT[row.status] ?? row.status}</td>
                <td>{row.candidates}</td>
                <td>{row.ballots}</td>
                <td>
                  <button className="ghost" onClick={() => showCandidates(row.id)}>
                    查看候选人
                  </button>
                  {row.status === "DRAFT" && (
                    <>
                      <input
                        placeholder="候选人 personId"
                        value={candidatePerson}
                        onChange={(event) => setCandidatePerson(event.target.value)}
                      />
                      <button className="ghost" onClick={() => addCandidate(row.id)} disabled={!candidatePerson.trim()}>
                        登记候选人
                      </button>
                      <button className="ghost" onClick={() => publish(row.id)}>
                        公示
                      </button>
                    </>
                  )}
                  {row.status === "PUBLISHED" && (
                    <>
                      <button className="ghost" onClick={() => vote(row.id, candidates[row.id]?.[0]?.id ?? "")}>
                        投第一候选人
                      </button>
                      <button className="ghost" onClick={() => close(row.id)}>
                        结束投票
                      </button>
                    </>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {Object.entries(candidates).map(([electionId, rows]) => (
          <div key={electionId}>
            <h4>候选人</h4>
            <ul>
              {rows.map((row) => (
                <li key={row.id}>
                  {row.name}：{row.votes} 票
                </li>
              ))}
            </ul>
          </div>
        ))}
        {Object.entries(results).map(([electionId, rows]) => (
          <div key={`result-${electionId}`}>
            <h4>结果</h4>
            <ul>
              {rows.map((row) => (
                <li key={row.candidateId}>
                  第 {row.ranked} 名：{row.name}（{row.votes} 票）
                </li>
              ))}
            </ul>
          </div>
        ))}
      </article>

      {message && <p className="status ok">{message}</p>}
      {error && <p className="error">{error}</p>}
    </section>
  );
}