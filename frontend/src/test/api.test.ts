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

  it('handles non-JSON error responses with a fallback message', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('Bad Gateway', { status: 502, headers: { 'Content-Type': 'text/plain' } })));
    const err = await api('/api/health').catch((e) => e);
    expect(err).toBeInstanceOf(ApiError);
    const apiError = err as ApiError;
    expect(apiError.status).toBe(502);
    expect(apiError.code).toBe('ERROR');
  });
});
