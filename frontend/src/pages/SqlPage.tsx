import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft, Bookmark, CheckCircle2, Database, Eye, EyeOff, Lightbulb, Save,
} from 'lucide-react';
import { api } from '../services/api';
import type { SqlExerciseDetail, SqlExerciseSummary } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, RichText, StatusBadge, Tag, Toast } from '../components/ui';

export default function SqlPage() {
  const { slug } = useParams();
  const queryClient = useQueryClient();
  const [showSolution, setShowSolution] = useState(false);
  const [showHint, setShowHint] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data: list, isLoading, error, refetch } = useQuery({
    queryKey: ['sql-exercises'],
    queryFn: () => api<SqlExerciseSummary[]>('/api/sql-exercises'),
  });

  const { data: detail, isLoading: detailLoading, error: detailError, refetch: refetchDetail } = useQuery({
    queryKey: ['sql-exercise', slug],
    queryFn: () => api<SqlExerciseDetail>(`/api/sql-exercises/${slug}`),
    enabled: !!slug,
  });

  useEffect(() => {
    if (detail) {
      setShowSolution(false);
      setShowHint(false);
    }
  }, [detail?.id]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading SQL exercises…" />;
  if (error || !list) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['sql-exercises'] });
    queryClient.invalidateQueries({ queryKey: ['sql-exercise', slug] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const markProgress = async (ex: { id: number }, status: string) => {
    try {
      await api('/api/progress', { method: 'PUT', body: { entityType: 'SQL_EXERCISE', entityId: ex.id, status } });
      setToast({ message: `Marked as ${status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  if (!slug) {
    return (
      <div>
        <PageHeader eyebrow="Practice" title="SQL Exercises" />
        <div className="mb-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
          <div className="card p-4"><p className="text-xs text-slate-500">Exercises</p><p className="mt-1 text-2xl font-bold">{list.length}</p></div>
          <div className="card p-4"><p className="text-xs text-slate-500">Mastered</p><p className="mt-1 text-2xl font-bold text-emerald-500">{list.filter((e) => e.status === 'MASTERED').length}</p></div>
          <div className="card p-4"><p className="text-xs text-slate-500">Learning</p><p className="mt-1 text-2xl font-bold text-sky-500">{list.filter((e) => e.status === 'LEARNING').length}</p></div>
          <div className="card p-4"><p className="text-xs text-slate-500">Hard</p><p className="mt-1 text-2xl font-bold text-rose-500">{list.filter((e) => e.difficulty === 'HARD' || e.difficulty === 'EXPERT').length}</p></div>
        </div>
        {list.length === 0 ? (
          <EmptyState icon={<Database className="h-6 w-6" />} title="No SQL exercises yet" />
        ) : (
          <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
            {list.map((ex) => (
              <Link key={ex.id} to={`/sql/${ex.slug}`} className="card card-hover flex flex-col p-4">
                <div className="mb-2 flex items-center gap-2">
                  <DifficultyBadge value={ex.difficulty} />
                  <StatusBadge value={ex.status} />
                  {ex.bookmarked && <Bookmark className="ml-auto h-4 w-4 text-amber-500" fill="currentColor" aria-label="Bookmarked" />}
                </div>
                <h3 className="text-sm font-bold">{ex.title}</h3>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">{ex.topic}</p>
                <span className="mt-3 text-xs font-semibold text-indigo-500">Open exercise →</span>
              </Link>
            ))}
          </div>
        )}
      </div>
    );
  }

  if (detailLoading) return <Loading label="Loading exercise…" />;
  if (detailError || !detail) return <ErrorState message={(detailError as Error)?.message} onRetry={() => refetchDetail()} />;

  const toggleBookmark = async () => {
    try {
      await api(detail.bookmarked ? `/api/bookmarks/SQL_EXERCISE/${detail.id}` : '/api/bookmarks', {
        method: detail.bookmarked ? 'DELETE' : 'POST',
        body: detail.bookmarked ? undefined : { entityType: 'SQL_EXERCISE', entityId: detail.id },
      });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  return (
    <div>
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Link to="/sql" className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> SQL Exercises
        </Link>
        <button onClick={toggleBookmark} className={`btn-secondary px-3 py-2 text-xs ${detail.bookmarked ? 'text-amber-500' : ''}`}>
          <Bookmark className="h-3.5 w-3.5" fill={detail.bookmarked ? 'currentColor' : 'none'} /> {detail.bookmarked ? 'Bookmarked' : 'Bookmark'}
        </button>
      </div>

      <div className="mb-4 flex flex-wrap items-center gap-2">
        <h1 className="mr-2 text-2xl font-bold tracking-tight">{detail.title}</h1>
        <DifficultyBadge value={detail.difficulty} />
        <Tag>{detail.topic}</Tag>
        <StatusBadge value={detail.progress.status} />
      </div>

      <div className="mx-auto max-w-5xl space-y-4">
        <div className="card p-5">
          <h2 className="mb-2 text-sm font-bold">Task</h2>
          <RichText text={detail.description} />
        </div>

        <div className="card p-5">
          <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><Database className="h-4 w-4 text-indigo-500" /> Schema</h2>
          <pre className="scrollbar-thin overflow-x-auto rounded-xl bg-slate-950 p-4 text-xs leading-6 text-slate-100">
            <code>{detail.schemaSql}</code>
          </pre>
        </div>

        {detail.sampleDataSql && (
          <div className="card p-5">
            <h2 className="mb-3 text-sm font-bold">Sample data</h2>
            <pre className="scrollbar-thin max-h-72 overflow-auto rounded-xl bg-slate-950 p-4 text-xs leading-6 text-slate-100">
              <code>{detail.sampleDataSql}</code>
            </pre>
          </div>
        )}

        <div className="card p-5">
          <h2 className="mb-3 text-sm font-bold">Expected result</h2>
          <pre className="scrollbar-thin overflow-x-auto rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs leading-6 dark:border-white/[0.06] dark:bg-white/[0.03]">
            <code>{detail.expectedResult}</code>
          </pre>
        </div>

        <div className="card p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-bold"><Lightbulb className="h-4 w-4 text-amber-500" /> Need a hint?</h2>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Try writing the query before opening the answer.</p>
            </div>
            <button onClick={() => setShowHint((v) => !v)} aria-expanded={showHint} className="btn-secondary px-3 py-2 text-xs">
              {showHint ? 'Hide hint' : 'Show hint'}
            </button>
          </div>
          {showHint && detail.hint && (
            <div className="mt-3 rounded-xl bg-amber-500/10 p-3.5 text-xs leading-6 text-amber-900 dark:text-amber-200">{detail.hint}</div>
          )}
        </div>

        <div className="card border-indigo-200/70 p-5 dark:border-indigo-500/20">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-bold"><Database className="h-4 w-4 text-indigo-500" /> SQL Answer</h2>
              <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Correct PostgreSQL query with explanation.</p>
            </div>
            <button
              type="button"
              onClick={() => setShowSolution((v) => !v)}
              aria-expanded={showSolution}
              className="btn-secondary px-3 py-2 text-xs"
            >
              {showSolution ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
              {showSolution ? 'Hide SQL Answer' : 'View SQL Answer'}
            </button>
          </div>
          {showSolution && (
            <div className="mt-4 space-y-4 border-t border-slate-200 pt-4 dark:border-white/[0.06]">
              <pre className="scrollbar-thin overflow-x-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
                <code>{detail.solutionSql}</code>
              </pre>
              {detail.explanation && (
                <div>
                  <p className="label">Explanation</p>
                  <RichText text={detail.explanation} />
                </div>
              )}
            </div>
          )}
        </div>

        <div className="card p-5">
          <div className="flex flex-wrap gap-2">
            <button onClick={() => markProgress(detail, 'MASTERED')} className="btn-primary flex-1 bg-emerald-600 shadow-emerald-600/20 hover:bg-emerald-500">
              <CheckCircle2 className="h-4 w-4" /> I solved it
            </button>
            <button onClick={() => markProgress(detail, 'LEARNING')} className="btn-secondary flex-1">Still learning</button>
            <button onClick={() => markProgress(detail, 'NEEDS_REVISION')} className="btn-secondary flex-1">Needs revision</button>
          </div>
          {detail.progress.attemptsCount > 0 && <p className="mt-3 text-[11px] text-slate-400">Attempts recorded: {detail.progress.attemptsCount}</p>}
        </div>

        {detail.note && (
          <div className="card p-4 text-xs text-slate-500 dark:text-slate-400">
            <p className="mb-1 flex items-center gap-1.5 font-semibold text-slate-700 dark:text-slate-200"><Save className="h-3.5 w-3.5" /> Your note</p>
            {detail.note}
          </div>
        )}
      </div>
    </div>
  );
}
