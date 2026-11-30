export class UploadError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = "UploadError";
    this.status = status;
    this.code = code;
  }
}

function authHeaders(): Record<string, string> {
  const token = sessionStorage.getItem("icpc.accessToken");
  return token ? { Authorization: `Bearer ${token}` } : {};
}

/** 多部分上传：不能走 api()，因为 api() 会给有 body 的请求补 application/json。 */
export async function upload<T>(path: string, form: FormData): Promise<T> {
  const response = await fetch(path, {
    method: "POST",
    body: form,
    headers: authHeaders(),
    credentials: "include",
  });
  if (!response.ok) {
    throw await toError(response);
  }
  return (await response.json()) as T;
}

/** 授权下载文本（如导入错误清单），返回 Blob 供触发保存。 */
export async function downloadBlob(path: string): Promise<Blob> {
  const response = await fetch(path, { headers: authHeaders(), credentials: "include" });
  if (!response.ok) {
    throw await toError(response);
  }
  return response.blob();
}

async function toError(response: Response): Promise<UploadError> {
  let code = `HTTP_${response.status}`;
  let message = `请求失败（HTTP ${response.status}）`;
  try {
    const body = (await response.json()) as { code?: string; message?: string };
    if (body.code) {
      code = body.code;
    }
    if (body.message) {
      message = body.message;
    }
  } catch {
    // 非 JSON 错误体，保留默认信息
  }
  return new UploadError(response.status, code, message);
}

export function saveBlob(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = fileName;
  anchor.click();
  URL.revokeObjectURL(url);
}