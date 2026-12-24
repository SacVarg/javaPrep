import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowRight, Layers, Search } from 'lucide-react';
import { api } from '../services/api';
import type { SystemDesignSummary } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, StatusBadge, Tag, Tabs } from '../components/ui';

export default function SystemDesignPage() {
  const [category, setCategory] = useState('ALL');
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState('');

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['system-design', category, search, status],
    queryFn: () => api<SystemDesignSummary[]>('/api/system-design', { params: { category: category === 'ALL' ? undefined : category, search: search || undefined, status: status || undefined } }),
  });

  if (isLoading) return <Loading label="Loading system design problems…" />;
  if (error) return <ErrorState message={(error as Error).message} onRetry={() => refetch()} />;

  return (
    <div>
      <PageHeader
        eyebrow="Practice"
        title="System Design"
        subtitle="High-level and low-level design problems with requirements, capacity estimation, APIs, data models, scaling, failure handling, trade-offs and Java implementations."
      />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row sm:items-center">
        <Tabs
          tabs={[
            { key: 'ALL', label: 'All' },
            { key: 'HLD', label: 'High-Level Design' },
            { key: 'LLD', label: 'Low-Level Design' },
          ]}
          active={category}
          onChange={setCategory}
        />
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search design problems…" className="input py-2.5 pl-10" />
        </div>
        <select value={status} onChange={(e) => setStatus(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">Any status</option>
          <option value="NOT_STARTED">Not started</option>
          <option value="LEARNING">Learning</option>
          <option value="NEEDS_REVISION">Needs revision</option>
          <option value="MASTERED">Mastered</option>
        </select>
      </div>

      {!data || data.length === 0 ? (
        <EmptyState icon={<Layers className="h-6 w-6" />} title="No design problems found" description="Try another category or clear the search." />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {data.map((d) => (
            <Link key={d.id} to={`/system-design/${d.slug}`} className="card card-hover group flex flex-col p-5">
              <div className="mb-2 flex flex-wrap items-center gap-2">
                <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{d.category === 'HLD' ? 'High-Level' : 'Low-Level'}</span>
                <DifficultyBadge value={d.difficulty} />
                <StatusBadge value={d.status} />
              </div>
              <h3 className="text-base font-bold group-hover:text-indigo-600 dark:group-hover:text-indigo-300">{d.title}</h3>
              <p className="mt-1.5 line-clamp-3 flex-1 text-xs leading-5 text-slate-500 dark:text-slate-400">{d.summary}</p>
              <div className="mt-3 flex flex-wrap items-center gap-1.5">
                {d.patterns.slice(0, 4).map((p) => <Tag key={p}>{p}</Tag>)}
                <span className="ml-auto flex items-center gap-1 text-xs font-semibold text-indigo-500">Open <ArrowRight className="h-3.5 w-3.5" /></span>
              </div>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
