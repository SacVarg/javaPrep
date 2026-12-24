import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Activity, BarChart3, Clock, Flame, MessageSquare, Target, TrendingUp } from 'lucide-react';
import { api } from '../services/api';
import type { Analytics } from '../types/api';
import { ErrorState, Loading, PageHeader, ProgressBar, StatCard } from '../components/ui';

function ActivityChart({ points }: { points: Analytics['activity'] }) {
  const max = Math.max(1, ...points.map((p) => p.attempts + Math.round(p.minutes / 10)));
  const w = 720;
  const h = 180;
  const barW = Math.max(2, (w - 20) / Math.max(1, points.length) - 2);
  return (
    <div className="w-full overflow-x-auto">
      <svg viewBox={`0 0 ${w} ${h + 26}`} className="h-52 w-full min-w-[480px]" role="img" aria-label="Daily activity chart">
        {[0.25, 0.5, 0.75, 1].map((f) => (
          <line key={f} x1="0" x2={w} y1={h - h * f} y2={h - h * f} className="stroke-slate-200 dark:stroke-white/[0.07]" strokeDasharray="3 3" />
        ))}
        {points.map((p, i) => {
          const x = 10 + i * ((w - 20) / Math.max(1, points.length));
          const attemptsH = (p.attempts / max) * h;
          const minutesH = (Math.round(p.minutes / 10) / max) * h;
          return (
            <g key={p.date}>
              <rect x={x} y={h - attemptsH} width={barW} height={attemptsH} rx="2" className="fill-indigo-500/80" />
              <rect x={x} y={h - attemptsH - minutesH} width={barW} height={minutesH} rx="2" className="fill-violet-400/60" />
              {(points.length <= 14 || i % Math.ceil(points.length / 10) === 0) && (
                <text x={x + barW / 2} y={h + 16} textAnchor="middle" className="fill-slate-400 text-[9px]">
                  {p.date.slice(5)}
                </text>
              )}
            </g>
          );
        })}
      </svg>
      <div className="mt-1 flex items-center gap-4 text-[11px] text-slate-500">
        <span className="flex items-center gap-1.5"><span className="h-2.5 w-2.5 rounded bg-indigo-500" /> Attempts</span>
        <span className="flex items-center gap-1.5"><span className="h-2.5 w-2.5 rounded bg-violet-400/70" /> ~10 min blocks</span>
      </div>
    </div>
  );
}

