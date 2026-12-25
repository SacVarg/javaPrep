import { beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError, getToken, setToken } from '../services/api';

describe('API client', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('stores and clears the JWT token', () => {
    expect(getToken()).toBeNull();
    setToken('abc.def.ghi');
    expect(getToken()).toBe('abc.def.ghi');
    setToken(null);
    expect(getToken()).toBeNull();
  });

  it('attaches bearer token, serializes JSON body and skips empty query params', async () => {
    setToken('test-token');
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ content: [], totalElements: 0 }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );
    vi.stubGlobal('fetch', fetchMock);

    await api('/api/questions', {
      method: 'POST',
      body: { rating: 4 },
      params: { page: 2, subject: '', difficulty: 'HARD', bookmarked: false },
    });

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/questions?page=2&difficulty=HARD&bookmarked=false');
    expect(init.headers.Authorization).toBe('Bearer test-token');
    expect(init.headers['Content-Type']).toBe('application/json');
    expect(JSON.parse(init.body)).toEqual({ rating: 4 });
  });

  it('throws ApiError with server code and message, and clears token on 401', async () => {
    setToken('expired-token');
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ code: 'INVALID_CREDENTIALS', message: 'Invalid email or password' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        }),
      ),
    );

    await expect(api('/api/questions')).rejects.toMatchObject({
      status: 401,
      code: 'INVALID_CREDENTIALS',
      message: 'Invalid email or password',
    });
    expect(getToken()).toBeNull();
  });

  it('returns undefined for 204 responses', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 204 })));
    await expect(api('/api/notes/QUESTION/1', { method: 'DELETE' })).resolves.toBeUndefined();
  });

  it('returns a friendly ApiError for HTML gateway errors instead of dumping the HTML page', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('<html><body>502 Bad Gateway</body></html>', { status: 502, headers: { 'Content-Type': 'text/html' } })));
    const err = await api('/api/health').catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    const apiError = err as ApiError;
    expect(apiError.status).toBe(502);
    expect(apiError.code).toBe('SERVICE_UNAVAILABLE');
    expect(apiError.message).toMatch(/starting up or temporarily unavailable/i);
  });

  it('retries transient gateway failures and network errors when retries are requested', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(new Response('Bad Gateway', { status: 502, headers: { 'Content-Type': 'text/html' } }))
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))
      .mockResolvedValueOnce(new Response(JSON.stringify({ ok: true }), { status: 200, headers: { 'Content-Type': 'application/json' } }));
    vi.stubGlobal('fetch', fetchMock);

    await expect(api('/api/auth/login', { method: 'POST', body: {}, retries: 2, retryDelayMs: 1 })).resolves.toEqual({ ok: true });
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it('turns network failures into a readable ApiError', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));
    const err = await api('/api/auth/login', { method: 'POST', body: {} }).catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    const apiError = err as ApiError;
    expect(apiError).toMatchObject({ status: 0, code: 'NETWORK_ERROR' });
    expect(apiError.message).toMatch(/unable to reach the server/i);
  });

  it('keeps the auth token and does not emit logout on transient 502/503 or network failures', async () => {
    setToken('still-valid-token');
    const unauthorized = vi.fn();
    window.addEventListener('academy:unauthorized', unauthorized);

    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(
      new Response('<html>503 Service Unavailable</html>', { status: 503, headers: { 'Content-Type': 'text/html' } }),
    ));
    await expect(api('/api/auth/me')).rejects.toMatchObject({ status: 503, code: 'SERVICE_UNAVAILABLE' });
    expect(getToken()).toBe('still-valid-token');
    expect(unauthorized).not.toHaveBeenCalled();

    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));
    await expect(api('/api/auth/me')).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' });
    expect(getToken()).toBe('still-valid-token');
    expect(unauthorized).not.toHaveBeenCalled();
    window.removeEventListener('academy:unauthorized', unauthorized);
  });

  it('does not let a stale 401 clear a newer login token', async () => {
    setToken('old-token');
    let resolveFetch!: (response: Response) => void;
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => new Promise<Response>((resolve) => {
      resolveFetch = resolve;
    })));

    const pending = api('/api/questions');
    setToken('new-token');
    resolveFetch(new Response(JSON.stringify({ code: 'UNAUTHORIZED', message: 'Session expired' }), {
      status: 401,
      headers: { 'Content-Type': 'application/json' },
    }));

    await expect(pending).rejects.toMatchObject({ status: 401 });
    expect(getToken()).toBe('new-token');
  });
});
