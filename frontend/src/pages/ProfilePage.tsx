import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarDays, Clock, Mail, Save, Target, User as UserIcon } from 'lucide-react';
import { api } from '../services/api';
import type { User } from '../types/api';
import { useAuth } from '../context/AuthContext';
import { ErrorState, Loading, PageHeader, Toast } from '../components/ui';

export default function ProfilePage() {
  const { setUser } = useAuth();
  const queryClient = useQueryClient();
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['profile'],
    queryFn: () => api<User>('/api/me'),
  });

  const [displayName, setDisplayName] = useState('');
  const [targetRole, setTargetRole] = useState('');
  const [experienceYears, setExperienceYears] = useState<number | ''>('');
  const [dailyGoalMinutes, setDailyGoalMinutes] = useState(30);
  const [targetInterviewDate, setTargetInterviewDate] = useState('');
  const [saving, setSaving] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  useEffect(() => {
    if (data) {
      setDisplayName(data.displayName ?? '');
      setTargetRole(data.targetRole ?? '');
      setExperienceYears(data.experienceYears ?? '');
      setDailyGoalMinutes(data.dailyGoalMinutes ?? 30);
      setTargetInterviewDate(data.targetInterviewDate ?? '');
    }
  }, [data]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 3000);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading profile…" />;
  if (error || !data) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const updated = await api<User>('/api/me', {
        method: 'PUT',
        body: {
          displayName: displayName.trim(),
          targetRole: targetRole.trim() || null,
          experienceYears: experienceYears === '' ? null : Number(experienceYears),
          dailyGoalMinutes: Number(dailyGoalMinutes),
          targetInterviewDate: targetInterviewDate || null,
        },
      });
      setUser(updated);
      queryClient.invalidateQueries({ queryKey: ['profile'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      setToast({ message: 'Profile and goals updated.', tone: 'success' });
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSaving(false);
    }
  };

  const daysToInterview = targetInterviewDate
    ? Math.ceil((new Date(targetInterviewDate).getTime() - new Date().setHours(0, 0, 0, 0)) / 86400000)
    : null;

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader eyebrow="Workspace" title="Profile & Goals" subtitle="Set your target role and daily study commitment. Your dashboard and recommendations use these goals." />
      {toast && <div className="mb-4"><Toast message={toast.message} tone={toast.tone} /></div>}

      <div className="mb-5 flex items-center gap-4 rounded-2xl border border-slate-200 bg-gradient-to-r from-indigo-500/10 via-violet-500/5 to-transparent p-5 dark:border-white/[0.06]">
        <div className="flex h-16 w-16 items-center justify-center rounded-2xl bg-gradient-to-br from-indigo-500 to-violet-600 text-xl font-bold text-white shadow-lg shadow-indigo-600/25">
          {data.displayName.slice(0, 1).toUpperCase()}
        </div>
        <div>
          <h2 className="text-lg font-bold">{data.displayName}</h2>
          <p className="flex items-center gap-1.5 text-xs text-slate-500"><Mail className="h-3.5 w-3.5" /> {data.email}</p>
          <div className="mt-1.5 flex flex-wrap gap-2">
            <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{data.role}</span>
            {data.targetRole && <span className="badge bg-slate-100 text-slate-600 dark:bg-white/[0.06] dark:text-slate-300">{data.targetRole}</span>}
            {daysToInterview != null && daysToInterview >= 0 && (
              <span className="badge bg-amber-500/10 text-amber-600"><CalendarDays className="h-3 w-3" /> {daysToInterview} days to interview</span>
            )}
          </div>
        </div>
      </div>

      <form onSubmit={save} className="card space-y-5 p-6">
        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label className="label" htmlFor="displayName"><UserIcon className="mr-1 inline h-3 w-3" /> Display name</label>
            <input id="displayName" required maxLength={120} className="input" value={displayName} onChange={(e) => setDisplayName(e.target.value)} />
          </div>
          <div>
            <label className="label" htmlFor="targetRole"><Target className="mr-1 inline h-3 w-3" /> Target role</label>
            <input id="targetRole" maxLength={100} className="input" placeholder="Senior Java Backend Engineer" value={targetRole} onChange={(e) => setTargetRole(e.target.value)} />
          </div>
          <div>
            <label className="label" htmlFor="experience">Years of experience</label>
            <input id="experience" type="number" min={0} max={60} className="input" placeholder="e.g. 5" value={experienceYears} onChange={(e) => setExperienceYears(e.target.value === '' ? '' : Number(e.target.value))} />
          </div>
          <div>
            <label className="label" htmlFor="dailyGoal"><Clock className="mr-1 inline h-3 w-3" /> Daily study goal (minutes)</label>
            <input id="dailyGoal" type="number" min={10} max={720} step={5} required className="input" value={dailyGoalMinutes} onChange={(e) => setDailyGoalMinutes(Number(e.target.value))} />
          </div>
          <div>
            <label className="label" htmlFor="interviewDate"><CalendarDays className="mr-1 inline h-3 w-3" /> Target interview date</label>
            <input id="interviewDate" type="date" className="input" value={targetInterviewDate} onChange={(e) => setTargetInterviewDate(e.target.value)} />
          </div>
        </div>
        <div className="flex items-center justify-between border-t border-slate-100 pt-5 dark:border-white/[0.06]">
          <p className="text-xs text-slate-500 dark:text-slate-400">Changes apply to your dashboard, streak goals and roadmap recommendations.</p>
          <button type="submit" disabled={saving} className="btn-primary"><Save className="h-4 w-4" /> {saving ? 'Saving…' : 'Save changes'}</button>
        </div>
      </form>
    </div>
  );
}
