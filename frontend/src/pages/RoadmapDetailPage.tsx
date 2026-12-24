import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft, CheckCircle2, Circle, Clock, Code2, FileQuestion, Layers, ListChecks, RefreshCw, RotateCcw, Sparkles,
} from 'lucide-react';
import { api } from '../services/api';
import type { RoadmapDetail, RoadmapTask } from '../types/api';
import { ErrorState, Loading, PageHeader, ProgressBar, Tag, Toast } from '../components/ui';

function taskLink(t: RoadmapTask): { to: string; label: string } | null {
  if (t.questionSlug) return { to: `/questions/${t.questionSlug}`, label: 'Practice question' };
  if (t.codingProblemSlug) return { to: `/coding/${t.codingProblemSlug}`, label: 'Open coding problem' };
  if (t.systemDesignSlug) return { to: `/system-design/${t.systemDesignSlug}`, label: 'Open design problem' };
  if (t.scenarioSlug) return { to: `/scenarios/${t.scenarioSlug}`, label: 'Open scenario' };
  return null;
}

export default function RoadmapDetailPage() {
  const { id = '' } = useParams();
  const queryClient = useQueryClient();
  const [filter, setFilter] = useState<'all' | 'upcoming' | 'completed'>('all');
  const [adapting, setAdapting] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['roadmap', id],
    queryFn: () => api<RoadmapDetail>(`/api/roadmaps/${id}`),
    enabled: !!id,
  });

  const grouped = useMemo(() => {
    if (!data) return [];
    const tasks = data.tasks.filter((t) => {
      if (filter === 'upcoming') return t.status !== 'COMPLETED' && t.status !== 'SKIPPED';
      if (filter === 'completed') return t.status === 'COMPLETED';
      return true;
    });
    const map = new Map<number, RoadmapTask[]>();
    tasks.forEach((t) => {
      if (!map.has(t.dayNumber)) map.set(t.dayNumber, []);
      map.get(t.dayNumber)!.push(t);
    });
    return Array.from(map.entries()).sort((a, b) => a[0] - b[0]);
  }, [data, filter]);

  if (isLoading) return <Loading label="Loading roadmap…" />;
  if (error || !data) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['roadmap', id] });
    queryClient.invalidateQueries({ queryKey: ['roadmaps'] });
  };

  const setStatus = async (task: RoadmapTask, status: string) => {
    try {
      await api(`/api/roadmaps/tasks/${task.id}`, { method: 'PATCH', body: { status } });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  const adapt = async () => {
    setAdapting(true);
    try {
      await api(`/api/roadmaps/${id}/adapt`, { method: 'POST' });
      setToast({ message: 'Roadmap adapted to your current progress.', tone: 'success' });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    } finally {
      setAdapting(false);
    }
  };

  const s = data.summary;

  return (
    <div>
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}
      <Link to="/roadmaps" className="mb-4 inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
        <ArrowLeft className="h-3.5 w-3.5" /> Study Roadmaps
      </Link>

      <div className="card mb-5 p-5 sm:p-6">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <p className="text-[11px] font-bold uppercase tracking-wide text-indigo-500">{s.goalType.replace(/_/g, ' ')}</p>
            <h1 className="mt-0.5 text-2xl font-bold tracking-tight">{s.name}</h1>
            <div className="mt-2 flex flex-wrap gap-3 text-xs text-slate-500 dark:text-slate-400">
              <span>{s.startDate} → {s.targetDate}</span>
              <span>{s.durationDays} days</span>
              <span>{s.dailyMinutes} min/day</span>
              <span>Day {s.currentDayNumber}</span>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button onClick={adapt} disabled={adapting} className="btn-secondary text-xs"><RefreshCw className={`h-3.5 w-3.5 ${adapting ? 'animate-spin' : ''}`} /> {adapting ? 'Adapting…' : 'Adapt to progress'}</button>
          </div>
        </div>
        <div className="mt-5">
          <div className="mb-1.5 flex justify-between text-xs text-slate-500"><span>{s.completedTasks} of {s.totalTasks} tasks complete</span><span className="font-bold text-indigo-500">{s.progressPercent}%</span></div>
          <ProgressBar value={s.progressPercent} className="h-2.5" />
        </div>
      </div>

      <div className="mb-4 flex flex-wrap items-center gap-2">
        {([
          ['all', `All (${data.tasks.length})`],
          ['upcoming', 'Upcoming'],
          ['completed', 'Completed'],
        ] as const).map(([key, label]) => (
          <button key={key} onClick={() => setFilter(key)} className={`rounded-xl px-3.5 py-2 text-xs font-semibold transition ${filter === key ? 'bg-indigo-600 text-white' : 'border border-slate-200 text-slate-500 hover:border-indigo-300 dark:border-white/10 dark:text-slate-300'}`}>
            {label}
          </button>
        ))}
      </div>

      <div className="space-y-4">
        {grouped.map(([day, tasks]) => (
          <div key={day} className="card p-5">
            <div className="mb-3 flex items-center gap-3">
              <span className={`flex h-9 w-9 items-center justify-center rounded-xl text-xs font-bold ${day === s.currentDayNumber ? 'bg-indigo-600 text-white' : 'bg-slate-100 text-slate-500 dark:bg-white/[0.06] dark:text-slate-300'}`}>{day}</span>
              <div>
                <h2 className="text-sm font-bold">Day {day} {day === s.currentDayNumber && <span className="ml-1 text-[10px] font-semibold uppercase text-indigo-500">Today</span>}</h2>
                <p className="text-[11px] text-slate-400">{tasks[0]?.scheduledDate}</p>
              </div>
              <span className="ml-auto flex items-center gap-1 text-[11px] text-slate-400"><Clock className="h-3 w-3" /> {tasks.reduce((sum, t) => sum + t.estimatedMinutes, 0)} min</span>
            </div>
            <div className="space-y-2">
              {tasks.map((t) => {
                const link = taskLink(t);
                const done = t.status === 'COMPLETED';
                const skipped = t.status === 'SKIPPED';
                return (
                  <div key={t.id} className={`flex flex-col gap-3 rounded-xl border p-3.5 transition sm:flex-row sm:items-center ${done ? 'border-emerald-200 bg-emerald-50/50 dark:border-emerald-500/20 dark:bg-emerald-500/[0.04]' : 'border-slate-200 dark:border-white/[0.06]'}`}>
                    <button
                      onClick={() => setStatus(t, done ? 'PENDING' : 'COMPLETED')}
                      className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-full transition ${done ? 'bg-emerald-500 text-white' : 'border-2 border-slate-300 text-transparent hover:border-emerald-400 hover:text-emerald-400 dark:border-white/20'}`}
                      aria-label={done ? 'Mark pending' : 'Mark completed'}
                    >
                      <CheckCircle2 className="h-4 w-4" />
                    </button>
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={`text-sm font-semibold ${done ? 'line-through opacity-60' : skipped ? 'opacity-50' : ''}`}>{t.title}</span>
                        <Tag>{t.taskType}</Tag>
                      </div>
                      {t.description && <p className="mt-0.5 text-xs leading-5 text-slate-500 dark:text-slate-400">{t.description}</p>}
                      <div className="mt-1 flex flex-wrap gap-2 text-[11px] text-slate-400">
                        <span>{t.estimatedMinutes} min</span>
                        {t.subjectTitle && <span>· {t.subjectTitle}</span>}
                        {t.topicTitle && <span>· {t.topicTitle}</span>}
                      </div>
                    </div>
                    <div className="flex shrink-0 flex-wrap items-center gap-2">
                      {link && <Link to={link.to} className="btn-secondary px-3 py-1.5 text-[11px]">{link.label}</Link>}
                      {!done && <button onClick={() => setStatus(t, 'IN_PROGRESS')} className="rounded-lg p-2 text-slate-400 hover:bg-slate-100 hover:text-sky-500 dark:hover:bg-white/[0.06]" title="Mark in progress"><RotateCcw className="h-3.5 w-3.5" /></button>}
                      {!skipped && !done && <button onClick={() => setStatus(t, 'SKIPPED')} className="rounded-lg px-2 py-1.5 text-[11px] font-semibold text-slate-400 hover:bg-slate-100 dark:hover:bg-white/[0.06]">Skip</button>}
                      {skipped && <button onClick={() => setStatus(t, 'PENDING')} className="rounded-lg px-2 py-1.5 text-[11px] font-semibold text-indigo-500">Restore</button>}
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        ))}
        {grouped.length === 0 && (
          <div className="card p-10 text-center text-sm text-slate-500">
            {filter === 'completed' ? 'No completed tasks yet. Check off tasks as you go.' : 'No tasks in this view.'}
          </div>
        )}
      </div>
    </div>
  );
}
