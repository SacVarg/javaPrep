import { describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import LoginPage from '../pages/LoginPage';
import { AuthProvider } from '../context/AuthContext';

function renderLogin() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/dashboard" element={<div>Dashboard reached</div>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('LoginPage', () => {
  it('does not expose public registration or account-creation info', () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(JSON.stringify({ message: 'not found' }), { status: 404 })));
    renderLogin();
    expect(screen.queryByRole('link', { name: /create an account|register|sign up/i })).not.toBeInTheDocument();
    expect(screen.queryByText(/register with your own email/i)).not.toBeInTheDocument();
    expect(screen.getByText(/ask an administrator to create an account/i)).toBeInTheDocument();
  });

  it('posts credentials, stores the token and navigates to the dashboard', async () => {
    const fetchMock = vi.fn().mockImplementation(async (url: string) => {
      if (url === '/api/auth/login') {
        return new Response(
          JSON.stringify({
            token: 'jwt-token',
            tokenType: 'Bearer',
            expiresAt: new Date(Date.now() + 3600000).toISOString(),
            user: { id: 1, email: 'dev@example.com', displayName: 'Dev', role: 'USER', dailyGoalMinutes: 30 },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      return new Response(JSON.stringify({ message: 'not found' }), { status: 404, headers: { 'Content-Type': 'application/json' } });
    });
    vi.stubGlobal('fetch', fetchMock);

    const user = userEvent.setup();
    renderLogin();

    await user.type(screen.getByLabelText(/email or username/i), 'dev@example.com');
    await user.type(screen.getByLabelText('Password'), 'Password123');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(screen.getByText('Dashboard reached')).toBeInTheDocument());
    expect(localStorage.getItem('academy_token')).toBe('jwt-token');
    const loginCall = fetchMock.mock.calls.find(([u]) => u === '/api/auth/login');
    expect(loginCall).toBeTruthy();
    expect(JSON.parse(loginCall![1].body)).toEqual({ email: 'dev@example.com', password: 'Password123' });
  });

  it('shows the server error message when login fails', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ code: 'INVALID_CREDENTIALS', message: 'Invalid email or password' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        }),
      ),
    );
    const user = userEvent.setup();
    renderLogin();

    await user.type(screen.getByLabelText(/email or username/i), 'dev@example.com');
    await user.type(screen.getByLabelText('Password'), 'WrongPass1');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText('Invalid email or password')).toBeInTheDocument();
    expect(localStorage.getItem('academy_token')).toBeNull();
  });
});
