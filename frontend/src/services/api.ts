const BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined)?.replace(/\/$/, '') ?? '';
const TOKEN_KEY = 'academy_token';
const RETRYABLE_STATUSES = new Set([502, 503, 504]);

const COLD_START_MESSAGE = 'The server is starting up or temporarily unavailable. Please try again in a moment.';
const NETWORK_MESSAGE = 'Unable to reach the server. It may be starting up — please try again in a moment.';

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

/** Best-effort ping so a sleeping Render instance starts waking while the user types. */
export async function warmUpBackend(): Promise<void> {
  try {
    await fetch(`${BASE_URL}/api/health`, {
      method: 'GET',
      headers: { Accept: 'application/json' },
      cache: 'no-store',
    });
  } catch {
    // Ignore: login retries handle a cold or temporarily unavailable backend.
  }
}

function wait(ms: number) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

type Options = Omit<RequestInit, 'body'> & {
  body?: unknown;
  params?: Record<string, string | number | boolean | undefined | null>;
  retries?: number;
  retryDelayMs?: number;
};

export async function api<T>(path: string, options: Options = {}): Promise<T> {
  const { body, params, headers: customHeaders, retries = 0, retryDelayMs = 2000, ...rest } = options;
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

  for (let attempt = 0; ; attempt += 1) {
    let response: Response;
    try {
      response = await fetch(url, {
        ...rest,
        headers,
        body: body !== undefined ? JSON.stringify(body) : undefined,
      });
    } catch {
      if (attempt < retries) {
        await wait(retryDelayMs);
        continue;
      }
      throw new ApiError(0, 'NETWORK_ERROR', NETWORK_MESSAGE);
    }

    if (RETRYABLE_STATUSES.has(response.status) && attempt < retries) {
      await wait(retryDelayMs);
      continue;
    }

    if (response.status === 204) return undefined as T;

    if (!response.ok && RETRYABLE_STATUSES.has(response.status)) {
      throw new ApiError(response.status, 'SERVICE_UNAVAILABLE', COLD_START_MESSAGE);
    }

    const contentType = response.headers.get('content-type') ?? '';
    const data = contentType.includes('application/json') ? await response.json() : await response.text();

    if (!response.ok) {
      if (response.status === 401 && !path.startsWith('/api/auth/login')) {
        // Only clear the token if it is still the token this request used; a stale
        // 401 must not log out a newer session. Transient 502/503/network failures
        // never reach this branch and keep the session intact.
        if (getToken() === token) {
          setToken(null);
          window.dispatchEvent(new Event('academy:unauthorized'));
        }
      }
      const message = typeof data === 'object' && data ? (data.message ?? data.error ?? 'Request failed') : String(data || 'Request failed');
      const code = typeof data === 'object' && data ? (data.code ?? 'ERROR') : 'ERROR';
      throw new ApiError(response.status, code, message);
    }
    return data as T;
  }
}
