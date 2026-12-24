import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import {
  Activity, ArrowRight, BookOpen, Briefcase, CheckCircle2, Code2, Flame, Layers, ListChecks, MessageSquare,
  Target, TrendingUp,
} from 'lucide-react';
import { api } from '../services/api';
import type { Dashboard } from '../types/api';
import { EmptyState, ErrorState, Loading, PageHeader, ProgressBar, StatCard } from '../components/ui';

function ReadinessRing({ score }: { score: number }) {
  const radius = 54;
  const circumference = 2 * Math.PI * radius;
  const offset = circumference - (Math.min(100, Math.max(0, score)) / 100) * circumference;
  return (
    <div className="relative flex h-36 w-36 items-center justify-center">
      <svg className="h-36 w-36 -rotate-90" viewBox="0 0 128 128">
        <circle cx="64" cy="64" r={radius} fill="none" stroke="currentColor" strokeWidth="9" className="text-slate-200 dark:text-white/10" />
        <circle
          cx="64" cy="64" r={radius} fill="none" stroke="url(#ring)" strokeWidth="9" strokeLinecap="round"
          strokeDasharray={circumference} strokeDashoffset={offset}
        />
        <defs>
          <linearGradient id="ring" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#6366f1" />
            <stop offset="100%" stopColor="#a855f7" />
          </linearGradient>
        </defs>
      </svg>
      <div className="absolute text-center">
        <p className="text-3xl font-bold tabular-nums">{Math.round(score)}</p>
        <p className="text-[11px] font-medium uppercase tracking-wide text-slate-500">/ 100</p>
      </div>
    </div>
  );
}

