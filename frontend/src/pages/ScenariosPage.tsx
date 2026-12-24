import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ArrowRight, Briefcase, Search } from 'lucide-react';
import { api } from '../services/api';
import type { PageResponse, ScenarioSummary } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, StatusBadge, Tag } from '../components/ui';

export default function ScenariosPage() {
  const [search, setSearch] = useState('');
  const [category, setCategory] = useState('');
  const [difficulty, setDifficulty] = useState('');
  const [status, setStatus] = useState('');

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['scenarios', search, category, difficulty, status],
    queryFn: () =>
      api<PageResponse<ScenarioSummary>>('/api/scenarios', {
        params: { search: search || undefined, category: category || undefined, difficulty: difficulty || undefined, status: status || undefined, size: 50 },
      }),
  });

  const { data: allScenarios } = useQuery({
    queryKey: ['scenarios-all'],
    queryFn: () => api<PageResponse<ScenarioSummary>>('/api/scenarios', { params: { size: 100 } }),
  });

  const categories = Array.from(new Set((allScenarios?.content ?? []).map((s) => s.category))).sort();

  return (
    <div>
      <PageHeader
        eyebrow="Production Scenarios"
        title="Real production incidents & scenarios"
        subtitle="Troubleshooting war stories: symptoms, investigation approach, root causes, resolution, prevention and how to tell the story in an interview."
      />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search scenarios — symptoms, root causes, tools…" className="input py-2.5 pl-10" />
        </div>
        <select value={category} onChange={(e) => setCategory(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">All categories</option>
          {categories.map((c) => <option key={c} value={c}>{c}</option>)}
        </select>
        <select value={difficulty} onChange={(e) => setDifficulty(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">Any difficulty</option>
          {['EASY', 'MEDIUM', 'HARD', 'EXPERT'].map((d) => <option key={d} value={d}>{d}</option>)}
        </select>
        <select value={status} onChange={(e) => setStatus(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">Any status</option>
          <option value="NOT_STARTED">Not started</option>
          <option value="LEARNING">Learning</option>
          <option value="NEEDS_REVISION">Needs revision</option>
          <option value="MASTERED">Mastered</option>
        </select>
      </div>

      {isLoading ? (
        <Loading label="Loading scenarios…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.content.length === 0 ? (
        <EmptyState icon={<Briefcase className="h-6 w-6" />} title="No scenarios match" description="Try clearing filters or searching for another symptom." />
      ) : (
        <div className="grid gap-4 md:grid-cols-2">
          {data.content.map((s) => (
            <Link key={s.id} to={`/scenarios/${s.slug}`} className="card card-hover group flex flex-col p-5">
              <div className="mb-2 flex flex-wrap items-center gap-2">
                <DifficultyBadge value={s.difficulty} />
                <StatusBadge value={s.status} />
                <span className="badge bg-slate-100 text-slate-500 dark:bg-white/[0.05] dark:text-slate-400">{s.category}</span>
              </div>
              <h3 className="text-base font-bold group-hover:text-indigo-600 dark:group-hover:text-indigo-300">{s.title}</h3>
              <p className="mt-1.5 line-clamp-3 flex-1 text-xs leading-5 text-slate-500 dark:text-slate-400">{s.summary}</p>
              <div className="mt-3 flex flex-wrap items-center gap-1.5">
                {s.tags.slice(0, 4).map((t) => <Tag key={t}>{t}</Tag>)}
                <span className="ml-auto flex items-center gap-1 text-xs font-semibold text-indigo-500">Read scenario <ArrowRight className="h-3.5 w-3.5" /></span>
              </div>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
