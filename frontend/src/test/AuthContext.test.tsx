import { beforeEach, describe, expect, it, vi } from 'vitest';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AuthProvider, useAuth } from '../context/AuthContext';
import { getToken, setToken } from '../services/api';

const user = {
  id: 1,
  email: 'admin@test.local',
  displayName: 'Admin',
  role: 'ADMIN',
  active: true,
  dailyGoalMinutes: 30,
};

function SessionProbe() {
  const { user: current, loading, refresh } = useAuth();
  if (loading) return <div>Restoring session…</div>;
  if (!current) return <div>Not authenticated</div>;
  return (
    <div>
      <span>Signed in: {current.displayName}</span>
      <button onClick={() => refresh()}>Refresh session</button>
    </div>
  );
}

function renderSession() {
  return render(
    <AuthProvider>
      <SessionProbe />
    </AuthProvider>,
  );
}

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('AuthContext session restore', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('keeps the token during a transient 503 and restores the session once the backend recovers', async () => {
    setToken('valid-token');
    const unauthorized = vi.fn();
    window.addEventListener('academy:unauthorized', unauthorized);
    vi.useFakeTimers();
    try {
      const fetchMock = vi
        .fn()
        .mockResolvedValueOnce(new Response('<html>502 Bad Gateway</html>', {
          status: 502,
          headers: { 'Content-Type': 'text/html' },
        }))
        .mockResolvedValueOnce(jsonResponse(user));
      vi.stubGlobal('fetch', fetchMock);

      renderSession();
      await act(async () => {
        await Promise.resolve();
        await Promise.resolve();
      });

      expect(screen.getByText(/Restoring session/)).toBeInTheDocument();
      expect(screen.queryByText('Not authenticated')).not.toBeInTheDocument();
      expect(getToken()).toBe('valid-token');
      expect(unauthorized).not.toHaveBeenCalled();

      await act(async () => {
        await vi.advanceTimersByTimeAsync(3000);
        await Promise.resolve();
        await Promise.resolve();
      });

      expect(screen.getByText('Signed in: Admin')).toBeInTheDocument();
      expect(getToken()).toBe('valid-token');
      expect(fetchMock).toHaveBeenCalledTimes(2);
    } finally {
      vi.useRealTimers();
      window.removeEventListener('academy:unauthorized', unauthorized);
    }
  });

  it('clears the token and session when authentication is actually unauthorized (401)', async () => {
    setToken('expired-token');
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(
      jsonResponse({ code: 'UNAUTHORIZED', message: 'Session expired' }, 401),
    ));

    renderSession();

    expect(await screen.findByText('Not authenticated')).toBeInTheDocument();
    expect(getToken()).toBeNull();
  });

  it('keeps an already restored user through transient refresh errors, and clears only on 401', async () => {
    setToken('valid-token');
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(jsonResponse(user))
      .mockResolvedValueOnce(new Response('Service Unavailable', { status: 503 }))
      .mockResolvedValueOnce(jsonResponse({ message: 'Unauthorized' }, 401));
    vi.stubGlobal('fetch', fetchMock);
    const userEventSetup = userEvent.setup();

    renderSession();
    expect(await screen.findByText('Signed in: Admin')).toBeInTheDocument();

    await userEventSetup.click(screen.getByRole('button', { name: /Refresh session/i }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2));
    expect(screen.getByText('Signed in: Admin')).toBeInTheDocument();
    expect(getToken()).toBe('valid-token');

    await userEventSetup.click(screen.getByRole('button', { name: /Refresh session/i }));
    expect(await screen.findByText('Not authenticated')).toBeInTheDocument();
    expect(getToken()).toBeNull();
  });
});
