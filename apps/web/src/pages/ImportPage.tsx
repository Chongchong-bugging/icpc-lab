import { useRef, useState } from "react";
import { errorText } from "../api";
import { useAuth } from "../auth";
import { downloadBlob, saveBlob, upload } from "../upload";

type ImportErrorView = { rowNo: number; column?: string; code: string; message: string; rawValue?: string };
type BatchView = {
  id: string;
  kind: string;
  fileName: string;
  status: string;
  totalRows: number;
  validRows: number;
  invalidRows: number;
  errorCount: number;
  duplicate: boolean;
  appliedAt?: string;
  errors: ImportErrorView[];
};

const KINDS: Record<string, string> = {
  MEMBER: "会员名单",
  ATTENDANCE: "考勤",
  RESULT: "比赛成绩",
  PROBLEM: "题目",
};

const STATUS_TEXT: Record<string, string> = {
  PREVIEW: "已校验",
  APPLIED: "已入账",
  FAILED: "校验未通过",
};

const TEMPLATES: Record<string, string> = {
  MEMBER: "学号,姓名,年级,专业,部门编码",
  ATTENDANCE: "学号,标题,状态,分钟",
  RESULT: "赛事名称,参赛对象,名次,分数,奖项",
  PROBLEM: "标题,来源,主算法编码,链接,难度,题面",
};

export function ImportPage() {
  const { can } = useAuth();
  const inputRef = useRef<HTMLInputElement>(null);
  const [kind, setKind] = useState("MEMBER");
  const [batch, setBatch] = useState<BatchView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function pickFile(): File | null {
    const file = inputRef.current?.files?.[0];
    if (!file) {
      setError("请选择 CSV 文件。");
      return null;
    }
    return file;
  }

  async function preview() {
    const file = pickFile();
    if (!file) {
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const form = new FormData();
      form.append("file", file);
      const result = await upload<BatchView>(`/api/v1/imports/preview?kind=${kind}`, form);
      setBatch(result);
      setNotice(
        result.invalidRows > 0
          ? `校验完成：${result.validRows} 行有效、${result.invalidRows} 行有问题；修正后可重新校验或仅导入有效行。`
          : `校验通过：共 ${result.validRows} 行，可入账。`,
      );
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  async function apply() {
    if (!batch) {
      return;
    }
    const file = pickFile();
    if (!file) {
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const form = new FormData();
      form.append("file", file);
      const result = await upload<BatchView>(`/api/v1/imports/${batch.id}/apply`, form);
      setBatch(result);
      setNotice(`已入账：${result.validRows} 行；重复导入不会重复写入。`);
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  async function downloadErrors() {
    if (!batch) {
      return;
    }
    try {
      const blob = await downloadBlob(`/api/v1/imports/${batch.id}/errors.csv`);
      saveBlob(blob, `import-errors-${batch.id}.csv`);
    } catch (ex) {
      setError(errorText(ex));
    }
  }

  return (
    <main className="panel">
      <header className="toolbar">
        <h1>批量导入</h1>
        <span className="small">先校验再入账；有错整批不写，错误清单可下载</span>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {!can("import:write") && <p className="muted">当前账号没有导入权限（import:write）。</p>}

      <section className="card">
        <h2>选择类型与文件</h2>
        <div className="grid">
          <label className="field">
            导入类型
            <select
              value={kind}
              onChange={(event) => {
                setKind(event.target.value);
                setBatch(null);
              }}
            >
              {Object.entries(KINDS).map(([key, label]) => (
                <option key={key} value={key}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            CSV 文件
            <input ref={inputRef} type="file" accept=".csv,text/csv" />
          </label>
        </div>
        <p className="small">表头示例：{TEMPLATES[kind]}</p>
        <button className="primary" disabled={busy || !can("import:write")} onClick={() => void preview()}>
          校验
        </button>
        <button className="primary" disabled={busy || !batch || !can("import:write")} onClick={() => void apply()}>
          入账
        </button>
        {batch && batch.errorCount > 0 && (
          <button className="ghost" onClick={() => void downloadErrors()}>
            下载错误清单
          </button>
        )}
      </section>

      {batch && (
        <section className="card">
          <h2>批次结果</h2>
          <table>
            <tbody>
              <tr>
                <th>文件</th>
                <td>{batch.fileName}</td>
              </tr>
              <tr>
                <th>状态</th>
                <td>{STATUS_TEXT[batch.status] ?? batch.status}</td>
              </tr>
              <tr>
                <th>行数</th>
                <td>
                  共 {batch.totalRows} 行，有效 {batch.validRows} 行，无效 {batch.invalidRows} 行
                </td>
              </tr>
              <tr>
                <th>重复导入</th>
                <td>{batch.duplicate ? "是（同一文件内容已处理过）" : "否"}</td>
              </tr>
            </tbody>
          </table>
          {batch.errors.length > 0 && (
            <table>
              <thead>
                <tr>
                  <th>行号</th>
                  <th>列</th>
                  <th>错误码</th>
                  <th>说明</th>
                </tr>
              </thead>
              <tbody>
                {batch.errors.map((row, index) => (
                  <tr key={`${row.rowNo}-${row.code}-${index}`}>
                    <td>{row.rowNo}</td>
                    <td>{row.column ?? "—"}</td>
                    <td className="code">{row.code}</td>
                    <td>{row.message}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}
    </main>
  );
}