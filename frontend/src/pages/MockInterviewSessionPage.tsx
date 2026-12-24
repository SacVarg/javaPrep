import { useEffect, useRef, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router-dom';
import {
  ArrowLeft, CheckCircle2, ChevronDown, ChevronUp, Clock, Flag, MessageSquare, Send, Sparkles, Target,
} from 'lucide-react';
import { api } from '../services/api';
import type { MockAnswer, MockInterviewDetail } from '../types/api';
import { DifficultyBadge, ErrorState, Loading, PageHeader, ProgressBar, Tag, Toast } from '../components/ui';

function ScoreBar({ label, value }: { label: string; value: number }) {
  return (
    <div>
      <div className="mb-1 flex justify-between text-[11px] text-slate-500 dark:text-slate-400">
        <span>{label}</span><span className="font-semibold tabular-nums">{Math.round(value)}</span>
      </div>
      <ProgressBar value={value} />
    </div>
  );
}

export default function MockInterviewSessionPage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [answerText, setAnswerText] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [expanded, setExpanded] = useState<number[]>([]);
  const [toast, setToast] = useState<string | null>(null);
  const [elapsed, setElapsed] = useState(0);
  const startedAt = useRef(Date.now());

  const { data: iv, isLoading, error, refetch } = useQuery({
    queryKey: ['mock-interview', id],
    queryFn: () => api<MockInterviewDetail>(`/api/mock-interviews/${id}`),
    enabled: !!id,
  });

  useEffect(() => {
    if (!iv || iv.status !== 'IN_PROGRESS') return;
    const timer = setInterval(() => setElapsed(Math.floor((Date.now() - startedAt.current) / 1000)), 1000);
    return () => clearInterval(timer);
  }, [iv?.status, iv?.currentQuestion?.mockQuestionId]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 3500);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading interview…" />;
  if (error || !iv) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const current = iv.currentQuestion;
  const inProgress = iv.status === 'IN_PROGRESS';

  const submit = async () => {
    if (!current || !answerText.trim()) return;
    setSubmitting(true);
    setToast(null);
    try {
      const res = await api<{ answer: MockAnswer; nextQuestion: typeof current; completed: boolean; totalScore?: number }>(
        `/api/mock-interviews/${iv.id}/questions/${current.mockQuestionId}/answer`,
        { method: 'POST', body: { answerText: answerText.trim() } },
      );
      setAnswerText('');
      startedAt.current = Date.now();
      setElapsed(0);
      setExpanded((e) => [...e, res.answer.sequence]);
      queryClient.invalidateQueries({ queryKey: ['mock-interview', id] });
      queryClient.invalidateQueries({ queryKey: ['mock-interviews'] });
      queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      if (res.completed) setToast('Interview completed — review your scores below.');
      await refetch();
    } catch (e) {
      setToast((e as Error).message);
    } finally {
      setSubmitting(false);
    }
  };

  const finish = async () => {
    if (!confirm('Finish this interview early? Unanswered questions will be skipped.')) return;
    try {
      await api(`/api/mock-interviews/${iv.id}/finish`, { method: 'POST' });
      queryClient.invalidateQueries({ queryKey: ['mock-interviews'] });
      await refetch();
    } catch (e) {
      setToast((e as Error).message);
    }
  };

  const fmt = (s: number) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

  return (
    <div className="mx-auto max-w-4xl">
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast} tone="error" /></div>}

      <div className="mb-4 flex items-center justify-between gap-3">
        <Link to="/mock-interviews" className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> Mock Interviews
        </Link>
        {inProgress && (
          <button onClick={finish} className="btn-secondary px-3 py-2 text-xs"><Flag className="h-3.5 w-3.5" /> Finish early</button>
        )}
      </div>

      <div className="card mb-5 p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div>
            <div className="mb-2 flex flex-wrap items-center gap-2">
              <span className="badge bg-indigo-500/10 text-indigo-600 dark:text-indigo-300">{iv.mode.replace(/_/g, ' ')}</span>
              <span className="badge bg-slate-100 text-slate-500 dark:bg-white/[0.05] dark:text-slate-400">{iv.evaluator === 'AI' ? 'AI evaluated' : 'Rule-based evaluation'}</span>
              <span className={`badge ${iv.status === 'COMPLETED' ? 'bg-emerald-500/10 text-emerald-600' : 'bg-sky-500/10 text-sky-600'}`}>{iv.status.replace('_', ' ')}</span>
            </div>
            <h1 className="text-xl font-bold tracking-tight sm:text-2xl">{iv.title}</h1>
            <p className="mt-1 text-xs text-slate-500">Question {Math.min(iv.answeredCount + 1, iv.questionCount)} of {iv.questionCount} · {new Date(iv.createdAt).toLocaleString()}</p>
          </div>
          <div className="flex items-center gap-4">
            {inProgress && (
              <div className="rounded-xl bg-slate-50 px-3.5 py-2.5 text-center dark:bg-white/[0.03]">
                <p className="flex items-center gap-1 text-[10px] uppercase tracking-wide text-slate-400"><Clock className="h-3 w-3" /> Time on question</p>
                <p className="mt-0.5 text-lg font-bold tabular-nums">{fmt(elapsed)}</p>
              </div>
            )}
            {iv.totalScore != null && (
              <div className="rounded-xl bg-indigo-500/10 px-4 py-2.5 text-center">
                <p className="text-[10px] uppercase tracking-wide text-indigo-500">Final score</p>
                <p className="text-2xl font-bold tabular-nums text-indigo-600 dark:text-indigo-300">{iv.totalScore.toFixed(1)}</p>
              </div>
            )}
          </div>
        </div>
        <ProgressBar value={(iv.answeredCount / Math.max(1, iv.questionCount)) * 100} className="mt-4" />
      </div>

      {inProgress && current && (
        <div className="card mb-5 border-indigo-200 p-5 dark:border-indigo-500/25 sm:p-6">
          <div className="mb-3 flex flex-wrap items-center gap-2">
            <span className="text-xs font-bold uppercase tracking-wide text-indigo-500">Question {current.sequence}</span>
            <DifficultyBadge value={current.difficulty} />
            {current.questionType && <Tag>{current.questionType}</Tag>}
            {current.experienceLevel && <Tag>{current.experienceLevel}</Tag>}
          </div>
          <h2 className="text-lg font-bold leading-snug">{current.title}</h2>
          <p className="mt-1.5 text-xs text-slate-500 dark:text-slate-400">
            {current.subject}{current.topic ? ` · ${current.topic}` : ''}{current.javaVersion ? ` · Java ${current.javaVersion}` : ''}{current.springVersion ? ` · Spring ${current.springVersion}` : ''}
          </p>

          <div className="mt-4">
            <label className="label" htmlFor="answer">Your answer</label>
            <textarea
              id="answer"
              rows={8}
              value={answerText}
              onChange={(e) => setAnswerText(e.target.value)}
              className="input resize-y text-sm leading-6"
              placeholder="Structure your answer: direct definition → mechanism under the hood → trade-offs → production example. Aim for 60–120 words."
            />
            <div className="mt-1.5 flex justify-between text-[11px] text-slate-400">
              <span>{answerText.trim().split(/\s+/).filter(Boolean).length} words</span>
              <span>{answerText.length}/8000 characters</span>
            </div>
          </div>
          <div className="mt-3 flex flex-wrap items-center gap-2">
            <button onClick={submit} disabled={submitting || !answerText.trim()} className="btn-primary">
              <Send className="h-4 w-4" /> {submitting ? 'Evaluating…' : 'Submit answer'}
            </button>
            <span className="text-[11px] text-slate-400">Evaluation is {iv.evaluator === 'AI' ? 'generated by the configured AI provider' : 'heuristic keyword/structure scoring, clearly labeled as such'}.</span>
          </div>
        </div>
      )}

      {iv.status !== 'IN_PROGRESS' && (
        <div className="card mb-5 border-emerald-200 bg-emerald-50/50 p-5 dark:border-emerald-500/20 dark:bg-emerald-500/[0.06] sm:p-6">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-emerald-500/15 text-emerald-500"><CheckCircle2 className="h-6 w-6" /></div>
            <div>
              <h2 className="text-base font-bold">{iv.status === 'COMPLETED' ? 'Interview complete' : 'Interview ended'}</h2>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {iv.answeredCount} of {iv.questionCount} questions answered
                {iv.totalScore != null ? ` · average score ${iv.totalScore.toFixed(1)}/100` : ''}. Practice attempts were added to your revision queue.
              </p>
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            <Link to="/mock-interviews" className="btn-primary"><MessageSquare className="h-4 w-4" /> Start another</Link>
            <Link to="/revision" className="btn-secondary"><Target className="h-4 w-4" /> Review weak answers</Link>
          </div>
        </div>
      )}

      {iv.answers.length > 0 && (
        <div>
          <h2 className="mb-3 text-sm font-bold">Answers & feedback</h2>
          <div className="space-y-3">
            {iv.answers.map((a) => {
              const isOpen = expanded.includes(a.sequence);
              return (
                <div key={a.sequence} className="card overflow-hidden">
                  <button
                    onClick={() => setExpanded((e) => (e.includes(a.sequence) ? e.filter((s) => s !== a.sequence) : [...e, a.sequence]))}
                    className="flex w-full items-center gap-4 p-4 text-left"
                  >
                    <div className={`flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-xs font-bold ${a.overallScore >= 70 ? 'bg-emerald-500/10 text-emerald-600' : a.overallScore >= 45 ? 'bg-amber-500/10 text-amber-600' : 'bg-rose-500/10 text-rose-600'}`}>
                      {a.overallScore.toFixed(0)}
                    </div>
                    <div className="min-w-0 flex-1">
                      <p className="text-xs font-semibold text-slate-500">Question {a.sequence}</p>
                      <p className="truncate text-sm font-bold">{a.questionTitle}</p>
                    </div>
                    {isOpen ? <ChevronUp className="h-4 w-4 shrink-0 text-slate-400" /> : <ChevronDown className="h-4 w-4 shrink-0 text-slate-400" />}
                  </button>
                  {isOpen && (
                    <div className="border-t border-slate-100 p-5 dark:border-white/[0.06]">
                      <div className="grid gap-5 md:grid-cols-2">
                        <div>
                          <p className="label">Your answer</p>
                          <p className="whitespace-pre-wrap rounded-xl bg-slate-50 p-3.5 text-xs leading-6 dark:bg-white/[0.03]">{a.answerText}</p>
                          <p className="mt-3 label">Scores</p>
                          <div className="space-y-2.5">
                            <ScoreBar label="Technical accuracy" value={a.scores.technicalAccuracy} />
                            <ScoreBar label="Depth" value={a.scores.depth} />
                            <ScoreBar label="Practical experience" value={a.scores.practicalExperience} />
                            <ScoreBar label="Problem solving" value={a.scores.problemSolving} />
                            <ScoreBar label="Communication" value={a.scores.communication} />
                          </div>
                        </div>
                        <div>
                          <p className="label">Feedback</p>
                          <p className="whitespace-pre-line rounded-xl bg-indigo-500/[0.06] p-3.5 text-xs leading-6 text-slate-700 dark:text-slate-300">{a.feedback}</p>
                          {a.missingConcepts.length > 0 && (
                            <>
                              <p className="mt-3 label">Concepts to add</p>
                              <div className="flex flex-wrap gap-1.5">{a.missingConcepts.map((c, i) => <Tag key={i}>{c}</Tag>)}</div>
                            </>
                          )}
                          {a.modelAnswer && (
                            <>
                              <p className="mt-3 label flex items-center gap-1"><Sparkles className="h-3 w-3" /> Reference answer</p>
                              <p className="max-h-64 overflow-auto whitespace-pre-line rounded-xl border border-slate-200 p-3.5 text-xs leading-6 text-slate-600 dark:border-white/10 dark:text-slate-400">{a.modelAnswer}</p>
                            </>
                          )}
                        </div>
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
