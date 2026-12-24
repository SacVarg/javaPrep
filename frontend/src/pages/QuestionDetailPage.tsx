import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  ArrowLeft, ArrowRight, Bookmark, CheckCircle2, ChevronDown, ChevronUp, Clock, ExternalLink, Lightbulb,
  MessageCircleQuestion, NotebookPen, Save, Sparkles, Star,
} from 'lucide-react';
import { api } from '../services/api';
import type { ProgressDto, QuestionDetail } from '../types/api';
import { DifficultyBadge, ErrorState, Loading, ProgressBar, RichText, StatusBadge, Tag, Toast } from '../components/ui';

const RATING_LABELS: Record<number, string> = {
  1: 'Blank — could not answer',
  2: 'Shaky — missed key points',
  3: 'Okay — got the core idea',
  4: 'Strong — clear and complete',
  5: 'Excellent — interview ready',
};

export default function QuestionDetailPage() {
  const { idOrSlug = '' } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [note, setNote] = useState('');
  const [noteSaved, setNoteSaved] = useState('');
  const [rating, setRating] = useState(0);
  const [confidence, setConfidence] = useState(3);
  const [answerText, setAnswerText] = useState('');
  const [openFollowUp, setOpenFollowUp] = useState<number | null>(0);
  const [submitting, setSubmitting] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);
  const [startedAt] = useState(Date.now());

  const { data: q, isLoading, error, refetch } = useQuery({
    queryKey: ['question', idOrSlug],
    queryFn: () => api<QuestionDetail>(`/api/questions/${idOrSlug}`),
  });

  const { data: adjacent } = useQuery({
    queryKey: ['adjacent', q?.id],
    queryFn: () => api<{ previousId?: number; previousSlug?: string; nextId?: number; nextSlug?: string }>(`/api/questions/${idOrSlug}/adjacent`),
    enabled: !!q,
  });

  useEffect(() => {
    if (q) {
      setNote(q.note ?? '');
      setRating(0);
      setAnswerText('');
      setOpenFollowUp(0);
    }
  }, [q?.id]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading question…" />;
  if (error || !q) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['question', idOrSlug] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
    queryClient.invalidateQueries({ queryKey: ['questions'] });
  };

  const toggleBookmark = async () => {
    await api(q.bookmarked ? `/api/bookmarks/QUESTION/${q.id}` : '/api/bookmarks', {
      method: q.bookmarked ? 'DELETE' : 'POST',
      body: q.bookmarked ? undefined : { entityType: 'QUESTION', entityId: q.id },
    });
    refresh();
  };

  const saveNote = async () => {
    if (!note.trim()) {
      await api(`/api/notes/QUESTION/${q.id}`, { method: 'DELETE' });
      setNoteSaved('Note cleared');
    } else {
      await api('/api/notes', { method: 'PUT', body: { entityType: 'QUESTION', entityId: q.id, content: note } });
      setNoteSaved('Note saved');
    }
    setTimeout(() => setNoteSaved(''), 2200);
    refresh();
  };

  const submitAttempt = async () => {
    if (!rating) {
      setToast({ message: 'Pick a self-rating from 1 to 5 first.', tone: 'error' });
      return;
    }
    setSubmitting(true);
    try {
      const seconds = Math.min(7200, Math.round((Date.now() - startedAt) / 1000));
      const progress = await api<ProgressDto>(`/api/questions/${q.id}/attempt`, {
        method: 'POST',
        body: { rating, confidence, answerText: answerText || null, timeSpentSeconds: seconds },
      });
      setToast({ message: `Attempt recorded — status is now ${progress.status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
      setRating(0);
      setAnswerText('');
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  const markStatus = async (status: string) => {
    try {
      await api(`/api/questions/${q.id}/progress`, { method: 'PUT', body: { status, confidence } });
      setToast({ message: `Marked as ${status.replace('_', ' ').toLowerCase()}.`, tone: 'success' });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  return (
    <div className="mx-auto max-w-5xl">
      <div className="mb-4 flex items-center justify-between gap-3">
        <Link to={`/questions?subject=${q.subjectSlug}`} className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> {q.subjectTitle}
        </Link>
        <div className="flex flex-wrap items-center gap-2">
          <button onClick={toggleBookmark} className={`btn-secondary px-3 py-2 text-xs ${q.bookmarked ? 'text-amber-500' : ''}`}>
            <Bookmark className="h-3.5 w-3.5" fill={q.bookmarked ? 'currentColor' : 'none'} /> {q.bookmarked ? 'Bookmarked' : 'Bookmark'}
          </button>
          <button onClick={() => markStatus(q.progress.status === 'MASTERED' ? 'NEEDS_REVISION' : 'MASTERED')} className="btn-primary px-3 py-2 text-xs" title={q.progress.status === 'MASTERED' ? 'Mark this question for revision' : 'Mark this question completed'}>
            {q.progress.status === 'MASTERED' ? <><Clock className="h-3.5 w-3.5" /> Mark for revision</> : <><CheckCircle2 className="h-3.5 w-3.5" /> Mark completed</>}
          </button>
        </div>
      </div>

      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}

      <div className="card p-6 sm:p-7">
        <div className="mb-3 flex flex-wrap items-center gap-2">
          <DifficultyBadge value={q.difficulty} />
          <StatusBadge value={q.progress.status} />
          <Tag>{q.questionType}</Tag>
          <Tag>{q.experienceLevel}</Tag>
          {q.frequentlyAsked && <span className="badge bg-rose-500/10 text-rose-600"><Sparkles className="h-3 w-3" /> Frequently asked</span>}
          {q.javaVersion && <Tag>Java {q.javaVersion}</Tag>}
          {q.springVersion && <Tag>Spring {q.springVersion}</Tag>}
        </div>
        <h1 className="text-xl font-bold leading-snug tracking-tight sm:text-2xl">{q.title}</h1>
        <div className="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-500 dark:text-slate-400">
          <Link to={`/subjects/${q.subjectSlug}`} className="font-semibold text-indigo-500 hover:underline">{q.subjectTitle}</Link>
          {q.topicTitle && <><span>·</span><span>{q.topicTitle}</span></>}
          {q.subtopicTitle && <><span>·</span><span>{q.subtopicTitle}</span></>}
        </div>
        <div className="mt-3 flex flex-wrap gap-1.5">
          {q.tags.map((t) => <Tag key={t}>#{t}</Tag>)}
        </div>
      </div>

      <div className="mt-5 grid gap-5 lg:grid-cols-[1fr_300px]">
        <div className="space-y-5">
          <div className="card p-5 sm:p-6">
            <div className="mb-4 flex items-center gap-2">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Sparkles className="h-4 w-4 text-indigo-500" /> Interview-ready answers</h2>
            </div>
            <div className="space-y-4">
              <section>
                <h3 className="mb-2 text-xs font-bold uppercase tracking-wide text-indigo-500">Short answer</h3>
                <div className="rounded-xl border border-slate-100 bg-slate-50/70 p-4 dark:border-white/[0.05] dark:bg-white/[0.02]">
                  <RichText text={q.answers.quick} />
                </div>
              </section>
              <section>
                <h3 className="mb-2 text-xs font-bold uppercase tracking-wide text-indigo-500">Detailed technical explanation</h3>
                <div className="rounded-xl border border-slate-100 bg-slate-50/70 p-4 dark:border-white/[0.05] dark:bg-white/[0.02]">
                  <RichText text={q.answers.detailed} />
                </div>
              </section>
              <section>
                <h3 className="mb-2 text-xs font-bold uppercase tracking-wide text-indigo-500">Real-world answer</h3>
                <div className="rounded-xl border border-slate-100 bg-slate-50/70 p-4 dark:border-white/[0.05] dark:bg-white/[0.02]">
                  <RichText text={q.answers.realWorld} />
                </div>
              </section>
            </div>
            <div className="mt-4 flex items-start gap-2 text-[11px] text-slate-400">
              <Lightbulb className="mt-0.5 h-3.5 w-3.5 shrink-0" />
              Read the short answer first, then the depth and real-world trade-offs. Mark the question completed or for revision once you can explain it in your own words.
            </div>
          </div>

          {(q.practicalExample || q.codeExample) && (
            <div className="card p-5 sm:p-6">
              <h2 className="mb-3 text-sm font-bold">Practical example</h2>
              {q.practicalExample && <RichText text={q.practicalExample} />}
              {q.codeExample && (
                <pre className="scrollbar-thin mt-3 overflow-x-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
                  <code>{q.codeExample}</code>
                </pre>
              )}
            </div>
          )}

          {(q.commonMistakes || q.interviewerExpectations) && (
            <div className="grid gap-5 md:grid-cols-2">
              {q.commonMistakes && (
                <div className="card border-rose-200/60 p-5 dark:border-rose-500/15">
                  <h2 className="mb-2 text-sm font-bold text-rose-600 dark:text-rose-400">Common mistakes</h2>
                  <RichText text={q.commonMistakes} />
                </div>
              )}
              {q.interviewerExpectations && (
                <div className="card border-emerald-200/60 p-5 dark:border-emerald-500/15">
                  <h2 className="mb-2 text-sm font-bold text-emerald-600 dark:text-emerald-400">What interviewers expect</h2>
                  <RichText text={q.interviewerExpectations} />
                </div>
              )}
            </div>
          )}

          {q.followUps.length > 0 && (
            <div className="card p-5 sm:p-6">
              <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><MessageCircleQuestion className="h-4 w-4 text-indigo-500" /> Follow-up questions</h2>
              <div className="divide-y divide-slate-100 dark:divide-white/[0.05]">
                {q.followUps.map((f, i) => (
                  <div key={i} className="py-3 first:pt-0 last:pb-0">
                    <button onClick={() => setOpenFollowUp(openFollowUp === i ? null : i)} className="flex w-full items-start justify-between gap-3 text-left text-sm font-semibold">
                      <span>{i + 1}. {f.prompt}</span>
                      {openFollowUp === i ? <ChevronUp className="mt-0.5 h-4 w-4 shrink-0 text-slate-400" /> : <ChevronDown className="mt-0.5 h-4 w-4 shrink-0 text-slate-400" />}
                    </button>
                    {openFollowUp === i && <div className="mt-2 rounded-xl bg-slate-50 p-3.5 dark:bg-white/[0.03]"><RichText text={f.answer} /></div>}
                  </div>
                ))}
              </div>
            </div>
          )}

          {(q.related.length > 0 || q.references.length > 0) && (
            <div className="grid gap-5 md:grid-cols-2">
              {q.related.length > 0 && (
                <div className="card p-5">
                  <h2 className="mb-3 text-sm font-bold">Related questions</h2>
                  <ul className="space-y-2">
                    {q.related.map((r) => (
                      <li key={r.id}>
                        <Link to={`/questions/${r.slug}`} className="flex items-center justify-between gap-2 rounded-lg px-2 py-1.5 text-xs font-medium hover:bg-slate-50 hover:text-indigo-500 dark:hover:bg-white/[0.04]">
                          <span>{r.title}</span>
                          <DifficultyBadge value={r.difficulty} />
                        </Link>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
              {q.references.length > 0 && (
                <div className="card p-5">
                  <h2 className="mb-3 text-sm font-bold">References</h2>
                  <ul className="space-y-2">
                    {q.references.map((r, i) => (
                      <li key={i}>
                        <a href={r.url} target="_blank" rel="noreferrer noopener" className="flex items-start gap-2 rounded-lg px-2 py-1.5 text-xs font-medium text-indigo-600 hover:bg-indigo-50 dark:text-indigo-400 dark:hover:bg-indigo-500/10">
                          <ExternalLink className="mt-0.5 h-3.5 w-3.5 shrink-0" /> <span>{r.title}</span>
                        </a>
                      </li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          )}
        </div>

        <aside className="space-y-5">
          <div className="card p-5">
            <h2 className="mb-3 text-sm font-bold">Your progress</h2>
            <div className="space-y-3 text-xs">
              <div>
                <div className="mb-2 flex justify-between text-slate-500"><span>Status</span><StatusBadge value={q.progress.status} /></div>
                <div className="grid grid-cols-2 gap-1.5">
                  <button onClick={() => markStatus('MASTERED')} className={`rounded-lg border px-2 py-2 text-[10px] font-semibold transition ${q.progress.status === 'MASTERED' ? 'border-emerald-400 bg-emerald-500/10 text-emerald-600' : 'border-slate-200 text-slate-500 hover:border-emerald-300 hover:text-emerald-600 dark:border-white/10 dark:text-slate-400'}`}>
                    Completed
                  </button>
                  <button onClick={() => markStatus('NEEDS_REVISION')} className={`rounded-lg border px-2 py-2 text-[10px] font-semibold transition ${q.progress.status === 'NEEDS_REVISION' ? 'border-orange-400 bg-orange-500/10 text-orange-600' : 'border-slate-200 text-slate-500 hover:border-orange-300 hover:text-orange-600 dark:border-white/10 dark:text-slate-400'}`}>
                    Needs revision
                  </button>
                  <button onClick={() => markStatus('LEARNING')} className={`rounded-lg border px-2 py-2 text-[10px] font-semibold transition ${q.progress.status === 'LEARNING' ? 'border-sky-400 bg-sky-500/10 text-sky-600' : 'border-slate-200 text-slate-500 hover:border-sky-300 hover:text-sky-600 dark:border-white/10 dark:text-slate-400'}`}>
                    Learning
                  </button>
                  <button onClick={() => markStatus('NOT_STARTED')} className="rounded-lg border border-slate-200 px-2 py-2 text-[10px] font-semibold text-slate-500 transition hover:border-slate-400 dark:border-white/10 dark:text-slate-400">
                    Reset
                  </button>
                </div>
              </div>
              <div className="grid grid-cols-2 gap-2 text-slate-500 dark:text-slate-400">
                <div className="rounded-lg bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-[10px] uppercase">Attempts</p><p className="mt-0.5 text-base font-bold text-slate-900 dark:text-white">{q.progress.attemptsCount}</p></div>
                <div className="rounded-lg bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-[10px] uppercase">Correct</p><p className="mt-0.5 text-base font-bold text-slate-900 dark:text-white">{q.progress.correctCount}</p></div>
                <div className="rounded-lg bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-[10px] uppercase">Interval</p><p className="mt-0.5 text-base font-bold text-slate-900 dark:text-white">{q.progress.intervalDays}d</p></div>
                <div className="rounded-lg bg-slate-50 p-2.5 dark:bg-white/[0.03]"><p className="text-[10px] uppercase">Ease</p><p className="mt-0.5 text-base font-bold text-slate-900 dark:text-white">{q.progress.easeFactor.toFixed(2)}</p></div>
              </div>
              {q.progress.nextReviewAt && (
                <p className="flex items-center gap-1.5 text-[11px] text-slate-500">
                  <Clock className="h-3.5 w-3.5" /> Next review: {new Date(q.progress.nextReviewAt).toLocaleString()}
                </p>
              )}
              {q.progress.attemptsCount > 0 && <ProgressBar value={Math.min(100, (q.progress.correctCount / Math.max(1, q.progress.attemptsCount)) * 100)} />}
            </div>
          </div>

          <div className="card p-5">
            <h2 className="mb-1 text-sm font-bold">Practice & self-assess</h2>
            <p className="mb-3 text-[11px] leading-5 text-slate-500 dark:text-slate-400">Answer out loud or in writing, then rate yourself honestly. This drives your revision schedule.</p>
            <div className="mb-3">
              <label className="label">Self-rating</label>
              <div className="flex gap-1">
                {[1, 2, 3, 4, 5].map((n) => (
                  <button key={n} onClick={() => setRating(n)} className={`flex-1 rounded-lg border py-2 text-xs font-bold transition ${rating === n ? 'border-indigo-500 bg-indigo-500 text-white' : 'border-slate-200 text-slate-500 hover:border-indigo-300 dark:border-white/10'}`}>
                    {n}
                  </button>
                ))}
              </div>
              {rating > 0 && <p className="mt-1.5 text-[11px] font-medium text-indigo-500">{RATING_LABELS[rating]}</p>}
            </div>
            <div className="mb-3">
              <label className="label" htmlFor="confidence">Confidence: {confidence}/5</label>
              <input id="confidence" type="range" min={1} max={5} value={confidence} onChange={(e) => setConfidence(Number(e.target.value))} className="w-full accent-indigo-600" />
            </div>
            <div className="mb-3">
              <label className="label" htmlFor="answer">Your answer (optional)</label>
              <textarea id="answer" rows={3} value={answerText} onChange={(e) => setAnswerText(e.target.value)} className="input resize-none text-xs" placeholder="Draft your answer here before revealing the model…" />
            </div>
            <button onClick={submitAttempt} disabled={submitting} className="btn-primary w-full py-2.5 text-xs">
              <CheckCircle2 className="h-4 w-4" /> {submitting ? 'Recording…' : 'Record attempt'}
            </button>
          </div>

          <div className="card p-5">
            <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><NotebookPen className="h-4 w-4 text-indigo-500" /> Personal note</h2>
            <textarea rows={4} value={note} onChange={(e) => setNote(e.target.value)} className="input resize-none text-xs" placeholder="Your own explanation, gotchas, or a story from work…" />
            <div className="mt-2 flex items-center gap-2">
              <button onClick={saveNote} className="btn-secondary px-3 py-2 text-xs"><Save className="h-3.5 w-3.5" /> Save note</button>
              {noteSaved && <span className="text-[11px] font-medium text-emerald-500">{noteSaved}</span>}
            </div>
          </div>
        </aside>
      </div>

      {(adjacent?.previousId || adjacent?.nextId) && (
        <div className="mt-6 flex items-center justify-between gap-3">
          <button disabled={!adjacent?.previousId} onClick={() => adjacent?.previousSlug && navigate(`/questions/${adjacent.previousSlug}`)} className="btn-secondary text-xs">
            <ArrowLeft className="h-3.5 w-3.5" /> Previous question
          </button>
          <button disabled={!adjacent?.nextId} onClick={() => adjacent?.nextSlug && navigate(`/questions/${adjacent.nextSlug}`)} className="btn-secondary text-xs">
            Next question <ArrowRight className="h-3.5 w-3.5" />
          </button>
        </div>
      )}
    </div>
  );
}
