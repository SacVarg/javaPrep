import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, ArrowRight, BookOpen, Code2, Flame, Layers, ListChecks } from 'lucide-react';
import { api } from '../services/api';
import type { SubjectDetail } from '../types/api';
import { ErrorState, Loading, PageHeader, ProgressBar, Tag } from '../components/ui';
import { SUBJECT_ICONS } from '../components/nav';

export default function SubjectDetailPage() {
  const { slug = '' } = useParams();
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['subject', slug],
    queryFn: () => api<SubjectDetail>(`/api/subjects/${slug}`),
    enabled: !!slug,
  });

  if (isLoading) return <Loading label="Loading subject…" />;
  if (error || !data) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const s = data.subject;
  const Icon = SUBJECT_ICONS[s.icon] ?? BookOpen;
  const mastery = s.questionCount ? Math.round((s.masteredCount / s.questionCount) * 100) : 0;

  return (
    <div>
      <Link to="/subjects" className="mb-4 inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
        <ArrowLeft className="h-3.5 w-3.5" /> All subjects
      </Link>

      <div className="card relative mb-6 overflow-hidden p-6 sm:p-8">
        <div className="absolute -right-16 -top-16 h-56 w-56 rounded-full opacity-20 blur-3xl" style={{ background: s.color }} />
        <div className="relative flex flex-col gap-6 lg:flex-row lg:items-center lg:justify-between">
          <div className="flex items-start gap-4">
            <span
              className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl text-white shadow-lg"
              style={{ background: `linear-gradient(135deg, ${s.color}, ${s.color}bb)` }}
            >
              <Icon className="h-7 w-7" />
            </span>
            <div>
              <p className="text-xs font-bold uppercase tracking-[0.16em]" style={{ color: s.color }}>{s.category}</p>
              <h1 className="mt-1 text-2xl font-bold tracking-tight sm:text-3xl">{s.title}</h1>
              <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-500 dark:text-slate-400">{s.description}</p>
              <div className="mt-3 flex flex-wrap gap-2 text-xs text-slate-500 dark:text-slate-400">
                <Tag><Layers className="h-3 w-3" /> {s.topicCount} topics</Tag>
                <Tag><BookOpen className="h-3 w-3" /> {s.questionCount} questions</Tag>
                <Tag><ListChecks className="h-3 w-3" /> {s.attemptedCount} attempted</Tag>
                {!!s.frequentlyAskedCount && <Tag><Flame className="h-3 w-3" /> {s.frequentlyAskedCount} frequently asked</Tag>}
              </div>
              {s.difficultyCounts && (
                <div className="mt-2 flex flex-wrap gap-1.5 text-[11px]">
                  {[['Basic', 'EASY'], ['Intermediate', 'MEDIUM'], ['Advanced', 'HARD'], ['Expert', 'EXPERT']].map(([label, key]) => (
                    <Link key={key} to={`/questions?subject=${s.slug}&difficulty=${key}`} className="rounded-lg border border-slate-200 px-2 py-1 text-slate-500 hover:border-indigo-300 hover:text-indigo-600 dark:border-white/10 dark:text-slate-400">
                      {label}: <strong>{s.difficultyCounts?.[key] ?? 0}</strong>
                    </Link>
                  ))}
                </div>
              )}
            </div>
          </div>
          <div className="w-full max-w-xs shrink-0 rounded-2xl border border-slate-200 bg-slate-50 p-4 dark:border-white/[0.06] dark:bg-white/[0.03]">
            <div className="flex items-end justify-between">
              <span className="text-xs font-medium text-slate-500">Subject mastery</span>
              <span className="text-2xl font-bold tabular-nums">{mastery}%</span>
            </div>
            <ProgressBar value={mastery} className="mt-3 h-2.5" />
            <p className="mt-2 text-[11px] text-slate-500 dark:text-slate-400">{s.masteredCount} mastered · {Math.max(0, s.attemptedCount - s.masteredCount)} in progress</p>
          </div>
        </div>
      </div>

      <PageHeader
        title="Topics"
        subtitle="Work through each topic or drill into a specific subtopic."
        actions={
          <>
            <Link to={`/questions?subject=${s.slug}`} className="btn-secondary"><BookOpen className="h-4 w-4" /> All questions</Link>
            <Link to={`/coding`} className="btn-secondary"><Code2 className="h-4 w-4" /> Coding practice</Link>
          </>
        }
      />

      <div className="space-y-4">
        {data.topics.map((topic, idx) => {
          const pct = topic.questionCount ? Math.round((topic.masteredCount / topic.questionCount) * 100) : 0;
          return (
            <div key={topic.id} className="card p-5">
              <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="text-xs font-bold text-slate-400">{String(idx + 1).padStart(2, '0')}</span>
                    <h3 className="text-base font-bold">{topic.title}</h3>
                    {topic.level && <Tag>{topic.level}</Tag>}
                    <Tag>{topic.questionCount} questions</Tag>
                    {!!topic.frequentlyAskedCount && <Tag className="text-rose-600"><Flame className="h-3 w-3" /> {topic.frequentlyAskedCount} frequent</Tag>}
                  </div>
                  {topic.description && <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">{topic.description}</p>}
                  {topic.difficultyCounts && (
                    <p className="mt-1 text-[11px] text-slate-400">
                      Basic {topic.difficultyCounts.EASY ?? 0} · Intermediate {topic.difficultyCounts.MEDIUM ?? 0} · Advanced {topic.difficultyCounts.HARD ?? 0} · Expert {topic.difficultyCounts.EXPERT ?? 0}
                    </p>
                  )}
                </div>
                <div className="flex shrink-0 items-center gap-4">
                  <div className="hidden w-36 sm:block">
                    <div className="mb-1 flex justify-between text-[11px] text-slate-400">
                      <span>{topic.masteredCount}/{topic.questionCount} mastered</span>
                      <span>{pct}%</span>
                    </div>
                    <ProgressBar value={pct} />
                  </div>
                  <Link to={`/questions?subject=${s.slug}&topicId=${topic.id}`} className="btn-secondary px-3 py-2 text-xs">
                    Practice <ArrowRight className="h-3.5 w-3.5" />
                  </Link>
                </div>
              </div>

              {topic.subtopics.length > 0 && (
                <div className="mt-4 flex flex-wrap gap-2 border-t border-slate-100 pt-4 dark:border-white/[0.05]">
                  {topic.subtopics.map((sub) => (
                    <Link
                      key={sub.id}
                      to={`/questions?subject=${s.slug}&topicId=${topic.id}&subtopicId=${sub.id}`}
                      className="rounded-lg border border-slate-200 bg-slate-50 px-2.5 py-1.5 text-xs font-medium text-slate-600 transition hover:border-indigo-300 hover:text-indigo-600 dark:border-white/[0.06] dark:bg-white/[0.03] dark:text-slate-300 dark:hover:border-indigo-500/40"
                    >
                      {sub.title}{typeof sub.questionCount === 'number' ? ` (${sub.questionCount})` : ''}
                    </Link>
                  ))}
                </div>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}
