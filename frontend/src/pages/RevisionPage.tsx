import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { CalendarClock, CheckCircle2, Clock, ListChecks, RotateCcw, AlertTriangle } from 'lucide-react';
import { api } from '../services/api';
import type { RevisionDueItem, RevisionStats } from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, StatCard, StatusBadge, Toast } from '../components/ui';

interface UpcomingDay {
  date: string;
  count: number;
  items: RevisionDueItem[];
}

export default function RevisionPage() {
  const queryClient = useQueryClient();
  const [active, setActive] = useState<RevisionDueItem | null>(null);
  const [rating, setRating] = useState(0);
  const [confidence, setConfidence] = useState(3);
  const [answerText, setAnswerText] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const { data: stats, isLoading: statsLoading, error, refetch } = useQuery({
    queryKey: ['revision-stats'],
    queryFn: () => api<RevisionStats>('/api/revision/stats'),
  });

  const { data: due = [], refetch: refetchDue } = useQuery({
    queryKey: ['revision-due'],
    queryFn: () => api<RevisionDueItem[]>('/api/revision/due', { params: { limit: 50 } }),
  });

  const { data: upcoming = [] } = useQuery({
    queryKey: ['revision-upcoming'],
    queryFn: () => api<UpcomingDay[]>('/api/revision/upcoming', { params: { days: 14 } }),
  });

  if (statsLoading) return <Loading label="Loading revision queue…" />;
  if (error || !stats) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const openReview = (item: RevisionDueItem) => {
    setActive(item);
    setRating(0);
    setConfidence(3);
    setAnswerText('');
  };

  const submitReview = async () => {
    if (!active) return;
    if (!rating) {
      setToast({ message: 'Choose a recall rating from 1 to 5.', tone: 'error' });
      return;
    }
    setSubmitting(true);
    try {
      await api(`/api/revision/${active.questionId}/review`, {
        method: 'POST',
        body: { rating, confidence, answerText: answerText || null, timeSpentSeconds: 60 },
      });
      setToast({ message: 'Review recorded. The next interval has been scheduled.', tone: 'success' });
      setActive(null);
      queryClient.invalidateQueries({ queryKey: ['revision-stats'] });
      queryClient.invalidateQueries({ queryKey: ['revision-due'] });
      queryClient.invalidateQueries({ queryKey: ['revision-upcoming'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      refetchDue();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div>
      <PageHeader
        eyebrow="Study Plan"
        title="Revision Queue"
        subtitle="Spaced repetition (SM-2 style) schedules each question from your self-ratings: weak recalls come back in hours, mastered concepts stretch out over weeks."
      />

      {toast && <div className="mb-4"><Toast message={toast.message} tone={toast.tone} /></div>}

      <div className="mb-5 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-6">
        <StatCard label="Due now" value={stats.dueNow} icon={<Clock className="h-5 w-5" />} accent="amber" />
        <StatCard label="Overdue" value={stats.overdue} icon={<AlertTriangle className="h-5 w-5" />} accent="rose" />
        <StatCard label="Tracked" value={stats.tracked} icon={<ListChecks className="h-5 w-5" />} />
        <StatCard label="Mastered" value={stats.mastered} icon={<CheckCircle2 className="h-5 w-5" />} accent="emerald" />
        <StatCard label="Needs revision" value={stats.needsRevision} icon={<RotateCcw className="h-5 w-5" />} accent="amber" />
        <StatCard label="Reviewed (7d)" value={stats.reviewedLast7Days} icon={<CalendarClock className="h-5 w-5" />} accent="sky" />
      </div>

      <div className="grid gap-5 lg:grid-cols-[1fr_340px]">
        <div>
          <h2 className="mb-3 text-sm font-bold">Due for review ({due.length})</h2>
          {due.length === 0 ? (
            <EmptyState
              icon={<CheckCircle2 className="h-6 w-6" />}
              title="Nothing due right now"
              description="Practice or review questions to add them to the queue. New attempts schedule their first review automatically."
              action={<Link to="/questions" className="btn-primary mt-2">Practice questions</Link>}
            />
          ) : (
            <div className="space-y-3">
              {due.map((item) => (
                <div key={item.questionId} className="card flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0">
                    <div className="mb-1.5 flex flex-wrap items-center gap-2">
                      {item.overdue && <span className="badge bg-rose-500/10 text-rose-600">Overdue{item.overdueDays ? ` ${item.overdueDays}d` : ''}</span>}
                      <DifficultyBadge value={item.difficulty} />
                      <StatusBadge value={item.status} />
                    </div>
                    <Link to={`/questions/${item.slug}`} className="text-sm font-semibold hover:text-indigo-500">{item.title}</Link>
                    <p className="mt-0.5 text-xs text-slate-500">{item.subjectTitle}{item.nextReviewAt ? ` · due ${new Date(item.nextReviewAt).toLocaleString()}` : ''}</p>
                  </div>
                  <button onClick={() => openReview(item)} className="btn-primary shrink-0 px-3 py-2 text-xs">
                    {active?.questionId === item.questionId ? 'Reviewing…' : 'Review now'}
                  </button>
                </div>
              ))}
            </div>
          )}
        </div>

        <aside className="space-y-5">
          {active && (
            <div className="card border-indigo-300 p-5 dark:border-indigo-500/40">
              <h2 className="mb-1 text-sm font-bold">Review question</h2>
              <p className="mb-3 text-xs font-medium text-indigo-600 dark:text-indigo-300">{active.title}</p>
              <p className="mb-3 text-[11px] leading-5 text-slate-500 dark:text-slate-400">Answer from memory first, then rate how well you recalled it.</p>
              <label className="label">Recall rating</label>
              <div className="mb-3 flex gap-1">
                {[1, 2, 3, 4, 5].map((n) => (
                  <button key={n} onClick={() => setRating(n)} className={`flex-1 rounded-lg border py-2 text-xs font-bold transition ${rating === n ? 'border-indigo-500 bg-indigo-500 text-white' : 'border-slate-200 text-slate-500 hover:border-indigo-300 dark:border-white/10'}`}>{n}</button>
                ))}
              </div>
              <label className="label" htmlFor="rev-conf">Confidence: {confidence}/5</label>
              <input id="rev-conf" type="range" min={1} max={5} value={confidence} onChange={(e) => setConfidence(Number(e.target.value))} className="mb-3 w-full accent-indigo-600" />
              <label className="label" htmlFor="rev-answer">What you recalled (optional)</label>
              <textarea id="rev-answer" rows={3} value={answerText} onChange={(e) => setAnswerText(e.target.value)} className="input mb-3 resize-none text-xs" placeholder="Briefly note key points…" />
              <div className="flex gap-2">
                <button onClick={submitReview} disabled={submitting} className="btn-primary flex-1 text-xs">{submitting ? 'Saving…' : 'Submit review'}</button>
                <button onClick={() => setActive(null)} className="btn-secondary text-xs">Cancel</button>
              </div>
              <Link to={`/questions/${active.slug}`} target="_blank" className="mt-2 block text-center text-[11px] font-semibold text-indigo-500 hover:underline">Open full question in a new tab</Link>
            </div>
          )}

          <div className="card p-5">
            <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><CalendarClock className="h-4 w-4 text-indigo-500" /> Upcoming 14 days</h2>
            {upcoming.length === 0 ? (
              <p className="text-xs text-slate-500 dark:text-slate-400">No future reviews scheduled yet.</p>
            ) : (
              <ul className="space-y-2">
                {upcoming.map((day) => (
                  <li key={day.date} className="flex items-center justify-between rounded-xl bg-slate-50 px-3 py-2.5 text-xs dark:bg-white/[0.03]">
                    <span className="font-medium">{new Date(day.date).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}</span>
                    <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{day.count} due</span>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="card p-5">
            <h2 className="mb-2 text-sm font-bold">How intervals work</h2>
            <ul className="space-y-2 text-[11px] leading-5 text-slate-500 dark:text-slate-400">
              <li><span className="font-semibold text-slate-700 dark:text-slate-200">Rating 1–2:</span> reset and retry in 4 hours or 1 day.</li>
              <li><span className="font-semibold text-slate-700 dark:text-slate-200">Rating 3:</span> learning, 2-day review.</li>
              <li><span className="font-semibold text-slate-700 dark:text-slate-200">Rating 4–5:</span> intervals grow by your ease factor (6d, then ~15d+).</li>
            </ul>
          </div>
        </aside>
      </div>
    </div>
  );
}
