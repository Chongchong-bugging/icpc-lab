import { useRef, useState } from "react";
import { errorText } from "../api";
import { useAuth } from "../auth";
import { upload } from "../upload";

type FileView = {
  id: string;
  originalName: string;
  contentType?: string;
  sizeBytes: number;
  sha256?: string;
  visibility?: string;
  objectType?: string;
  createdAt?: string;
  downloadUrl: string;
};

const VISIBILITY: Record<string, string> = {
  PRIVATE: "仅本人",
  SCOPED: "授权范围",
  INTERNAL: "内部可见",
};

export function AttachmentsPage() {
  const { can } = useAuth();
  const inputRef = useRef<HTMLInputElement>(null);
  const [visibility, setVisibility] = useState("SCOPED");
  const [objectType, setObjectType] = useState("");
  const [uploaded, setUploaded] = useState<FileView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit() {
    const file = inputRef.current?.files?.[0];
    if (!file) {
      setError("请选择要上传的文件。");
      return;
    }
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const form = new FormData();
      form.append("file", file);
      form.append("visibility", visibility);
      if (objectType.trim()) {
        form.append("objectType", objectType.trim());
      }
      const view = await upload<FileView>("/api/v1/files", form);
      setUploaded(view);
      setNotice("上传成功；下载链接为 5 分钟内有效的签名地址。");
    } catch (ex) {
      setError(errorText(ex));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="panel">
      <header className="toolbar">
        <h1>附件</h1>
        <span className="small">TECH-13 上传需 `file:upload`；下载走签名地址且绑定用户与有效期</span>
      </header>
      {error && <p className="error">{error}</p>}
      {notice && <p className="ok">{notice}</p>}

      {!can("file:upload") && <p className="muted">当前账号没有上传权限（file:upload）。</p>}

      <section className="card">
        <h2>上传文件</h2>
        <div className="grid">
          <label className="field">
            文件
            <input ref={inputRef} type="file" />
          </label>
          <label className="field">
            可见范围
            <select value={visibility} onChange={(event) => setVisibility(event.target.value)}>
              {Object.entries(VISIBILITY).map(([key, label]) => (
                <option key={key} value={key}>
                  {label}
                </option>
              ))}
            </select>
          </label>
          <label className="field">
            关联对象类型（可空）
            <input value={objectType} onChange={(event) => setObjectType(event.target.value)} placeholder="如 contest_registration" />
          </label>
        </div>
        <button className="primary" disabled={busy || !can("file:upload")} onClick={() => void submit()}>
          上传
        </button>
      </section>

      {uploaded && (
        <section className="card">
          <h2>已上传</h2>
          <table>
            <tbody>
              <tr>
                <th>文件名</th>
                <td>{uploaded.originalName}</td>
              </tr>
              <tr>
                <th>大小</th>
                <td>{Math.round(uploaded.sizeBytes / 1024)} KB</td>
              </tr>
              <tr>
                <th>sha256</th>
                <td className="code">{uploaded.sha256 ?? "—"}</td>
              </tr>
              <tr>
                <th>可见范围</th>
                <td>{uploaded.visibility ? (VISIBILITY[uploaded.visibility] ?? uploaded.visibility) : "—"}</td>
              </tr>
              <tr>
                <th>下载</th>
                <td>
                  <a className="primary" href={uploaded.downloadUrl} target="_blank" rel="noreferrer">
                    打开签名下载链接
                  </a>
                </td>
              </tr>
            </tbody>
          </table>
        </section>
      )}
    </main>
  );
}