import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Bookmark, ExternalLink, Search, Trash2 } from 'lucide-react';
import { api } from '../services/api';
import type { BookmarkItem, PageResponse } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, Tabs } from '../components/ui';

const TYPES = ['ALL', 'QUESTION', 'CODING_PROBLEM', 'SYSTEM_DESIGN', 'SCENARIO', 'SQL_EXERCISE', 'RESOURCE'];

export function routeForBookmark(b: { entityType: string; entityId: number; slug?: string; externalUrl?: string }) {
  if (b.externalUrl) return b.externalUrl;
  switch (b.entityType) {
    case 'QUESTION': return `/questions/${b.slug ?? b.entityId}`;
    case 'CODING_PROBLEM': return `/coding/${b.slug}`;
    case 'SYSTEM_DESIGN': return `/system-design/${b.slug}`;
    case 'SCENARIO': return `/scenarios/${b.slug}`;
    case 'SQL_EXERCISE': return `/sql/${b.slug}`;
    case 'RESOURCE': return `/resources`;
    default: return '/dashboard';
  }
}

export default function BookmarksPage() {
  const queryClient = useQueryClient();
  const [type, setType] = useState('ALL');
  const [search, setSearch] = useState('');

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['bookmarks', type, search],
    queryFn: () =>
      api<PageResponse<BookmarkItem>>('/api/bookmarks', {
        params: { page: 0, size: 50, entityType: type === 'ALL' ? undefined : type, search: search || undefined },
      }),
  });

  const remove = async (b: BookmarkItem) => {
    await api(`/api/bookmarks/${b.entityType}/${b.entityId}`, { method: 'DELETE' });
    queryClient.invalidateQueries({ queryKey: ['bookmarks'] });
    queryClient.invalidateQueries({ queryKey: ['questions'] });
  };

  return (
    <div>
      <PageHeader eyebrow="Study Plan" title="Bookmarks" subtitle="Questions, problems, design prompts and scenarios you saved for later." />

      <div className="mb-4 flex flex-col gap-3 lg:flex-row lg:items-center">
        <Tabs tabs={TYPES.map((t) => ({ key: t, label: t === 'ALL' ? 'All' : t.replace('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase()) }))} active={type} onChange={setType} />
        <div className="relative lg:w-64">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Filter bookmarks…" className="input py-2 pl-9 text-xs" />
        </div>
      </div>

      {isLoading ? (
        <Loading label="Loading bookmarks…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<Bookmark className="h-6 w-6" />}
          title="No bookmarks here"
          description="Tap the bookmark icon on any question, coding problem, scenario or design prompt to save it."
          action={<Link to="/questions" className="btn-primary mt-2">Browse questions</Link>}
        />
      ) : (
        <div className="space-y-3">
          {data.content.map((b) => (
            <div key={b.id} className="card flex items-start gap-3 p-4">
              <div className="min-w-0 flex-1">
                <div className="mb-1 flex flex-wrap items-center gap-2">
                  <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{b.entityType.replace('_', ' ')}</span>
                  <DifficultyBadge value={b.difficulty} />
                  <span className="text-[11px] text-slate-400">Saved {new Date(b.createdAt).toLocaleDateString()}</span>
                </div>
                <Link to={routeForBookmark(b)} className="text-sm font-semibold hover:text-indigo-500">{b.title}</Link>
                {b.subtitle && <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">{b.subtitle}</p>}
              </div>
              <a href={b.externalUrl || undefined} target={b.externalUrl ? '_blank' : undefined} rel="noreferrer noopener" className={`rounded-xl p-2 text-slate-400 hover:bg-slate-100 hover:text-indigo-500 dark:hover:bg-white/[0.06] ${!b.externalUrl ? 'hidden' : ''}`} aria-label="Open external resource">
                <ExternalLink className="h-4 w-4" />
              </a>
              <button onClick={() => remove(b)} className="rounded-xl p-2 text-slate-400 hover:bg-rose-500/10 hover:text-rose-500" aria-label="Remove bookmark">
                <Trash2 className="h-4 w-4" />
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
