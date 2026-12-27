import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { Bookmark, BookOpen, Filter, Flame, Search, Star, X } from 'lucide-react';
import { api } from '../services/api';
import type { PageResponse, QuestionSummary, SubjectDetail, SubjectSummary } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, InfoHint, Loading, PageHeader, StatusBadge, Tag } from '../components/ui';

const DIFFICULTY_OPTIONS = [
  { value: 'EASY', label: 'Basic' },
  { value: 'MEDIUM', label: 'Intermediate' },
  { value: 'HARD', label: 'Advanced' },
  { value: 'EXPERT', label: 'Expert' },
];
const LEVELS = ['JUNIOR', 'MID', 'SENIOR', 'LEAD', 'ARCHITECT'];
const TYPES = ['CONCEPTUAL', 'SCENARIO', 'CODING', 'ARCHITECTURE', 'TROUBLESHOOTING'];
const STATUSES = ['NOT_STARTED', 'LEARNING', 'NEEDS_REVISION', 'MASTERED'];

export function QuestionRow({ q, onBookmark }: { q: QuestionSummary; onBookmark?: () => void }) {
  return (
    <div className="card card-hover flex items-start gap-4 p-4">
      <div className="min-w-0 flex-1">
        <div className="mb-1.5 flex flex-wrap items-center gap-2">
          <DifficultyBadge value={q.difficulty} />
          <StatusBadge value={q.status} />
          {q.frequentlyAsked && <span className="badge bg-rose-500/10 text-rose-600"><Flame className="h-3 w-3" /> Frequently asked</span>}
          <span className="text-[11px] font-medium text-slate-400">{q.questionType}</span>
          <span className="text-[11px] font-medium text-slate-400">· {q.experienceLevel}</span>
        </div>
        <Link to={`/questions/${q.slug}`} className="block text-sm font-semibold leading-6 hover:text-indigo-600 dark:hover:text-indigo-300 sm:text-[15px]">
          {q.title}
        </Link>
        <div className="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1 text-[11px] text-slate-500 dark:text-slate-400">
          <span className="font-medium text-indigo-500/90">{q.subjectTitle}</span>
          {q.topicTitle && <><span>·</span><span>{q.topicTitle}</span></>}
          {q.subtopicTitle && <><span>·</span><span>{q.subtopicTitle}</span></>}
          {q.tags.slice(0, 4).map((t) => <Tag key={t}>{t}</Tag>)}
        </div>
      </div>
      <button
        onClick={async (e) => {
          e.preventDefault();
          await api(q.bookmarked ? `/api/bookmarks/QUESTION/${q.id}` : '/api/bookmarks', {
            method: q.bookmarked ? 'DELETE' : 'POST',
            body: q.bookmarked ? undefined : { entityType: 'QUESTION', entityId: q.id },
          });
          onBookmark?.();
        }}
        className={`rounded-xl p-2 transition ${q.bookmarked ? 'text-amber-500 hover:bg-amber-500/10' : 'text-slate-400 hover:bg-slate-100 hover:text-slate-600 dark:hover:bg-white/[0.06]'}`}
        aria-label={q.bookmarked ? 'Remove bookmark' : 'Bookmark question'}
      >
        <Bookmark className="h-4 w-4" fill={q.bookmarked ? 'currentColor' : 'none'} />
      </button>
    </div>
  );
}

