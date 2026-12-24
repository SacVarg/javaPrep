import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, CalendarDays, Map as MapIcon, Plus, Target } from 'lucide-react';
import { api } from '../services/api';
import type { RoadmapDetail, RoadmapSummary } from '../types/api';
import { EmptyState, ErrorState, Loading, PageHeader, ProgressBar, Toast } from '../components/ui';

const PATH_TYPES = [
  { value: 'THIRTY_DAY', label: '30 days' },
  { value: 'FORTY_FIVE_DAY', label: '45 days' },
  { value: 'SIXTY_DAY', label: '60 days' },
  { value: 'NINETY_DAY', label: '90 days' },
  { value: 'CUSTOM', label: 'Custom dates' },
];

const GOALS = [
  { value: 'FULL_INTERVIEW', label: 'Full interview loop' },
  { value: 'JAVA', label: 'Core Java depth' },
  { value: 'SPRING_BOOT', label: 'Spring Boot' },
  { value: 'SENIOR_BACKEND', label: 'Senior backend' },
];

export default function RoadmapsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [showForm, setShowForm] = useState(false);
  const [name, setName] = useState('');
  const [pathType, setPathType] = useState('THIRTY_DAY');
  const [goalType, setGoalType] = useState('FULL_INTERVIEW');
  const [dailyMinutes, setDailyMinutes] = useState(45);
  const [startDate, setStartDate] = useState(new Date().toISOString().slice(0, 10));
  const [targetDate, setTargetDate] = useState('');
  const [creating, setCreating] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const { data: roadmaps, isLoading, error, refetch } = useQuery({
    queryKey: ['roadmaps'],
    queryFn: () => api<RoadmapSummary[]>('/api/roadmaps'),
  });

  const create = async (e: React.FormEvent) => {
    e.preventDefault();
    setCreating(true);
    setToast(null);
    try {
      const detail = await api<RoadmapDetail>('/api/roadmaps', {
        method: 'POST',
        body: {
          name: name.trim() || undefined,
          pathType,
          goalType,
          dailyMinutes,
          startDate: startDate || undefined,
          targetDate: pathType === 'CUSTOM' && targetDate ? targetDate : undefined,
        },
      });
      queryClient.invalidateQueries({ queryKey: ['roadmaps'] });
      setShowForm(false);
      navigate(`/roadmaps/${detail.summary.id}`);
    } catch (err) {
      setToast((err as Error).message);
    } finally {
      setCreating(false);
    }
  };

  return (
    <div>
      <PageHeader
        eyebrow="Study Plan"
        title="Study Roadmaps"
        subtitle="Generate a day-by-day plan balancing topics, questions, coding, system design and revision — then adapt it to your pace."
        actions={<button onClick={() => setShowForm((v) => !v)} className="btn-primary"><Plus className="h-4 w-4" /> New roadmap</button>}
      />

      {toast && <div className="mb-4"><Toast message={toast} tone="error" /></div>}

      {showForm && (
        <form onSubmit={create} className="card mb-6 grid gap-4 p-5 sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <label className="label" htmlFor="rm-name">Name (optional)</label>
            <input id="rm-name" value={name} onChange={(e) => setName(e.target.value)} className="input" placeholder="Auto-generated if empty" maxLength={200} />
          </div>
          <div>
            <label className="label" htmlFor="rm-path">Duration</label>
            <select id="rm-path" value={pathType} onChange={(e) => setPathType(e.target.value)} className="input">
              {PATH_TYPES.map((p) => <option key={p.value} value={p.value}>{p.label}</option>)}
            </select>
          </div>
          <div>
            <label className="label" htmlFor="rm-goal">Goal</label>
            <select id="rm-goal" value={goalType} onChange={(e) => setGoalType(e.target.value)} className="input">
              {GOALS.map((g) => <option key={g.value} value={g.value}>{g.label}</option>)}
            </select>
          </div>
          <div>
            <label className="label" htmlFor="rm-start">Start date</label>
            <input id="rm-start" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="input" />
          </div>
          {pathType === 'CUSTOM' && (
            <div>
              <label className="label" htmlFor="rm-target">Target date</label>
              <input id="rm-target" type="date" value={targetDate} onChange={(e) => setTargetDate(e.target.value)} className="input" required />
            </div>
          )}
          <div>
            <label className="label" htmlFor="rm-minutes">Daily minutes: {dailyMinutes}</label>
            <input id="rm-minutes" type="range" min={20} max={240} step={5} value={dailyMinutes} onChange={(e) => setDailyMinutes(Number(e.target.value))} className="mt-2 w-full accent-indigo-600" />
          </div>
          <div className="flex items-end gap-2 sm:col-span-2 lg:col-span-3">
            <button type="submit" disabled={creating} className="btn-primary">{creating ? 'Generating…' : 'Generate roadmap'}</button>
            <button type="button" onClick={() => setShowForm(false)} className="btn-secondary">Cancel</button>
          </div>
        </form>
      )}

      {isLoading ? (
        <Loading label="Loading roadmaps…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !roadmaps || roadmaps.length === 0 ? (
        <EmptyState
          icon={<MapIcon className="h-6 w-6" />}
          title="No study roadmaps yet"
          description="Generate a plan based on your available time and target role. Tasks link directly to questions, coding problems and design exercises."
          action={<button onClick={() => setShowForm(true)} className="btn-primary mt-2"><Plus className="h-4 w-4" /> Create your first roadmap</button>}
        />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {roadmaps.map((r) => (
            <Link key={r.id} to={`/roadmaps/${r.id}`} className="card card-hover flex flex-col p-5">
              <div className="mb-2 flex items-start justify-between gap-3">
                <div>
                  <p className="text-[11px] font-bold uppercase tracking-wide text-indigo-500">{r.goalType.replace(/_/g, ' ')}</p>
                  <h3 className="mt-0.5 text-base font-bold">{r.name}</h3>
                </div>
                <span className="badge bg-slate-100 text-slate-500 dark:bg-white/[0.05] dark:text-slate-400">{r.status}</span>
              </div>
              <div className="mt-2 flex flex-wrap gap-3 text-[11px] text-slate-500 dark:text-slate-400">
                <span className="flex items-center gap-1"><CalendarDays className="h-3.5 w-3.5" /> {r.durationDays} days</span>
                <span className="flex items-center gap-1"><Target className="h-3.5 w-3.5" /> {r.dailyMinutes} min/day</span>
                <span>Day {r.currentDayNumber} of {r.durationDays}</span>
              </div>
              <div className="mt-4">
                <div className="mb-1 flex justify-between text-[11px] text-slate-500"><span>{r.completedTasks}/{r.totalTasks} tasks complete</span><span className="font-semibold">{r.progressPercent}%</span></div>
                <ProgressBar value={r.progressPercent} />
              </div>
              <span className="mt-4 inline-flex items-center gap-1 text-xs font-semibold text-indigo-500">Open roadmap <ArrowRight className="h-3.5 w-3.5" /></span>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
