import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Bookmark, CheckCircle2, ChevronDown, Save } from 'lucide-react';
import { api } from '../services/api';
import type { SystemDesignDetail } from '../types/api';
import { DifficultyBadge, ErrorState, Loading, RichText, StatusBadge, Tag, Toast } from '../components/ui';

export default function SystemDesignDetailPage() {
  const { slug = '' } = useParams();
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const [open, setOpen] = useState<string[]>(['requirements']);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data: d, isLoading, error, refetch } = useQuery({
    queryKey: ['system-design-detail', slug],
    queryFn: () => api<SystemDesignDetail>(`/api/system-design/${slug}`),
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

  if (isLoading) return <Loading label="Loading design problem…" />;
  if (error || !d) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['system-design-detail', slug] });
    queryClient.invalidateQueries({ queryKey: ['system-design'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const markStatus = async (status: string) => {
    await api('/api/progress', { method: 'PUT', body: { entityType: 'SYSTEM_DESIGN', entityId: d.id, status } });
    setToast({ message: `Marked as ${status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
    refresh();
  };

  const toggleBookmark = async () => {
    await api(d.bookmarked ? `/api/bookmarks/SYSTEM_DESIGN/${d.id}` : '/api/bookmarks', {
      method: d.bookmarked ? 'DELETE' : 'POST',
      body: d.bookmarked ? undefined : { entityType: 'SYSTEM_DESIGN', entityId: d.id },
    });
    refresh();
  };

  const saveNote = async () => {
    if (!note.trim()) await api(`/api/notes/SYSTEM_DESIGN/${d.id}`, { method: 'DELETE' });
    else await api('/api/notes', { method: 'PUT', body: { entityType: 'SYSTEM_DESIGN', entityId: d.id, content: note } });
    setToast({ message: 'Note saved.', tone: 'success' });
    refresh();
  };

  const toggle = (key: string) => setOpen((o) => (o.includes(key) ? o.filter((k) => k !== key) : [...o, key]));

  const sections: { key: string; title: string; content?: string; list?: string[]; code?: boolean }[] = [
    { key: 'requirements', title: 'Functional requirements', list: d.requirements },
    { key: 'nonFunctional', title: 'Non-functional requirements', list: d.nonFunctionalRequirements },
    { key: 'capacity', title: 'Capacity estimation', content: d.capacityEstimation },
    { key: 'architecture', title: 'Architecture diagram', content: d.architectureDiagram, code: true },
    { key: 'api', title: 'API design', content: d.apiDesign, code: true },
    { key: 'database', title: 'Database design', content: d.databaseDesign, code: true },
    { key: 'components', title: 'Components', content: d.components },
    { key: 'dataFlow', title: 'Data flow', content: d.dataFlow },
    { key: 'scaling', title: 'Scaling strategy', content: d.scalingStrategy },
    { key: 'failure', title: 'Failure handling', content: d.failureHandling },
    { key: 'security', title: 'Security', content: d.security },
    { key: 'bottlenecks', title: 'Bottlenecks', content: d.bottlenecks },
    { key: 'tradeoffs', title: 'Trade-offs', content: d.tradeOffs },
    { key: 'java', title: 'Java implementation', content: d.javaImplementation, code: true },
  ].filter((s) => (s.list && s.list.length > 0) || s.content);

  return (
    <div className="mx-auto max-w-5xl">
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}
      <div className="mb-4 flex items-center justify-between gap-3">
        <Link to="/system-design" className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> System Design
        </Link>
        <button onClick={toggleBookmark} className={`btn-secondary px-3 py-2 text-xs ${d.bookmarked ? 'text-amber-500' : ''}`}>
          <Bookmark className="h-3.5 w-3.5" fill={d.bookmarked ? 'currentColor' : 'none'} /> {d.bookmarked ? 'Bookmarked' : 'Bookmark'}
        </button>
      </div>

      <div className="card p-6 sm:p-7">
        <div className="mb-3 flex flex-wrap items-center gap-2">
          <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{d.category === 'HLD' ? 'High-Level Design' : 'Low-Level Design'}</span>
          <DifficultyBadge value={d.difficulty} />
          <StatusBadge value={d.progress.status} />
        </div>
        <h1 className="text-2xl font-bold tracking-tight sm:text-3xl">{d.title}</h1>
        <p className="mt-3 text-sm leading-7 text-slate-600 dark:text-slate-300">{d.summary}</p>
        <div className="mt-4 flex flex-wrap gap-1.5">{d.patterns.map((p) => <Tag key={p}>{p}</Tag>)}</div>
        <div className="mt-5 flex flex-wrap gap-2 border-t border-slate-100 pt-5 dark:border-white/[0.06]">
          <button onClick={() => markStatus('LEARNING')} className="btn-secondary text-xs">Studying</button>
          <button onClick={() => markStatus('NEEDS_REVISION')} className="btn-secondary text-xs">Needs revision</button>
          <button onClick={() => markStatus('MASTERED')} className="btn-primary bg-emerald-600 text-xs shadow-emerald-600/20 hover:bg-emerald-500">
            <CheckCircle2 className="h-3.5 w-3.5" /> Mastered
          </button>
        </div>
      </div>

      <div className="mt-5 space-y-3">
        {sections.map((s) => {
          const isOpen = open.includes(s.key);
          return (
            <div key={s.key} className="card overflow-hidden">
              <button onClick={() => toggle(s.key)} className="flex w-full items-center justify-between gap-3 px-5 py-4 text-left text-sm font-bold">
                {s.title}
                <ChevronDown className={`h-4 w-4 shrink-0 text-slate-400 transition-transform ${isOpen ? 'rotate-180' : ''}`} />
              </button>
              {isOpen && (
                <div className="border-t border-slate-100 px-5 py-4 dark:border-white/[0.06]">
                  {s.list && (
                    <ul className="list-inside list-disc space-y-1.5 text-sm leading-6 text-slate-600 dark:text-slate-300">
                      {s.list.map((item, i) => <li key={i}>{item}</li>)}
                    </ul>
                  )}
                  {s.content && (s.code ? (
                    <pre className="scrollbar-thin overflow-x-auto whitespace-pre-wrap rounded-xl bg-slate-950 p-4 text-xs leading-6 text-slate-100">
                      <code>{s.content}</code>
                    </pre>
                  ) : (
                    <RichText text={s.content} />
                  ))}
                </div>
              )}
            </div>
          );
        })}
      </div>

      <div className="card mt-5 p-5">
        <h2 className="mb-2 text-sm font-bold">Your notes</h2>
        <textarea rows={4} value={note} onChange={(e) => setNote(e.target.value)} className="input resize-none text-xs" placeholder="Your design decisions, diagrams-to-draw, trade-offs to mention…" />
        <button onClick={saveNote} className="btn-secondary mt-2 px-3 py-2 text-xs"><Save className="h-3.5 w-3.5" /> Save note</button>
      </div>
    </div>
  );
}
