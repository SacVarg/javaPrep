import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowRight, CheckCircle2, Code2, Search } from 'lucide-react';
import { api } from '../services/api';
import type { CodingProblemSummary, PageResponse } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, StatusBadge, Tabs, Tag } from '../components/ui';
import PlaygroundPage from './PlaygroundPage';

export default function CodingPage() {
  const [params, setParams] = useSearchParams();
  const tab = params.get('tab') === 'playground' ? 'playground' : 'problems';
  const setTab = (next: string) => {
    const updated = new URLSearchParams(params);
    if (next === 'playground') updated.set('tab', 'playground');
    else updated.delete('tab');
    setParams(updated, { replace: true });
  };
  const [search, setSearch] = useState('');
  const [difficulty, setDifficulty] = useState('');
  const [topic, setTopic] = useState('');
  const [status, setStatus] = useState('');

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['coding-problems'],
    queryFn: () => api<PageResponse<CodingProblemSummary>>('/api/coding/problems', { params: { size: 100 } }),
  });

  const topics = useMemo(() => Array.from(new Set((data?.content ?? []).map((p) => p.topic))).sort(), [data]);
  const filtered = useMemo(() => {
    return (data?.content ?? []).filter((p) => {
      if (difficulty && p.difficulty !== difficulty) return false;
      if (topic && p.topic !== topic) return false;
      if (status && p.status !== status) return false;
      if (search.trim() && !`${p.title} ${p.topic} ${p.tags.join(' ')}`.toLowerCase().includes(search.trim().toLowerCase())) return false;
      return true;
    });
  }, [data, difficulty, topic, status, search]);

  if (isLoading) return <Loading label="Loading coding problems…" />;
  if (error) return <ErrorState message={(error as Error).message} onRetry={() => refetch()} />;

  const solved = (data?.content ?? []).filter((p) => p.status === 'MASTERED').length;

  return (
    <div>
      <PageHeader eyebrow="Practice" title="Coding Practice" />

      <div className="mb-5">
        <Tabs
          tabs={[
            { key: 'problems', label: 'Problems', count: data?.totalElements ?? 0 },
            { key: 'playground', label: 'Java Playground' },
          ]}
          active={tab}
          onChange={setTab}
        />
      </div>

      {tab === 'playground' ? (
        <PlaygroundPage embedded />
      ) : (
        <>
          <div className="mb-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <div className="card p-4"><p className="text-xs font-medium text-slate-500">Problems</p><p className="mt-1 text-2xl font-bold">{data?.totalElements ?? 0}</p></div>
            <div className="card p-4"><p className="text-xs font-medium text-slate-500">Solved</p><p className="mt-1 text-2xl font-bold text-emerald-500">{solved}</p></div>
            <div className="card p-4"><p className="text-xs font-medium text-slate-500">In progress</p><p className="mt-1 text-2xl font-bold text-sky-500">{(data?.content ?? []).filter((p) => p.status === 'LEARNING' || p.status === 'NEEDS_REVISION').length}</p></div>
            <div className="card p-4"><p className="text-xs font-medium text-slate-500">Topics</p><p className="mt-1 text-2xl font-bold">{topics.length}</p></div>
          </div>

          <div className="mb-4 flex flex-col gap-3 sm:flex-row">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
              <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search coding problems…" className="input py-3 pl-10" />
            </div>
            <select value={difficulty} onChange={(e) => setDifficulty(e.target.value)} className="input w-auto py-3 text-xs">
              <option value="">All difficulties</option>
              {['EASY', 'MEDIUM', 'HARD', 'EXPERT'].map((d) => <option key={d} value={d}>{d}</option>)}
            </select>
            <select value={topic} onChange={(e) => setTopic(e.target.value)} className="input w-auto py-3 text-xs">
              <option value="">All topics</option>
              {topics.map((t) => <option key={t} value={t}>{t}</option>)}
            </select>
            <select value={status} onChange={(e) => setStatus(e.target.value)} className="input w-auto py-3 text-xs">
              <option value="">Any status</option>
              <option value="NOT_STARTED">Not started</option>
              <option value="LEARNING">Learning</option>
              <option value="NEEDS_REVISION">Needs revision</option>
              <option value="MASTERED">Mastered</option>
            </select>
          </div>

          {filtered.length === 0 ? (
            <EmptyState icon={<Code2 className="h-6 w-6" />} title="No problems found" description="Try a different filter or search term." />
          ) : (
            <div className="grid gap-3 md:grid-cols-2">
              {filtered.map((p) => (
                <Link key={p.id} to={`/coding/${p.slug}`} className="card card-hover group flex flex-col p-4">
                  <div className="mb-2 flex items-center gap-2">
                    <DifficultyBadge value={p.difficulty} />
                    <StatusBadge value={p.status} />
                    {p.status === 'MASTERED' && <CheckCircle2 className="h-4 w-4 text-emerald-500" />}
                  </div>
                  <h3 className="text-sm font-bold group-hover:text-indigo-600 dark:group-hover:text-indigo-300">{p.title}</h3>
                  <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">{p.topic}</p>
                  <div className="mt-3 flex flex-wrap items-center gap-1.5">
                    {p.tags.slice(0, 4).map((t) => <Tag key={t}>{t}</Tag>)}
                    <span className="ml-auto text-xs font-semibold text-indigo-500 opacity-0 transition group-hover:opacity-100">Solve <ArrowRight className="inline h-3.5 w-3.5" /></span>
                  </div>
                </Link>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  );
}
