import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { NotebookPen, Save, Search, Trash2 } from 'lucide-react';
import { api } from '../services/api';
import type { NoteItem, PageResponse } from '../types/api';
import { EmptyState, ErrorState, Loading, PageHeader, Toast } from '../components/ui';
import { routeForBookmark } from './BookmarksPage';

export default function NotesPage() {
  const queryClient = useQueryClient();
  const [search, setSearch] = useState('');
  const [editing, setEditing] = useState<Record<number, string>>({});
  const [toast, setToast] = useState<string | null>(null);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['notes', search],
    queryFn: () => api<PageResponse<NoteItem>>('/api/notes', { params: { page: 0, size: 50, search: search || undefined } }),
  });

  const save = async (n: NoteItem) => {
    const content = editing[n.id] ?? n.content;
    await api('/api/notes', { method: 'PUT', body: { entityType: n.entityType, entityId: n.entityId, content } });
    setToast('Note updated.');
    queryClient.invalidateQueries({ queryKey: ['notes'] });
    setEditing((e) => { const c = { ...e }; delete c[n.id]; return c; });
    setTimeout(() => setToast(null), 2000);
  };

  const remove = async (n: NoteItem) => {
    if (!confirm('Delete this note?')) return;
    await api(`/api/notes/${n.entityType}/${n.entityId}`, { method: 'DELETE' });
    queryClient.invalidateQueries({ queryKey: ['notes'] });
  };

  return (
    <div>
      <PageHeader
        eyebrow="Study Plan"
        title="Notes"
        subtitle="Your personal explanations and production stories per question, problem, design prompt or scenario."
        actions={
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search notes…" className="input py-2 pl-9 text-xs" />
          </div>
        }
      />

      {toast && <div className="mb-4"><Toast message={toast} /></div>}

      {isLoading ? (
        <Loading label="Loading notes…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.content.length === 0 ? (
        <EmptyState icon={<NotebookPen className="h-6 w-6" />} title="No notes yet" description="Add notes while studying to capture your own wording and stories from production." action={<Link to="/questions" className="btn-primary mt-2">Browse questions</Link>} />
      ) : (
        <div className="space-y-4">
          {data.content.map((n) => (
            <div key={n.id} className="card p-5">
              <div className="mb-2 flex flex-wrap items-start justify-between gap-2">
                <div>
                  <span className="badge mb-1 bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{n.entityType.replace('_', ' ')}</span>
                  <Link to={routeForBookmark(n)} className="block text-sm font-bold hover:text-indigo-500">{n.title}</Link>
                  {n.subtitle && <p className="text-xs text-slate-500">{n.subtitle}</p>}
                </div>
                <div className="flex items-center gap-1">
                  <button onClick={() => save(n)} className="btn-secondary px-3 py-2 text-xs"><Save className="h-3.5 w-3.5" /> Save</button>
                  <button onClick={() => remove(n)} className="rounded-xl p-2 text-slate-400 hover:bg-rose-500/10 hover:text-rose-500" aria-label="Delete note"><Trash2 className="h-4 w-4" /></button>
                </div>
              </div>
              <textarea
                rows={4}
                value={editing[n.id] ?? n.content}
                onChange={(e) => setEditing((prev) => ({ ...prev, [n.id]: e.target.value }))}
                className="input resize-y text-sm leading-6"
              />
              <p className="mt-1.5 text-[11px] text-slate-400">Updated {new Date(n.updatedAt).toLocaleString()}</p>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
