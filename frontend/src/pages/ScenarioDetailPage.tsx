import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Bookmark, CheckCircle2, MessageSquareQuote, Save, Wrench } from 'lucide-react';
import { api } from '../services/api';
import type { ScenarioDetail } from '../types/api';
import { DifficultyBadge, ErrorState, Loading, RichText, StatusBadge, Tag, Toast } from '../components/ui';

export default function ScenarioDetailPage() {
  const { slug = '' } = useParams();
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data: d, isLoading, error, refetch } = useQuery({
    queryKey: ['scenario', slug],
    queryFn: () => api<ScenarioDetail>(`/api/scenarios/${slug}`),
    enabled: !!slug,
  });

  useEffect(() => {
    if (d) setNote(d.note ?? '');
  }, [d?.id]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading scenario…" />;
  if (error || !d) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['scenario', slug] });
    queryClient.invalidateQueries({ queryKey: ['scenarios'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const markStatus = async (status: string) => {
    await api('/api/progress', { method: 'PUT', body: { entityType: 'SCENARIO', entityId: d.id, status } });
    setToast({ message: `Marked as ${status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
    refresh();
  };

  const toggleBookmark = async () => {
    await api(d.bookmarked ? `/api/bookmarks/SCENARIO/${d.id}` : '/api/bookmarks', {
      method: d.bookmarked ? 'DELETE' : 'POST',
      body: d.bookmarked ? undefined : { entityType: 'SCENARIO', entityId: d.id },
    });
    refresh();
  };

  const saveNote = async () => {
    if (!note.trim()) await api(`/api/notes/SCENARIO/${d.id}`, { method: 'DELETE' });
    else await api('/api/notes', { method: 'PUT', body: { entityType: 'SCENARIO', entityId: d.id, content: note } });
    setToast({ message: 'Note saved.', tone: 'success' });
    refresh();
  };

  return (
    <div className="mx-auto max-w-5xl">
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}
      <div className="mb-4 flex items-center justify-between gap-3">
        <Link to="/scenarios" className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> Production Scenarios
        </Link>
        <button onClick={toggleBookmark} className={`btn-secondary px-3 py-2 text-xs ${d.bookmarked ? 'text-amber-500' : ''}`}>
          <Bookmark className="h-3.5 w-3.5" fill={d.bookmarked ? 'currentColor' : 'none'} /> {d.bookmarked ? 'Bookmarked' : 'Bookmark'}
        </button>
      </div>

      <div className="card p-6 sm:p-7">
        <div className="mb-3 flex flex-wrap items-center gap-2">
          <DifficultyBadge value={d.difficulty} />
          <StatusBadge value={d.progress.status} />
          <Tag>{d.category}</Tag>
        </div>
        <h1 className="text-2xl font-bold tracking-tight sm:text-3xl">{d.title}</h1>
        <p className="mt-3 text-sm leading-7 text-slate-600 dark:text-slate-300">{d.summary}</p>
        <div className="mt-3 flex flex-wrap gap-1.5">{d.tags.map((t) => <Tag key={t}>#{t}</Tag>)}</div>
        <div className="mt-5 flex flex-wrap gap-2 border-t border-slate-100 pt-5 dark:border-white/[0.06]">
          <button onClick={() => markStatus('LEARNING')} className="btn-secondary text-xs">Studying</button>
          <button onClick={() => markStatus('NEEDS_REVISION')} className="btn-secondary text-xs">Needs revision</button>
          <button onClick={() => markStatus('MASTERED')} className="btn-primary bg-emerald-600 text-xs shadow-emerald-600/20 hover:bg-emerald-500">
            <CheckCircle2 className="h-3.5 w-3.5" /> Mastered
          </button>
        </div>
      </div>

      <div className="mt-5 grid gap-5 lg:grid-cols-3">
        <div className="space-y-5 lg:col-span-2">
          <section className="card p-5 sm:p-6">
            <h2 className="mb-3 text-sm font-bold">The problem</h2>
            <RichText text={d.problemDescription} />
          </section>

          {d.symptoms.length > 0 && (
            <section className="card p-5 sm:p-6">
              <h2 className="mb-3 text-sm font-bold">Symptoms</h2>
              <ul className="list-inside list-disc space-y-1.5 text-sm leading-6 text-slate-600 dark:text-slate-300">
                {d.symptoms.map((s, i) => <li key={i}>{s}</li>)}
              </ul>
            </section>
          )}

          {d.questionsToAsk.length > 0 && (
            <section className="card p-5 sm:p-6">
              <h2 className="mb-3 text-sm font-bold">Clarifying questions to ask</h2>
              <ul className="list-inside list-disc space-y-1.5 text-sm leading-6 text-slate-600 dark:text-slate-300">
                {d.questionsToAsk.map((s, i) => <li key={i}>{s}</li>)}
              </ul>
            </section>
          )}

          <section className="card p-5 sm:p-6">
            <h2 className="mb-3 text-sm font-bold">Investigation approach</h2>
            <RichText text={d.investigationApproach} />
          </section>

          {d.troubleshootingSteps.length > 0 && (
            <section className="card p-5 sm:p-6">
              <h2 className="mb-3 text-sm font-bold">Troubleshooting steps</h2>
              <ol className="list-inside list-decimal space-y-2 text-sm leading-6 text-slate-600 dark:text-slate-300">
                {d.troubleshootingSteps.map((s, i) => <li key={i}>{s}</li>)}
              </ol>
            </section>
          )}

          {d.rootCauses.length > 0 && (
            <section className="card p-5 sm:p-6">
              <h2 className="mb-3 text-sm font-bold">Root causes</h2>
              <ul className="list-inside list-disc space-y-1.5 text-sm leading-6 text-slate-600 dark:text-slate-300">
                {d.rootCauses.map((s, i) => <li key={i}>{s}</li>)}
              </ul>
            </section>
          )}

          <section className="card p-5 sm:p-6">
            <h2 className="mb-3 text-sm font-bold">Resolution</h2>
            <RichText text={d.resolution} />
          </section>

          <section className="card p-5 sm:p-6">
            <h2 className="mb-3 text-sm font-bold">Prevention</h2>
            <RichText text={d.prevention} />
          </section>

          <section className="card border-indigo-200 bg-indigo-50/50 p-5 dark:border-indigo-500/20 dark:bg-indigo-500/[0.06] sm:p-6">
            <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><MessageSquareQuote className="h-4 w-4 text-indigo-500" /> How to tell this in the interview</h2>
            <RichText text={d.interviewAnswer} />
          </section>
        </div>

        <aside className="space-y-5">
          {d.tools.length > 0 && (
            <div className="card p-5">
              <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><Wrench className="h-4 w-4 text-indigo-500" /> Tools</h2>
              <div className="flex flex-wrap gap-1.5">{d.tools.map((t) => <Tag key={t}>{t}</Tag>)}</div>
            </div>
          )}
          <div className="card p-5">
            <h2 className="mb-2 text-sm font-bold">Your notes</h2>
            <textarea rows={5} value={note} onChange={(e) => setNote(e.target.value)} className="input resize-none text-xs" placeholder="Have you seen a similar incident? What did you do?" />
            <button onClick={saveNote} className="btn-secondary mt-2 px-3 py-2 text-xs"><Save className="h-3.5 w-3.5" /> Save note</button>
          </div>
        </aside>
      </div>
    </div>
  );
}
