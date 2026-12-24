import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ExternalLink, Library, Search } from 'lucide-react';
import { api } from '../services/api';
import type { ResourceView, SubjectSummary } from '../types/api';
import { EmptyState, ErrorState, Loading, PageHeader, Tag } from '../components/ui';

const SOURCE_STYLES: Record<string, string> = {
  OFFICIAL: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400',
  EDUCATIONAL: 'bg-sky-500/10 text-sky-600 dark:text-sky-400',
  COMMUNITY: 'bg-amber-500/10 text-amber-600 dark:text-amber-400',
  INGESTED: 'bg-violet-500/10 text-violet-600 dark:text-violet-400',
};

export default function ResourcesPage() {
  const [search, setSearch] = useState('');
  const [subjectId, setSubjectId] = useState('');
  const [sourceType, setSourceType] = useState('');

  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['resources', subjectId, sourceType, search],
    queryFn: () =>
      api<ResourceView[]>('/api/resources', {
        params: { subjectId: subjectId || undefined, sourceType: sourceType || undefined, search: search || undefined },
      }),
  });

  const subjectName = (id?: number | null) => subjects.find((s) => s.id === id)?.title;

  return (
    <div>
      <PageHeader
        eyebrow="Study Plan"
        title="Learning Resources"
        subtitle="Curated official and educational resources with attribution. Summaries and metadata only — links open the original source."
      />

      <div className="mb-4 flex flex-col gap-3 sm:flex-row">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search resources by title, publisher or topic…" className="input py-2.5 pl-10" />
        </div>
        <select value={subjectId} onChange={(e) => setSubjectId(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">All subjects</option>
          {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
        </select>
        <select value={sourceType} onChange={(e) => setSourceType(e.target.value)} className="input w-auto py-2.5 text-xs">
          <option value="">All sources</option>
          {['OFFICIAL', 'EDUCATIONAL', 'COMMUNITY', 'INGESTED'].map((t) => <option key={t} value={t}>{t}</option>)}
        </select>
      </div>

      {isLoading ? (
        <Loading label="Loading resources…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.length === 0 ? (
        <EmptyState icon={<Library className="h-6 w-6" />} title="No resources found" description="Try clearing the subject or source filter." />
      ) : (
        <>
          <p className="mb-3 text-xs text-slate-500">{data.length} resources</p>
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            {data.map((r) => (
              <article key={r.id} className="card card-hover flex flex-col p-5">
                <div className="mb-2 flex flex-wrap items-center gap-1.5">
                  <span className={`badge ${SOURCE_STYLES[r.sourceType] ?? 'bg-slate-500/10 text-slate-500'}`}>{r.sourceType}</span>
                  {r.verified && <span className="badge bg-emerald-500/10 text-emerald-600">Verified</span>}
                  {r.topicLabel && <Tag>{r.topicLabel}</Tag>}
                </div>
                <h3 className="text-sm font-bold leading-snug">{r.title}</h3>
                <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
                  {[r.publisher, r.author, r.publicationDate].filter(Boolean).join(' · ') || 'Curated resource'}
                </p>
                {subjectName(r.subjectId) && <p className="mt-1 text-[11px] font-medium text-indigo-500">{subjectName(r.subjectId)}</p>}
                {r.summary && <p className="mt-2.5 line-clamp-4 flex-1 text-xs leading-5 text-slate-600 dark:text-slate-300">{r.summary}</p>}
                {r.attribution && <p className="mt-2 text-[10px] text-slate-400">{r.attribution}</p>}
                <a
                  href={r.url}
                  target="_blank"
                  rel="noreferrer noopener"
                  className="mt-4 inline-flex items-center gap-1.5 text-xs font-semibold text-indigo-600 hover:text-indigo-500 dark:text-indigo-400"
                >
                  Open resource <ExternalLink className="h-3.5 w-3.5" />
                </a>
              </article>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
