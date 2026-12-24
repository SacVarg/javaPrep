import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowRight, BookOpen, Flame, Layers } from 'lucide-react';
import { api } from '../services/api';
import type { SubjectSummary } from '../types/api';
import { ErrorState, Loading, PageHeader, ProgressBar } from '../components/ui';
import { SUBJECT_ICONS } from '../components/nav';

export function SubjectCard({ subject }: { subject: SubjectSummary }) {
  const Icon = SUBJECT_ICONS[subject.icon] ?? BookOpen;
  const mastery = subject.questionCount ? Math.round((subject.masteredCount / subject.questionCount) * 100) : 0;
  return (
    <Link to={`/subjects/${subject.slug}`} className="card card-hover group flex flex-col p-5">
      <div className="mb-3 flex items-start justify-between">
        <span
          className="flex h-11 w-11 items-center justify-center rounded-2xl text-white shadow-lg"
          style={{ background: `linear-gradient(135deg, ${subject.color}, ${subject.color}bb)`, boxShadow: `0 8px 24px -8px ${subject.color}80` }}
        >
          <Icon className="h-5 w-5" />
        </span>
        <span className="badge bg-slate-100 text-slate-500 dark:bg-white/[0.05] dark:text-slate-400">{subject.category}</span>
      </div>
      <h3 className="text-base font-bold tracking-tight group-hover:text-indigo-600 dark:group-hover:text-indigo-300">{subject.title}</h3>
      <p className="mt-1.5 line-clamp-2 flex-1 text-xs leading-5 text-slate-500 dark:text-slate-400">{subject.description}</p>
      <div className="mt-4 flex items-center gap-3 text-[11px] font-medium text-slate-500 dark:text-slate-400">
        <span className="flex items-center gap-1"><Layers className="h-3.5 w-3.5" /> {subject.topicCount} topics</span>
        <span className="flex items-center gap-1"><BookOpen className="h-3.5 w-3.5" /> {subject.questionCount} questions</span>
        {!!subject.frequentlyAskedCount && <span className="flex items-center gap-1 text-rose-500"><Flame className="h-3.5 w-3.5" /> {subject.frequentlyAskedCount}</span>}
      </div>
      {subject.difficultyCounts && (
        <p className="mt-2 text-[11px] text-slate-400">
          Basic {subject.difficultyCounts.EASY ?? 0} · Intermediate {subject.difficultyCounts.MEDIUM ?? 0} · Advanced {subject.difficultyCounts.HARD ?? 0} · Expert {subject.difficultyCounts.EXPERT ?? 0}
        </p>
      )}
      <div className="mt-3">
        <div className="mb-1 flex justify-between text-[11px] text-slate-400">
          <span>{subject.masteredCount} mastered</span>
          <span>{mastery}%</span>
        </div>
        <ProgressBar value={mastery} />
      </div>
      <span className="mt-4 inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 opacity-0 transition group-hover:opacity-100 dark:text-indigo-400">
        Open subject <ArrowRight className="h-3.5 w-3.5" />
      </span>
    </Link>
  );
}

export default function SubjectsPage() {
  const { data: subjects, isLoading, error, refetch } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  if (isLoading) return <Loading label="Loading curriculum…" />;
  if (error || !subjects) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const grouped = subjects.reduce<Record<string, SubjectSummary[]>>((acc, s) => {
    (acc[s.category] ||= []).push(s);
    return acc;
  }, {});

  const totalQuestions = subjects.reduce((sum, s) => sum + s.questionCount, 0);
  const totalMastered = subjects.reduce((sum, s) => sum + s.masteredCount, 0);

  return (
    <div>
      <PageHeader
        eyebrow="Curriculum"
        title="All subjects"
        subtitle={`${subjects.length} subjects · ${totalQuestions} interview questions · ${totalMastered} mastered. Follow the curriculum in order or jump into weak areas.`}
      />
      <div className="space-y-8">
        {Object.entries(grouped).map(([category, list]) => (
          <section key={category}>
            <div className="mb-3 flex items-center gap-3">
              <h2 className="text-sm font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400">{category}</h2>
              <span className="h-px flex-1 bg-slate-200 dark:bg-white/[0.06]" />
              <span className="text-xs text-slate-400">{list.length} subjects</span>
            </div>
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
              {list.map((s) => (
                <SubjectCard key={s.id} subject={s} />
              ))}
            </div>
          </section>
        ))}
      </div>
    </div>
  );
}
