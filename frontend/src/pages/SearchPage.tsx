import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowRight, Search as SearchIcon } from 'lucide-react';
import { api } from '../services/api';
import type { SearchResults } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, Tabs } from '../components/ui';

const TYPES = [
  { key: 'ALL', label: 'All' },
  { key: 'QUESTION', label: 'Questions' },
  { key: 'CODING', label: 'Coding' },
  { key: 'SYSTEM_DESIGN', label: 'System Design' },
  { key: 'SCENARIO', label: 'Scenarios' },
  { key: 'RESOURCE', label: 'Resources' },
  { key: 'TOPIC', label: 'Topics' },
  { key: 'BOOKMARK', label: 'Bookmarks' },
];

const TYPE_BADGE: Record<string, string> = {
  QUESTION: 'bg-indigo-500/10 text-indigo-600 dark:text-indigo-300',
  CODING: 'bg-sky-500/10 text-sky-600 dark:text-sky-300',
  SYSTEM_DESIGN: 'bg-violet-500/10 text-violet-600 dark:text-violet-300',
  SCENARIO: 'bg-amber-500/10 text-amber-600 dark:text-amber-300',
  RESOURCE: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-300',
  TOPIC: 'bg-teal-500/10 text-teal-600 dark:text-teal-300',
  BOOKMARK: 'bg-rose-500/10 text-rose-600 dark:text-rose-300',
};

export default function SearchPage() {
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const type = params.get('type') ?? 'ALL';
  const page = Number(params.get('page') ?? '0');
  const [input, setInput] = useState(q);

  useEffect(() => setInput(q), [q]);

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['search', q, type, page],
    queryFn: () => api<SearchResults>('/api/search', { params: { q, type, page, size: 20 } }),
    enabled: q.trim().length > 0,
  });

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const next = new URLSearchParams();
    if (input.trim()) next.set('q', input.trim());
    if (type !== 'ALL') next.set('type', type);
    setParams(next);
  };

  const setType = (t: string) => {
    const next = new URLSearchParams(params);
    if (t === 'ALL') next.delete('type');
    else next.set('type', t);
    next.delete('page');
    setParams(next);
  };

  return (
    <div className="mx-auto max-w-4xl">
      <PageHeader eyebrow="Workspace" title="Search" subtitle="Search across questions, coding problems, system design, production scenarios, resources, topics and your bookmarks." />

      <form onSubmit={submit} className="relative mb-4">
        <SearchIcon className="pointer-events-none absolute left-4 top-1/2 h-5 w-5 -translate-y-1/2 text-slate-400" />
        <input value={input} onChange={(e) => setInput(e.target.value)} placeholder="Search everything… e.g. volatile, Kafka lag, connection pool" className="input py-3.5 pl-12 pr-28 text-base" autoFocus />
        <button type="submit" className="btn-primary absolute right-2 top-1/2 -translate-y-1/2 px-4 py-2 text-xs">Search</button>
      </form>

      <div className="mb-5"><Tabs tabs={TYPES} active={type} onChange={setType} /></div>

      {!q.trim() ? (
        <EmptyState icon={<SearchIcon className="h-6 w-6" />} title="Start typing to search" description="Search by concept, symptom, tag or technology." />
      ) : isLoading ? (
        <Loading label="Searching…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.content.length === 0 ? (
        <EmptyState icon={<SearchIcon className="h-6 w-6" />} title={`No results for “${q}”`} description="Try a broader concept or a different type filter." />
      ) : (
        <>
          <p className="mb-3 text-xs text-slate-500">{data.totalElements} results for “{q}”</p>
          <div className="space-y-3">
            {data.content.map((r) => (
              <Link key={`${r.type}-${r.id}`} to={r.route} className="card card-hover block p-4">
                <div className="mb-1.5 flex flex-wrap items-center gap-2">
                  <span className={`badge ${TYPE_BADGE[r.type] ?? 'bg-slate-500/10 text-slate-500'}`}>{r.type.replace('_', ' ')}</span>
                  <DifficultyBadge value={r.difficulty} />
                  {r.subject && <span className="text-[11px] text-slate-400">{r.subject}</span>}
                </div>
                <h3 className="text-sm font-semibold">{r.title}</h3>
                {r.snippet && <p className="mt-1 line-clamp-2 text-xs leading-5 text-slate-500 dark:text-slate-400">{r.snippet}</p>}
                <span className="mt-2 inline-flex items-center gap-1 text-[11px] font-semibold text-indigo-500">Open <ArrowRight className="h-3 w-3" /></span>
              </Link>
            ))}
          </div>
          {data.totalPages > 1 && (
            <div className="mt-5 flex justify-center gap-2">
              <button disabled={page <= 0} onClick={() => { const n = new URLSearchParams(params); n.set('page', String(page - 1)); setParams(n); }} className="btn-secondary px-3 py-2 text-xs">Previous</button>
              <span className="self-center text-xs text-slate-500">Page {page + 1} / {data.totalPages}</span>
              <button disabled={page + 1 >= data.totalPages} onClick={() => { const n = new URLSearchParams(params); n.set('page', String(page + 1)); setParams(n); }} className="btn-secondary px-3 py-2 text-xs">Next</button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
