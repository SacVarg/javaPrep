import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { KeyRound, LogOut, Moon, Server, Sun } from 'lucide-react';
import { api } from '../services/api';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { PageHeader, Toast } from '../components/ui';

export default function SettingsPage() {
  const { user, logout } = useAuth();
  const { theme, toggle } = useTheme();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [saving, setSaving] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data: health } = useQuery({
    queryKey: ['health'],
    queryFn: () => api<{ status: string; database?: string; timestamp?: string }>('/api/health'),
    retry: false,
  });

  const changePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setToast(null);
    if (newPassword !== confirm) {
      setToast({ message: 'New passwords do not match.', tone: 'error' });
      return;
    }
    setSaving(true);
    try {
      await api('/api/auth/change-password', { method: 'POST', body: { currentPassword, newPassword } });
      setToast({ message: 'Password changed. Other sessions remain valid until token expiry.', tone: 'success' });
      setCurrentPassword('');
      setNewPassword('');
      setConfirm('');
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader eyebrow="Workspace" title="Settings" subtitle="Appearance, account security and connection details." />
      {toast && <div className="mb-4"><Toast message={toast.message} tone={toast.tone} /></div>}

      <div className="space-y-5">
        <section className="card p-6">
          <h2 className="text-sm font-bold">Appearance</h2>
          <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Choose the interface theme. Your preference is stored locally in this browser.</p>
          <button onClick={toggle} className="mt-4 inline-flex items-center gap-2 rounded-xl border border-slate-200 px-4 py-2.5 text-sm font-semibold hover:border-indigo-300 dark:border-white/10">
            {theme === 'dark' ? <Moon className="h-4 w-4 text-indigo-400" /> : <Sun className="h-4 w-4 text-amber-500" />}
            {theme === 'dark' ? 'Dark theme (click for light)' : 'Light theme (click for dark)'}
          </button>
        </section>

        <section className="card p-6">
          <h2 className="flex items-center gap-2 text-sm font-bold"><KeyRound className="h-4 w-4 text-indigo-500" /> Change password</h2>
          <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Use 8–72 characters with at least one letter and one number.</p>
          <form onSubmit={changePassword} className="mt-4 grid gap-4 sm:grid-cols-3">
            <div>
              <label className="label" htmlFor="current">Current password</label>
              <input id="current" type="password" required autoComplete="current-password" className="input" value={currentPassword} onChange={(e) => setCurrentPassword(e.target.value)} />
            </div>
            <div>
              <label className="label" htmlFor="new">New password</label>
              <input id="new" type="password" required autoComplete="new-password" className="input" value={newPassword} onChange={(e) => setNewPassword(e.target.value)} />
            </div>
            <div>
              <label className="label" htmlFor="confirm">Confirm new password</label>
              <input id="confirm" type="password" required autoComplete="new-password" className="input" value={confirm} onChange={(e) => setConfirm(e.target.value)} />
            </div>
            <div className="sm:col-span-3">
              <button type="submit" disabled={saving} className="btn-primary">{saving ? 'Updating…' : 'Update password'}</button>
            </div>
          </form>
        </section>

        <section className="card p-6">
          <h2 className="flex items-center gap-2 text-sm font-bold"><Server className="h-4 w-4 text-indigo-500" /> Connection & session</h2>
          <dl className="mt-4 grid gap-3 text-xs sm:grid-cols-2">
            <div className="rounded-xl bg-slate-50 p-3.5 dark:bg-white/[0.03]">
              <dt className="text-slate-400">API base URL</dt>
              <dd className="mt-1 font-mono font-medium">{import.meta.env.VITE_API_BASE_URL || 'Same origin (/api)'}</dd>
            </div>
            <div className="rounded-xl bg-slate-50 p-3.5 dark:bg-white/[0.03]">
              <dt className="text-slate-400">Backend health</dt>
              <dd className="mt-1 font-medium">{health ? `${health.status}${health.database ? ` · DB ${health.database}` : ''}` : 'Unreachable'}</dd>
            </div>
            <div className="rounded-xl bg-slate-50 p-3.5 dark:bg-white/[0.03]">
              <dt className="text-slate-400">Signed in as</dt>
              <dd className="mt-1 font-medium">{user?.email} ({user?.role})</dd>
            </div>
            <div className="rounded-xl bg-slate-50 p-3.5 dark:bg-white/[0.03]">
              <dt className="text-slate-400">Auth storage</dt>
              <dd className="mt-1 font-medium">JWT bearer token in browser localStorage</dd>
            </div>
          </dl>
          <button onClick={logout} className="btn-danger mt-5 text-xs"><LogOut className="h-3.5 w-3.5" /> Sign out of this browser</button>
        </section>
      </div>
    </div>
  );
}