export default function QuestionsPage() {
  const [params, setParams] = useSearchParams();
  const queryClient = useQueryClient();
  const [searchInput, setSearchInput] = useState(params.get('search') ?? '');
  const [showFilters, setShowFilters] = useState(false);

  const page = Number(params.get('page') ?? '0');
  const subject = params.get('subject') ?? '';
  const difficulty = params.get('difficulty') ?? '';
  const experienceLevel = params.get('experienceLevel') ?? '';
  const type = params.get('type') ?? '';
  const status = params.get('status') ?? '';
  const bookmarked = params.get('bookmarked') ?? '';
  const frequentlyAsked = params.get('frequentlyAsked') ?? '';
  const scenario = params.get('scenario') ?? '';
  const sort = params.get('sort') ?? 'order';
  const topicId = params.get('topicId') ?? '';
  const subtopicId = params.get('subtopicId') ?? '';
  const search = params.get('search') ?? '';

  useEffect(() => {
    setSearchInput(params.get('search') ?? '');
  }, [params]);

  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  const { data: subjectDetail } = useQuery({
    queryKey: ['subject', subject],
    queryFn: () => api<SubjectDetail>(`/api/subjects/${subject}`),
    enabled: !!subject,
  });

  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['questions', params.toString()],
    queryFn: () =>
      api<PageResponse<QuestionSummary>>('/api/questions', {
        params: {
          page, size: 20, subject, difficulty, experienceLevel, type, status, bookmarked,
          frequentlyAsked, scenario, search, sort, topicId, subtopicId,
        },
      }),
  });

  const update = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    if (key !== 'page') next.delete('page');
    if (key === 'search') next.delete('topicId');
    setParams(next, { replace: true });
  };

  const clearFilters = () => {
    const next = new URLSearchParams();
    if (subject) next.set('subject', subject);
    setParams(next, { replace: true });
    setSearchInput('');
  };

  const activeFilterCount = [difficulty, experienceLevel, type, status, bookmarked, frequentlyAsked, scenario, topicId, subtopicId, search].filter(Boolean).length;
  const selectedTopic = subjectDetail?.topics.find((t) => String(t.id) === topicId);

  return (
    <div>
      <PageHeader
        eyebrow="Read & Practice"
        title="Question Bank"
        actions={
          <>
            <InfoHint label="About Question Bank">
              Interview-ready answers with technical depth, real-world examples, code and follow-ups. Filter by difficulty, frequently asked or scenario.
            </InfoHint>
            <button onClick={() => setShowFilters((v) => !v)} className="btn-secondary lg:hidden">
              <Filter className="h-4 w-4" /> Filters {activeFilterCount > 0 && `(${activeFilterCount})`}
            </button>
          </>
        }
      />

      <div className="mb-4 flex flex-col gap-3">
        <form
          onSubmit={(e) => {
            e.preventDefault();
            update('search', searchInput.trim());
          }}
          className="relative"
        >
          <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            placeholder="Search questions by title, tag or concept…"
            className="input py-3 pl-10 pr-24"
          />
          <button type="submit" className="btn-primary absolute right-1.5 top-1/2 -translate-y-1/2 px-3 py-1.5 text-xs">Search</button>
        </form>

        <div className="flex flex-wrap items-center gap-2">
          <select value={subject} onChange={(e) => {
            const n = new URLSearchParams(params);
            if (e.target.value) n.set('subject', e.target.value); else n.delete('subject');
            n.delete('topicId'); n.delete('subtopicId'); n.delete('page');
            setParams(n);
          }} className="input w-auto min-w-[180px] py-2 text-xs">
            <option value="">All subjects</option>
            {subjects.map((s) => <option key={s.slug} value={s.slug}>{s.title}</option>)}
          </select>
          {subjectDetail && (
            <select value={topicId} onChange={(e) => {
              const n = new URLSearchParams(params);
              if (e.target.value) n.set('topicId', e.target.value); else n.delete('topicId');
              n.delete('subtopicId'); n.delete('page');
              setParams(n);
            }} className="input w-auto py-2 text-xs">
              <option value="">All topics</option>
              {subjectDetail.topics.map((t) => <option key={t.id} value={t.id}>{t.title} ({t.questionCount})</option>)}
            </select>
          )}
          {selectedTopic && selectedTopic.subtopics.length > 0 && (
            <select value={subtopicId} onChange={(e) => update('subtopicId', e.target.value)} className="input w-auto py-2 text-xs">
              <option value="">All subtopics</option>
              {selectedTopic.subtopics.map((s) => <option key={s.id} value={s.id}>{s.title} ({s.questionCount ?? 0})</option>)}
            </select>
          )}
          <select value={sort} onChange={(e) => update('sort', e.target.value)} className="input w-auto py-2 text-xs">
            <option value="order">Curriculum order</option>
            <option value="difficulty">Difficulty</option>
            <option value="recent">Recently added</option>
          </select>
          {activeFilterCount > 0 && (
            <button onClick={clearFilters} className="btn-ghost px-3 py-2 text-xs">
              <X className="h-3.5 w-3.5" /> Clear filters
            </button>
          )}
          <span className="ml-auto text-xs text-slate-500">{data ? `${data.totalElements} questions` : ''}</span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {DIFFICULTY_OPTIONS.map((d) => (
            <button
              key={d.value}
              onClick={() => update('difficulty', difficulty === d.value ? '' : d.value)}
              className={`rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
                difficulty === d.value
                  ? 'border-indigo-400 bg-indigo-500/10 text-indigo-600 dark:text-indigo-300'
                  : 'border-slate-200 text-slate-500 hover:border-indigo-300 dark:border-white/10 dark:text-slate-300'
              }`}
            >
              {d.label}
            </button>
          ))}
          <span className="mx-1 h-4 w-px bg-slate-200 dark:bg-white/10" />
          <button
            onClick={() => update('frequentlyAsked', frequentlyAsked ? '' : 'true')}
            className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
              frequentlyAsked ? 'border-rose-400 bg-rose-500/10 text-rose-600' : 'border-slate-200 text-slate-500 hover:border-rose-300 dark:border-white/10 dark:text-slate-300'
            }`}
          >
            <Flame className="h-3.5 w-3.5" /> Frequently asked
          </button>
          <button
            onClick={() => update('scenario', scenario ? '' : 'true')}
            className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
              scenario ? 'border-violet-400 bg-violet-500/10 text-violet-600' : 'border-slate-200 text-slate-500 hover:border-violet-300 dark:border-white/10 dark:text-slate-300'
            }`}
          >
            <Star className="h-3.5 w-3.5" /> Scenario-based
          </button>
          <button
            onClick={() => update('bookmarked', bookmarked ? '' : 'true')}
            className={`inline-flex items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-semibold transition ${
              bookmarked ? 'border-amber-400 bg-amber-500/10 text-amber-600' : 'border-slate-200 text-slate-500 hover:border-amber-300 dark:border-white/10 dark:text-slate-300'
            }`}
          >
            <Bookmark className="h-3.5 w-3.5" fill={bookmarked ? 'currentColor' : 'none'} /> Bookmarked
          </button>
        </div>

        {showFilters && (
          <div className="card grid gap-3 p-4 sm:grid-cols-2 lg:hidden">
            <FilterSelect label="Experience" value={experienceLevel} onChange={(v) => update('experienceLevel', v)} options={LEVELS} />
            <FilterSelect label="Type" value={type} onChange={(v) => update('type', v)} options={TYPES} />
            <FilterSelect label="Status" value={status} onChange={(v) => update('status', v)} options={STATUSES} />
          </div>
        )}

        <div className="hidden flex-wrap gap-4 lg:flex">
          <FilterSelect label="Experience" value={experienceLevel} onChange={(v) => update('experienceLevel', v)} options={LEVELS} compact />
          <FilterSelect label="Type" value={type} onChange={(v) => update('type', v)} options={TYPES} compact />
          <FilterSelect label="Status" value={status} onChange={(v) => update('status', v)} options={STATUSES} compact />
        </div>
      </div>

      {isLoading ? (
        <Loading label="Loading questions…" />
      ) : error ? (
        <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
      ) : !data || data.content.length === 0 ? (
        <EmptyState
          icon={<BookOpen className="h-6 w-6" />}
          title="No questions match these filters"
          description="Try clearing filters or searching for a broader concept."
          action={<button onClick={clearFilters} className="btn-secondary mt-2">Clear filters</button>}
        />
      ) : (
        <>
          <div className="space-y-3">
            {data.content.map((q) => (
              <QuestionRow key={q.id} q={q} onBookmark={() => queryClient.invalidateQueries({ queryKey: ['questions'] })} />
            ))}
          </div>
          {data.totalPages > 1 && (
            <div className="mt-6 flex items-center justify-center gap-2">
              <button disabled={data.first} onClick={() => update('page', String(page - 1))} className="btn-secondary px-3 py-2 text-xs">Previous</button>
              <span className="px-3 text-xs text-slate-500">Page {data.page + 1} of {data.totalPages}</span>
              <button disabled={data.last} onClick={() => update('page', String(page + 1))} className="btn-secondary px-3 py-2 text-xs">Next</button>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function FilterSelect({ label, value, onChange, options, compact }: { label: string; value: string; onChange: (v: string) => void; options: string[]; compact?: boolean }) {
  return (
    <label className={compact ? 'inline-flex items-center gap-2' : 'block'}>
      {compact ? (
        <span className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">{label}</span>
      ) : (
        <span className="label">{label}</span>
      )}
      <select value={value} onChange={(e) => onChange(e.target.value)} className={`input py-2 text-xs ${compact ? 'w-auto' : ''}`}>
        <option value="">Any</option>
        {options.map((o) => <option key={o} value={o}>{o.replace('_', ' ')}</option>)}
      </select>
    </label>
  );
}