export default function DashboardPage() {
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['dashboard'],
    queryFn: () => api<Dashboard>('/api/dashboard'),
  });

  if (isLoading) return <Loading label="Loading your dashboard…" />;
  if (error || !data) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const goalPercent = Math.min(100, Math.round((data.minutesPracticedToday / Math.max(1, data.dailyGoalMinutes)) * 100));

  return (
    <div>
      <PageHeader
        eyebrow="Overview"
        title="Your interview readiness"
        subtitle="A live view of mastery, coding coverage, mock interview performance and revision health."
        actions={
          <>
            <Link to="/questions" className="btn-secondary"><BookOpen className="h-4 w-4" /> Practice questions</Link>
            <Link to="/mock-interviews" className="btn-primary"><MessageSquare className="h-4 w-4" /> Start mock interview</Link>
          </>
        }
      />

      <div className="grid gap-5 lg:grid-cols-3">
        <div className="card flex items-center gap-6 p-6 lg:col-span-1">
          <ReadinessRing score={data.readinessScore} />
          <div className="min-w-0">
            <p className="text-sm font-semibold">Readiness score</p>
            <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">
              Weighted blend of question mastery, coding coverage, mock performance and revision health.
            </p>
            <div className="mt-4 space-y-2.5 text-xs">
              {[
                ['Question mastery', data.readinessBreakdown.questionMastery],
                ['Coding coverage', data.readinessBreakdown.codingCoverage],
                ['Mock performance', data.readinessBreakdown.mockPerformance],
                ['Revision health', data.readinessBreakdown.revisionHealth],
              ].map(([label, value]) => (
                <div key={label as string}>
                  <div className="mb-1 flex justify-between text-slate-500 dark:text-slate-400">
                    <span>{label}</span>
                    <span className="tabular-nums">{Math.round(Number(value))}%</span>
                  </div>
                  <ProgressBar value={Number(value)} />
                </div>
              ))}
            </div>
          </div>
        </div>

        <div className="grid grid-cols-2 gap-4 lg:col-span-2 lg:grid-cols-3">
          <StatCard label="Questions mastered" value={data.masteredQuestions} hint={`${data.attemptedQuestions} of ${data.totalQuestions} attempted`} icon={<CheckCircle2 className="h-5 w-5" />} accent="emerald" />
          <StatCard label="Needs revision" value={data.needsRevisionQuestions} hint={`${data.dueRevisionCount} due now`} icon={<ListChecks className="h-5 w-5" />} accent="amber" />
          <StatCard label="Coding solved" value={data.codingSolved} hint={`${data.codingAttempted} of ${data.codingTotal} attempted`} icon={<Code2 className="h-5 w-5" />} accent="sky" />
          <StatCard label="Mock interviews" value={data.mockInterviewCount} hint={data.mockInterviewAverageScore != null ? `Avg score ${data.mockInterviewAverageScore.toFixed(1)}` : 'No completed mocks yet'} icon={<MessageSquare className="h-5 w-5" />} accent="violet" />
          <StatCard label="System design" value={`${data.designCompleted}/${data.designTotal}`} hint={`${data.topicsMastered} of ${data.topicsTotal} topics mastered`} icon={<Layers className="h-5 w-5" />} accent="indigo" />
          <StatCard label="Streak" value={`${data.currentStreakDays}d`} hint={`${data.minutesPracticedToday}/${data.dailyGoalMinutes} min today`} icon={<Flame className="h-5 w-5" />} accent="rose" />
        </div>
      </div>

      <div className="mt-5 grid gap-5 lg:grid-cols-3">
        <div className="card p-5">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="flex items-center gap-2 text-sm font-semibold"><Target className="h-4 w-4 text-indigo-500" /> Daily goal</h2>
            <span className="text-xs font-semibold text-indigo-500">{goalPercent}%</span>
          </div>
          <div className="mb-4 flex items-end gap-2">
            <span className="text-4xl font-bold tabular-nums">{data.minutesPracticedToday}</span>
            <span className="pb-1.5 text-sm text-slate-500">/ {data.dailyGoalMinutes} min</span>
          </div>
          <ProgressBar value={goalPercent} className="h-2.5" />
          <p className="mt-3 text-xs text-slate-500 dark:text-slate-400">
            {goalPercent >= 100 ? 'Daily goal complete. Consistency compounds.' : 'Practice a few questions or one coding problem to hit today’s goal.'}
          </p>
          <Link to="/profile" className="mt-4 inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 hover:text-indigo-500 dark:text-indigo-400">
            Adjust goals <ArrowRight className="h-3.5 w-3.5" />
          </Link>
        </div>

        <div className="card p-5">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="flex items-center gap-2 text-sm font-semibold"><TrendingUp className="h-4 w-4 text-rose-500" /> Focus areas</h2>
            <Link to="/analytics" className="text-xs font-semibold text-indigo-500">Analytics</Link>
          </div>
          {data.weakestTopics.length === 0 ? (
            <p className="text-sm text-slate-500 dark:text-slate-400">Practice questions to surface weak topics.</p>
          ) : (
            <ul className="space-y-3">
              {data.weakestTopics.slice(0, 4).map((t) => (
                <li key={`${t.subjectId}-${t.topicId}`}>
                  <Link to={`/questions?subject=${t.subjectSlug}&topicId=${t.topicId}`} className="group block">
                    <div className="mb-1 flex items-center justify-between gap-2 text-xs">
                      <span className="truncate font-medium group-hover:text-indigo-500">{t.topicTitle}</span>
                      <span className="shrink-0 text-slate-400">{t.masteryPercent}%</span>
                    </div>
                    <div className="mb-1 flex items-center justify-between text-[11px] text-slate-400">
                      <span className="truncate">{t.subjectTitle}</span>
                      <span>{t.reason}</span>
                    </div>
                    <ProgressBar value={t.masteryPercent} />
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="card p-5">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="flex items-center gap-2 text-sm font-semibold"><ListChecks className="h-4 w-4 text-amber-500" /> Upcoming revisions</h2>
            <Link to="/revision" className="text-xs font-semibold text-indigo-500">Open queue</Link>
          </div>
          {data.upcomingRevisions.length === 0 ? (
            <p className="text-sm text-slate-500 dark:text-slate-400">Nothing scheduled yet. Rate a question attempt to anchor it in memory.</p>
          ) : (
            <ul className="divide-y divide-slate-100 dark:divide-white/[0.05]">
              {data.upcomingRevisions.slice(0, 5).map((r) => (
                <li key={r.questionId}>
                  <Link to={`/questions/${r.slug}`} className="flex items-center justify-between gap-3 py-2.5 text-sm hover:text-indigo-500">
                    <span className="line-clamp-2 text-xs font-medium">{r.title}</span>
                    <span className={`badge shrink-0 ${r.overdue ? 'bg-rose-500/10 text-rose-500' : 'bg-amber-500/10 text-amber-600'}`}>
                      {r.overdue ? 'Overdue' : new Date(r.dueAt).toLocaleDateString()}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <div className="mt-5 grid gap-5 lg:grid-cols-3">
        <div className="card p-5 lg:col-span-2">
          <div className="mb-4 flex items-center justify-between">
            <h2 className="flex items-center gap-2 text-sm font-semibold"><Briefcase className="h-4 w-4 text-indigo-500" /> Recommended next topics</h2>
            <Link to="/roadmaps" className="text-xs font-semibold text-indigo-500">Roadmaps</Link>
          </div>
          {data.recommendedTopics.length === 0 ? (
            <EmptyState
              icon={<BookOpen className="h-6 w-6" />}
              title="Start with a subject"
              description="Complete a few questions to unlock tailored recommendations."
              action={<Link to="/subjects" className="btn-primary mt-2">Browse curriculum</Link>}
            />
          ) : (
            <div className="grid gap-3 sm:grid-cols-2">
              {data.recommendedTopics.slice(0, 6).map((t) => (
                <Link
                  key={`${t.subjectId}-${t.topicId}`}
                  to={`/questions?subject=${t.subjectSlug}&topicId=${t.topicId}`}
                  className="card card-hover flex items-center justify-between gap-3 p-3.5"
                >
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold">{t.topicTitle}</p>
                    <p className="mt-0.5 truncate text-xs text-slate-500">{t.subjectTitle} · {t.reason}</p>
                  </div>
                  <ArrowRight className="h-4 w-4 shrink-0 text-slate-400" />
                </Link>
              ))}
            </div>
          )}
        </div>

        <div className="card p-5">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-semibold"><Activity className="h-4 w-4 text-emerald-500" /> Recent activity</h2>
          {data.recentActivity.length === 0 ? (
            <p className="text-sm text-slate-500 dark:text-slate-400">Your attempts, reviews and mock interviews will appear here.</p>
          ) : (
            <ul className="space-y-4">
              {data.recentActivity.slice(0, 6).map((a, i) => (
                <li key={i} className="flex gap-3">
                  <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-indigo-500/60" />
                  <div className="min-w-0">
                    <p className="text-xs font-semibold">{a.title}</p>
                    {a.detail && <p className="mt-0.5 line-clamp-2 text-[11px] text-slate-500 dark:text-slate-400">{a.detail}</p>}
                    <p className="mt-0.5 text-[10px] text-slate-400">{new Date(a.timestamp).toLocaleString()}</p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>
    </div>
  );
}
