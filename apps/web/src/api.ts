export type ApiErrorBody = { code?: string; message?: string };

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, code: string, message: string) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
  }
}

const TOKEN_KEY = "icpc.accessToken";
let accessToken: string | null = sessionStorage.getItem(TOKEN_KEY);

export function setAccessToken(token: string | null): void {
  accessToken = token;
  if (token) {
    sessionStorage.setItem(TOKEN_KEY, token);
  } else {
    sessionStorage.removeItem(TOKEN_KEY);
  }
}

export function hasAccessToken(): boolean {
  return accessToken !== null;
}

async function refresh(): Promise<boolean> {
  try {
    const response = await fetch("/api/v1/auth/refresh", { method: "POST", credentials: "include" });
    if (!response.ok) {
      setAccessToken(null);
      return false;
    }
    const body = (await response.json()) as { accessToken?: string };
    if (!body.accessToken) {
      setAccessToken(null);
      return false;
    }
    setAccessToken(body.accessToken);
    return true;
  } catch {
    setAccessToken(null);
    return false;
  }
}

async function parseError(response: Response): Promise<ApiError> {
  let code = `HTTP_${response.status}`;
  let message = `请求失败（HTTP ${response.status}）`;
  try {
    const body = (await response.json()) as ApiErrorBody;
    if (body.code) {
      code = body.code;
    }
    if (body.message) {
      message = body.message;
    }
  } catch {
    // 非 JSON 错误体，保留默认信息
  }
  return new ApiError(response.status, code, message);
}

export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const send = async (): Promise<Response> => {
    const headers = new Headers(init.headers);
    if (accessToken) {
      headers.set("Authorization", `Bearer ${accessToken}`);
    }
    if (init.body !== undefined && init.body !== null && !headers.has("Content-Type")) {
      headers.set("Content-Type", "application/json");
    }
    return fetch(path, { ...init, headers, credentials: "include" });
  };

  let response = await send();
  if (response.status === 401 && (await refresh())) {
    response = await send();
  }
  if (!response.ok) {
    throw await parseError(response);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export function errorText(error: unknown): string {
  if (error instanceof ApiError) {
    return `${error.message}（${error.code}）`;
  }
  return error instanceof Error ? error.message : "未知错误";
}