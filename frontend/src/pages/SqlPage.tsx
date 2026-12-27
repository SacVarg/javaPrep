import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import {
  AlertTriangle, ArrowLeft, CheckCircle2, Clock, Database, Eye, Lightbulb, Loader2, Play,
  RotateCcw, Save, Terminal, XCircle,
} from 'lucide-react';
import CodeEditor from '../components/CodeEditor';
import { api } from '../services/api';
import type { SqlExerciseDetail, SqlExerciseSummary } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, RichText, StatusBadge, Tag, Toast } from '../components/ui';
import { useTheme } from '../context/ThemeContext';
import { runSqlExercise, type SqlRunOutcome, type SqlTable } from '../utils/sqlRunner';

function ResultTable({ table }: { table: SqlTable }) {
  if (!table.columns.length) {
    return (
      <p className="rounded-xl bg-slate-50 p-3 text-xs text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
        {table.command ?? 'Statement'} completed
        {table.affectedRows !== undefined && table.affectedRows > 0 ? ` · ${table.affectedRows} row${table.affectedRows === 1 ? '' : 's'} affected` : ''}.
      </p>
    );
  }
  return (
    <div className="scrollbar-thin overflow-x-auto rounded-xl border border-slate-200 dark:border-white/[0.08]">
      <table className="w-full min-w-max text-left text-xs">
        <thead className="bg-slate-50 text-[11px] uppercase tracking-wide text-slate-500 dark:bg-white/[0.03] dark:text-slate-400">
          <tr>
            {table.columns.map((column, index) => (
              <th key={`${column}-${index}`} className="whitespace-nowrap px-3 py-2 font-semibold">{column}</th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100 dark:divide-white/[0.06]">
          {table.rows.length === 0 ? (
            <tr>
              <td colSpan={Math.max(table.columns.length, 1)} className="px-3 py-3 text-slate-500">No rows returned.</td>
            </tr>
          ) : table.rows.map((row, rowIndex) => (
            <tr key={rowIndex} className="align-top">
              {table.columns.map((_, columnIndex) => {
                const value = row[columnIndex] ?? '';
                return (
                  <td key={columnIndex} className={`whitespace-pre-wrap px-3 py-2 font-mono text-[11px] leading-5 ${value === 'NULL' ? 'italic text-slate-400' : ''}`}>
                    {value}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

export default function SqlPage() {
  const { slug } = useParams();
  const { theme } = useTheme();
  const queryClient = useQueryClient();
  const [sql, setSql] = useState('');
  const [showSolution, setShowSolution] = useState(false);
  const [showHint, setShowHint] = useState(false);
  const [running, setRunning] = useState(false);
  const [outcome, setOutcome] = useState<SqlRunOutcome | null>(null);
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

  const draftKey = `academy_sql_${slug}`;

  useEffect(() => {
    if (detail) {
      setSql(localStorage.getItem(draftKey) ?? '');
      setShowSolution(false);
      setShowHint(false);
      setOutcome(null);
    }
  }, [detail?.id]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading SQL exercises…" />;
  if (error || !list) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const markProgress = async (ex: { id: number }, status: string) => {
    try {
      await api('/api/progress', { method: 'PUT', body: { entityType: 'SQL_EXERCISE', entityId: ex.id, status } });
      setToast({ message: `Marked as ${status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
      queryClient.invalidateQueries({ queryKey: ['sql-exercises'] });
      queryClient.invalidateQueries({ queryKey: ['sql-exercise', slug] });
      queryClient.invalidateQueries({ queryKey: ['dashboard'] });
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

  const updateSql = (value: string) => {
    setSql(value);
    localStorage.setItem(draftKey, value);
  };

  const runQuery = async () => {
    setRunning(true);
    try {
      const result = await runSqlExercise({
        schemaSql: detail.schemaSql,
        sampleDataSql: detail.sampleDataSql,
        expectedResult: detail.expectedResult,
        sql,
      });
      setOutcome(result);
    } catch (err) {
      setOutcome({
        status: 'ERROR',
        error: (err as Error).message,
        message: (err as Error).message,
        durationMs: 0,
      });
    } finally {
      setRunning(false);
    }
  };

  const resetQuery = () => {
    updateSql('');
    setOutcome(null);
  };

  return (
    <div>
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}
      <Link to="/sql" className="mb-4 inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
        <ArrowLeft className="h-3.5 w-3.5" /> SQL Exercises
      </Link>

      <div className="mb-4 flex flex-wrap items-center gap-2">
        <h1 className="mr-2 text-2xl font-bold tracking-tight">{detail.title}</h1>
        <DifficultyBadge value={detail.difficulty} />
        <Tag>{detail.topic}</Tag>
        <StatusBadge value={detail.progress.status} />
      </div>

      <div className="grid gap-5 xl:grid-cols-2">
        <div className="space-y-4">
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
              <pre className="scrollbar-thin max-h-64 overflow-auto rounded-xl bg-slate-950 p-4 text-xs leading-6 text-slate-100">
                <code>{detail.sampleDataSql}</code>
              </pre>
            </div>
          )}
          <div className="card p-5">
            <h2 className="mb-3 text-sm font-bold">Expected output</h2>
            <pre className="scrollbar-thin overflow-x-auto rounded-xl border border-slate-200 bg-slate-50 p-4 text-xs leading-6 dark:border-white/[0.06] dark:bg-white/[0.03]">
              <code>{detail.expectedResult}</code>
            </pre>
          </div>
        </div>

        <div className="space-y-4">
          <div className="card overflow-hidden">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 px-4 py-3 dark:border-white/[0.06]">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Terminal className="h-4 w-4 text-indigo-500" /> Your SQL</h2>
              <div className="flex flex-wrap items-center gap-2">
                <button type="button" onClick={resetQuery} disabled={running} className="btn-secondary px-2.5 py-1.5 text-xs disabled:opacity-60">
                  <RotateCcw className="h-3.5 w-3.5" /> Reset
                </button>
                <button type="button" onClick={runQuery} disabled={running} className="btn-primary px-3 py-1.5 text-xs disabled:opacity-60">
                  {running ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
                  {running ? 'Running…' : 'Run SQL'}
                </button>
              </div>
            </div>
            <CodeEditor
              height="300px"
              language="sql"
              theme={theme === 'dark' ? 'vs-dark' : 'light'}
              value={sql}
              onChange={(value) => updateSql(value ?? '')}
              options={{ fontSize: 13, minimap: { enabled: false }, padding: { top: 14 }, automaticLayout: true }}
            />
            <div className="border-t border-slate-200 px-4 py-2 text-[11px] text-slate-400 dark:border-white/[0.06]">
              PostgreSQL in an isolated in-memory sample database
            </div>
          </div>

          {outcome && (
            <div className="card p-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-sm font-bold">Result</h2>
                <div className="flex flex-wrap items-center gap-2 text-[11px]">
                  <span className={`badge ring-1 ${
                    outcome.status === 'PASSED'
                      ? 'bg-emerald-500/10 text-emerald-700 ring-emerald-500/20 dark:text-emerald-300'
                      : outcome.status === 'ERROR'
                      ? 'bg-amber-500/10 text-amber-700 ring-amber-500/20 dark:text-amber-300'
                      : 'bg-rose-500/10 text-rose-700 ring-rose-500/20 dark:text-rose-300'
                  }`}>
                    {outcome.status === 'PASSED' ? 'Passed' : outcome.status === 'ERROR' ? 'SQL error' : 'Failed'}
                  </span>
                  <span className="flex items-center gap-1 text-slate-500 dark:text-slate-400">
                    <Clock className="h-3.5 w-3.5" /> {outcome.durationMs} ms
                  </span>
                </div>
              </div>

              {outcome.status === 'ERROR' ? (
                <div role="alert" className="mt-3 flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-50 px-4 py-3 text-xs leading-6 text-rose-700 dark:bg-rose-500/10 dark:text-rose-300">
                  <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
                  <span className="break-words font-mono">{outcome.error ?? outcome.message}</span>
                </div>
              ) : (
                <div className="mt-3 space-y-3">
                  <div className={`flex items-start gap-2 rounded-xl border p-3 text-xs leading-5 ${
                    outcome.status === 'PASSED'
                      ? 'border-emerald-500/30 bg-emerald-50 text-emerald-800 dark:bg-emerald-500/10 dark:text-emerald-200'
                      : 'border-rose-500/30 bg-rose-50 text-rose-800 dark:bg-rose-500/10 dark:text-rose-200'
                  }`}>
                    {outcome.status === 'PASSED'
                      ? <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
                      : outcome.status === 'FAILED' && outcome.actual?.rows?.length === undefined
                      ? <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
                      : <XCircle className="mt-0.5 h-4 w-4 shrink-0" />}
                    <span>{outcome.message}</span>
                  </div>

                  {outcome.actual && (
                    <div>
                      <p className="label mb-1.5">Your result {outcome.actual.rows.length > 0 ? `(${outcome.actual.rows.length} row${outcome.actual.rows.length === 1 ? '' : 's'})` : ''}</p>
                      <ResultTable table={outcome.actual} />
                    </div>
                  )}

                  {outcome.expected && outcome.status === 'FAILED' && (
                    <div>
                      <p className="label mb-1.5">Expected result</p>
                      <div className="scrollbar-thin overflow-x-auto rounded-xl border border-slate-200 bg-slate-50 p-3 font-mono text-xs leading-6 dark:border-white/[0.06] dark:bg-white/[0.03]">
                        <pre>{detail.expectedResult}</pre>
                      </div>
                    </div>
                  )}
                </div>
              )}
            </div>
          )}

          <div className="card p-5">
            <div className="flex flex-wrap gap-2">
              <button onClick={() => setShowHint((v) => !v)} className="btn-secondary text-xs"><Lightbulb className="h-3.5 w-3.5" /> {showHint ? 'Hide hint' : 'Show hint'}</button>
              <button onClick={() => setShowSolution((v) => !v)} className="btn-secondary text-xs"><Eye className="h-3.5 w-3.5" /> {showSolution ? 'Hide solution' : 'Reveal solution'}</button>
            </div>
            {showHint && detail.hint && (
              <div className="mt-3 rounded-xl bg-amber-500/10 p-3.5 text-xs leading-6 text-amber-900 dark:text-amber-200">{detail.hint}</div>
            )}
            {showSolution && (
              <div className="mt-3">
                <pre className="scrollbar-thin overflow-x-auto rounded-xl bg-slate-950 p-4 text-xs leading-6 text-slate-100">
                  <code>{detail.solutionSql}</code>
                </pre>
                {detail.explanation && <div className="mt-3"><RichText text={detail.explanation} /></div>}
              </div>
            )}
            <div className="mt-4 flex flex-wrap gap-2 border-t border-slate-100 pt-4 dark:border-white/[0.06]">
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
    </div>
  );
}
