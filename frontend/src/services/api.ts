const BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, '') ?? '';
const TOKEN_KEY = 'academy_token';

export class ApiError extends Error {
  status: number;
  code: string;
  constructor(status: number, code: string, message: string) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token);
  else localStorage.removeItem(TOKEN_KEY);
}

type Options = Omit<RequestInit, 'body'> & { body?: unknown; params?: Record<string, string | number | boolean | undefined | null> };

export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const { body, params, headers: customHeaders, ...rest } = options;
  let url = `${BASE_URL}${path}`;
  if (params) {
    const qs = new URLSearchParams();
    Object.entries(params).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== '') qs.set(k, String(v));
    });
    const q = qs.toString();
    if (q) url += (url.includes('?') ? '&' : '?') + q;
  }
  const headers: Record<string, string> = { Accept: 'application/json', ...(customHeaders as Record<string, string> | undefined) };
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';

  const response = await fetch(url, {
    ...rest,
    headers,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });

  if (response.status === 204) return undefined as T;

  const contentType = response.headers.get('content-type') ?? '';
  const data = contentType.includes('application/json') ? await response.json() : await response.text();

  if (!response.ok) {
    if (response.status === 401 && !path.startsWith('/api/auth/login')) {
      setToken(null);
      window.dispatchEvent(new Event('academy:unauthorized'));
    }
    const message = typeof data === 'object' && data ? (data.message ?? data.error ?? 'Request failed') : String(data || 'Request failed');
    const code = typeof data === 'object' && data ? (data.code ?? 'ERROR') : 'ERROR';
    throw new ApiError(response.status, code, message);
  }
  return data as T;
}