export default function AnalyticsPage() {
  const [days, setDays] = useState(30);
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['analytics', days],
    queryFn: () => api<Analytics>('/api/analytics', { params: { days } }),
  });

  if (isLoading) return <Loading label="Loading analytics…" />;
  if (error || !data) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const maxDifficulty = Math.max(1, ...data.difficultyBreakdown.map((d) => d.total));

  return (
    <div>
      <PageHeader
        eyebrow="Overview"
        title="Progress Analytics"
        subtitle="Trends across practice, mastery, coding, mock interviews, revision and consistency."
        actions={
          <div className="flex gap-1 rounded-xl border border-slate-200 bg-white p-1 dark:border-white/10 dark:bg-white/[0.03]">
            {[7, 30, 90].map((d) => (
              <button key={d} onClick={() => setDays(d)} className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${days === d ? 'bg-indigo-600 text-white' : 'text-slate-500 hover:text-slate-800 dark:hover:text-white'}`}>
                {d}d
              </button>
            ))}
          </div>
        }
      />

      <div className="mb-5 grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard label="Current streak" value={`${data.streaks.current}d`} hint={`Longest ${data.streaks.longest}d · ${data.streaks.activeDays} active days`} icon={<Flame className="h-5 w-5" />} accent="rose" />
        <StatCard label="Practice time" value={`${data.activity.reduce((s, a) => s + a.minutes, 0)}m`} hint={`in the last ${data.days} days`} icon={<Clock className="h-5 w-5" />} accent="sky" />
        <StatCard label="Questions tracked" value={data.revision.tracked} hint={`${data.revision.mastered} mastered · ${data.revision.needsRevision} to revisit`} icon={<Target className="h-5 w-5" />} accent="emerald" />
        <StatCard label="Mock interviews" value={data.mock.completedCount} hint={data.mock.averageScore != null ? `Avg ${data.mock.averageScore.toFixed(1)}/100` : 'No completed mocks'} icon={<MessageSquare className="h-5 w-5" />} accent="violet" />
      </div>

      <div className="grid gap-5 lg:grid-cols-3">
        <div className="card p-5 lg:col-span-2">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-bold"><Activity className="h-4 w-4 text-indigo-500" /> Daily practice</h2>
          {!data.hasActivity ? (
            <p className="py-10 text-center text-sm text-slate-500">No activity recorded in this period yet. Practice a question to see trends.</p>
          ) : (
            <ActivityChart points={data.activity} />
          )}
        </div>

        <div className="card p-5">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-bold"><Clock className="h-4 w-4 text-indigo-500" /> Revision health</h2>
          <div className="space-y-3">
            {[
              ['Due now', data.revision.dueNow, 'text-amber-500'],
              ['Overdue', data.revision.overdue, 'text-rose-500'],
              ['Learning', data.revision.learning, 'text-sky-500'],
              ['Needs revision', data.revision.needsRevision, 'text-orange-500'],
              ['Mastered', data.revision.mastered, 'text-emerald-500'],
            ].map(([label, value, color]) => (
              <div key={label as string} className="flex items-center justify-between rounded-xl bg-slate-50 px-3.5 py-2.5 text-xs dark:bg-white/[0.03]">
                <span className="text-slate-500 dark:text-slate-400">{label}</span>
                <span className={`font-bold ${color}`}>{value}</span>
              </div>
            ))}
          </div>
          <div className="mt-4 border-t border-slate-100 pt-4 dark:border-white/[0.06]">
            <div className="mb-1.5 flex justify-between text-xs"><span className="text-slate-500">Retention (30d)</span><span className="font-bold">{data.revision.retentionRate != null ? `${data.revision.retentionRate.toFixed(0)}%` : '—'}</span></div>
            <ProgressBar value={data.revision.retentionRate ?? 0} />
            <p className="mt-2 text-[11px] text-slate-400">{data.revision.reviewedLast30Days} reviews completed in 30 days.</p>
          </div>
        </div>

        <div className="card p-5 lg:col-span-2">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-bold"><TrendingUp className="h-4 w-4 text-indigo-500" /> Subject mastery</h2>
          <div className="space-y-3.5">
            {data.subjects.filter((s) => s.attempted > 0 || s.totalQuestions > 0).map((s) => (
              <div key={s.slug}>
                <div className="mb-1 flex flex-wrap justify-between gap-2 text-xs">
                  <span className="font-medium">{s.title}</span>
                  <span className="text-slate-400">{s.mastered}/{s.totalQuestions} mastered · {s.masteryPercent}%{s.accuracy != null ? ` · ${s.accuracy.toFixed(0)}% accuracy` : ''}</span>
                </div>
                <ProgressBar value={s.masteryPercent} />
              </div>
            ))}
          </div>
        </div>

        <div className="card p-5">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-bold"><BarChart3 className="h-4 w-4 text-indigo-500" /> Difficulty mix</h2>
          <div className="space-y-3">
            {data.difficultyBreakdown.map((d) => (
              <div key={d.difficulty}>
                <div className="mb-1 flex justify-between text-xs">
                  <span className="font-medium">{d.difficulty}</span>
                  <span className="text-slate-400">{d.mastered}/{d.total}</span>
                </div>
                <div className="h-2 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-white/10">
                  <div className="flex h-full">
                    <div className="h-full bg-indigo-500" style={{ width: `${(d.mastered / maxDifficulty) * 100}%` }} />
                    <div className="h-full bg-indigo-300/60" style={{ width: `${((d.attempted - d.mastered) / maxDifficulty) * 100}%` }} />
                  </div>
                </div>
              </div>
            ))}
          </div>
          <div className="mt-4 border-t border-slate-100 pt-4 dark:border-white/[0.06]">
            <h3 className="mb-2 text-xs font-bold">Coding</h3>
            <div className="grid grid-cols-2 gap-2 text-xs">
              <div className="rounded-xl bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-slate-400">Attempted</p><p className="mt-0.5 text-lg font-bold">{data.coding.attempted}/{data.coding.total}</p></div>
              <div className="rounded-xl bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-slate-400">Solved</p><p className="mt-0.5 text-lg font-bold text-emerald-500">{data.coding.solved}</p></div>
            </div>
            {data.coding.successRate != null && <p className="mt-2 text-[11px] text-slate-400">Success rate: {data.coding.successRate.toFixed(0)}%</p>}
          </div>
          <div className="mt-4 border-t border-slate-100 pt-4 dark:border-white/[0.06]">
            <h3 className="mb-2 flex items-center gap-1.5 text-xs font-bold"><MessageSquare className="h-3.5 w-3.5" /> Mock trend</h3>
            {data.mock.trend.length === 0 ? (
              <p className="text-[11px] text-slate-400">Complete a mock interview to see your score trend.</p>
            ) : (
              <ul className="space-y-1.5">
                {data.mock.trend.slice(-6).map((t, i) => (
                  <li key={i} className="flex items-center justify-between text-[11px]">
                    <span className="text-slate-500">{new Date(t.date).toLocaleDateString()} · {t.mode.replace(/_/g, ' ')}</span>
                    <span className="font-bold">{t.score.toFixed(1)}</span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
