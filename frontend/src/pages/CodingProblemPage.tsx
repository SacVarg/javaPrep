import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft, Bookmark, CheckCircle2, ChevronDown, ChevronUp, Clock, Code2, Eye, EyeOff,
  Lightbulb, RotateCcw, Save, XCircle,
} from 'lucide-react';
import CodeEditor from '../components/CodeEditor';
import { api } from '../services/api';
import type { CodingAttemptResult, CodingProblemDetail } from '../types/api';
import { DifficultyBadge, ErrorState, InfoHint, Loading, ProgressBar, RichText, StatusBadge, Tag, Toast } from '../components/ui';
import { useTheme } from '../context/ThemeContext';

export default function CodingProblemPage() {
  const { slug = '' } = useParams();
  const { theme } = useTheme();
  const queryClient = useQueryClient();
  const [code, setCode] = useState('');
  const [notes, setNotes] = useState('');
  const [openHints, setOpenHints] = useState(false);
  const [revealedHints, setRevealedHints] = useState(0);
  const [showSolution, setShowSolution] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [startedAt] = useState(Date.now());
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const draftKey = `academy_code_${slug}`;

  const { data: p, isLoading, error, refetch } = useQuery({
    queryKey: ['coding-problem', slug],
    queryFn: () => api<CodingProblemDetail>(`/api/coding/problems/${slug}`, { params: { includeSolution: false } }),
    enabled: !!slug,
  });

  const {
    data: solutionDetail,
    isFetching: solutionLoading,
    error: solutionError,
    refetch: refetchSolution,
  } = useQuery({
    queryKey: ['coding-problem-solution', slug],
    queryFn: () => api<CodingProblemDetail>(`/api/coding/problems/${slug}`, { params: { includeSolution: true } }),
    enabled: !!slug && showSolution,
  });

  useEffect(() => {
    if (p) {
      setCode(localStorage.getItem(draftKey) ?? p.starterCode ?? '');
      setNotes(p.note ?? '');
    }
  }, [p?.id]);

  useEffect(() => {
    setShowSolution(false);
    setRevealedHints(0);
    setOpenHints(false);
  }, [slug]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading problem…" />;
  if (error || !p) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['coding-problem', slug] });
    queryClient.invalidateQueries({ queryKey: ['coding-problem-solution', slug] });
    queryClient.invalidateQueries({ queryKey: ['coding-problems'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const submit = async (passed: boolean) => {
    setSubmitting(true);
    try {
      const seconds = Math.min(7200, Math.round((Date.now() - startedAt) / 1000));
      await api<CodingAttemptResult>(`/api/coding/problems/${slug}/attempts`, {
        method: 'POST',
        body: { code, selfReportedPassed: passed, notes, timeSpentSeconds: seconds },
      });
      if (passed) localStorage.removeItem(draftKey);
      setToast({
        message: passed ? 'Attempt saved — problem marked mastered.' : 'Attempt saved — keep iterating.',
        tone: 'success',
      });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  const toggleBookmark = async () => {
    try {
      await api(p.bookmarked ? `/api/bookmarks/CODING_PROBLEM/${p.id}` : '/api/bookmarks', {
        method: p.bookmarked ? 'DELETE' : 'POST',
        body: p.bookmarked ? undefined : { entityType: 'CODING_PROBLEM', entityId: p.id },
      });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  const resetCode = () => {
    const starter = p.starterCode ?? '';
    setCode(starter);
    localStorage.setItem(draftKey, starter);
  };

  const saveNotes = async () => {
    try {
      if (!notes.trim()) {
        await api(`/api/notes/CODING_PROBLEM/${p.id}`, { method: 'DELETE' });
      } else {
        await api('/api/notes', { method: 'PUT', body: { entityType: 'CODING_PROBLEM', entityId: p.id, content: notes } });
      }
      setToast({ message: 'Notes saved.', tone: 'success' });
      refresh();
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    }
  };

  const solutionSource = solutionDetail ?? p;
  const javaSolution = solutionSource.javaSolution;
  const optimizedSolution = solutionSource.optimizedSolution;

  return (
    <div>
      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast.message} tone={toast.tone} /></div>}

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Link to="/coding" className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-500 hover:text-indigo-500">
          <ArrowLeft className="h-3.5 w-3.5" /> Coding Practice
        </Link>
        <div className="flex items-center gap-2">
          <StatusBadge value={p.progress.status} />
          <button onClick={toggleBookmark} className={`btn-secondary px-3 py-2 text-xs ${p.bookmarked ? 'text-amber-500' : ''}`}>
            <Bookmark className="h-3.5 w-3.5" fill={p.bookmarked ? 'currentColor' : 'none'} /> {p.bookmarked ? 'Bookmarked' : 'Bookmark'}
          </button>
        </div>
      </div>

      <div className="mb-4">
        <div className="flex flex-wrap items-center gap-2">
          <h1 className="mr-2 text-2xl font-bold tracking-tight">{p.title}</h1>
          <DifficultyBadge value={p.difficulty} />
          <Tag>{p.topic}</Tag>
        </div>
        <div className="mt-2 flex flex-wrap gap-1.5">{p.tags.map((t) => <Tag key={t}>#{t}</Tag>)}</div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.1fr)_minmax(0,0.9fr)]">
        <div className="space-y-4">
          <div className="card p-5">
            <h2 className="mb-3 text-sm font-bold">Problem</h2>
            <RichText text={p.description} />
            {(p.inputFormat || p.outputFormat) && (
              <div className="mt-4 grid gap-3 sm:grid-cols-2">
                {p.inputFormat && <div><p className="label">Input</p><RichText text={p.inputFormat} /></div>}
                {p.outputFormat && <div><p className="label">Output</p><RichText text={p.outputFormat} /></div>}
              </div>
            )}
            {(p.exampleInput || p.exampleOutput) && (
              <div className="mt-4 rounded-xl border border-slate-200 bg-slate-50 p-3.5 dark:border-white/[0.06] dark:bg-white/[0.03]">
                <p className="mb-2 text-xs font-bold uppercase tracking-wide text-slate-500">Example</p>
                {p.exampleInput && <pre className="whitespace-pre-wrap text-xs leading-6"><span className="font-semibold text-slate-500">Input: </span>{p.exampleInput}</pre>}
                {p.exampleOutput && <pre className="whitespace-pre-wrap text-xs leading-6"><span className="font-semibold text-slate-500">Output: </span>{p.exampleOutput}</pre>}
              </div>
            )}
            {p.constraints && (
              <div className="mt-4">
                <p className="label">Constraints</p>
                <RichText text={p.constraints} />
              </div>
            )}
          </div>

          {p.testCases.length > 0 && (
            <div className="card p-5">
              <h2 className="mb-3 text-sm font-bold">Sample test cases</h2>
              <div className="space-y-2">
                {p.testCases.map((tc, i) => (
                  <div key={i} className="rounded-xl border border-slate-200 bg-slate-50 p-3.5 dark:border-white/[0.06] dark:bg-white/[0.03]">
                    <p className="text-xs"><span className="font-semibold text-slate-500">Input:</span> <span className="whitespace-pre-wrap font-mono">{tc.input}</span></p>
                    <p className="mt-1 text-xs"><span className="font-semibold text-slate-500">Expected:</span> <span className="whitespace-pre-wrap font-mono">{tc.expectedOutput}</span></p>
                    {tc.explanation && <p className="mt-1.5 text-xs text-slate-500 dark:text-slate-400">{tc.explanation}</p>}
                  </div>
                ))}
              </div>
            </div>
          )}

          <div className="card p-5">
            <button onClick={() => setOpenHints((v) => !v)} className="flex w-full items-center justify-between text-sm font-bold">
              <span className="flex items-center gap-2"><Lightbulb className="h-4 w-4 text-amber-500" /> Hints ({p.hints.length})</span>
              {openHints ? <ChevronUp className="h-4 w-4 text-slate-400" /> : <ChevronDown className="h-4 w-4 text-slate-400" />}
            </button>
            {openHints && (
              <div className="mt-3 space-y-2">
                {p.hints.slice(0, revealedHints).map((h, i) => (
                  <div key={i} className="rounded-xl bg-amber-500/10 p-3 text-xs leading-6 text-amber-900 dark:text-amber-200">
                    <span className="font-bold">Hint {i + 1}: </span>{h}
                  </div>
                ))}
                {revealedHints < p.hints.length ? (
                  <button onClick={() => setRevealedHints((n) => n + 1)} className="btn-secondary text-xs">
                    Reveal hint {revealedHints + 1} of {p.hints.length}
                  </button>
                ) : (
                  <p className="text-[11px] text-slate-400">All hints revealed. Try the approach before opening the solution.</p>
                )}
              </div>
            )}
          </div>

          <div className="card border-indigo-200/70 p-5 dark:border-indigo-500/20">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="flex items-center gap-2 text-sm font-bold"><Code2 className="h-4 w-4 text-indigo-500" /> Solution</h2>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Approach, complete Java code, complexity and edge cases.</p>
              </div>
              <button
                type="button"
                onClick={() => setShowSolution((v) => !v)}
                aria-expanded={showSolution}
                className="btn-secondary px-3 py-2 text-xs"
              >
                {showSolution ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                {showSolution ? 'Hide Solution' : 'View Solution'}
              </button>
            </div>

            {showSolution && (
              <div className="mt-4 space-y-4 border-t border-slate-200 pt-4 dark:border-white/[0.06]">
                {solutionError ? (
                  <ErrorState message={(solutionError as Error).message} onRetry={() => refetchSolution()} />
                ) : solutionLoading && !javaSolution ? (
                  <Loading label="Loading solution…" />
                ) : (
                  <>
                    {solutionSource.expectedApproach && (
                      <div>
                        <p className="label">Approach</p>
                        <RichText text={solutionSource.expectedApproach} />
                      </div>
                    )}
                    {javaSolution ? (
                      <div>
                        <p className="label">Java solution</p>
                        <pre className="scrollbar-thin mt-1.5 max-h-[520px] overflow-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
                          <code>{javaSolution}</code>
                        </pre>
                      </div>
                    ) : (
                      <p className="text-xs text-slate-500">No Java solution stored for this problem.</p>
                    )}
                    {optimizedSolution && optimizedSolution !== javaSolution && (
                      <div>
                        <p className="label">Optimization note</p>
                        <RichText text={optimizedSolution} />
                      </div>
                    )}
                    {solutionSource.explanation && (
                      <div>
                        <p className="label">Explanation</p>
                        <RichText text={solutionSource.explanation} />
                      </div>
                    )}
                    {(solutionSource.timeComplexity || solutionSource.spaceComplexity) && (
                      <div>
                        <p className="label">Complexity</p>
                        <div className="flex flex-wrap gap-2">
                          {solutionSource.timeComplexity && <Tag>Time: {solutionSource.timeComplexity}</Tag>}
                          {solutionSource.spaceComplexity && <Tag>Space: {solutionSource.spaceComplexity}</Tag>}
                        </div>
                      </div>
                    )}
                    {solutionSource.edgeCases.length > 0 && (
                      <div>
                        <p className="label">Edge cases</p>
                        <ul className="list-inside list-disc space-y-1 text-xs leading-6 text-slate-600 dark:text-slate-300">
                          {solutionSource.edgeCases.map((e, i) => <li key={i}>{e}</li>)}
                        </ul>
                      </div>
                    )}
                  </>
                )}
              </div>
            )}
          </div>
        </div>

        <div className="space-y-4">
          <div className="card overflow-hidden">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 px-4 py-3 dark:border-white/[0.06]">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Code2 className="h-4 w-4 text-indigo-500" /> Your Java Draft</h2>
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-[11px] text-slate-400">Draft saved locally</span>
                <button type="button" onClick={resetCode} className="btn-secondary px-2.5 py-1.5 text-xs">
                  <RotateCcw className="h-3.5 w-3.5" /> Reset Code
                </button>
              </div>
            </div>
            <CodeEditor
              height="460px"
              language="java"
              theme={theme === 'dark' ? 'vs-dark' : 'light'}
              value={code}
              onChange={(value) => {
                const next = value ?? '';
                setCode(next);
                localStorage.setItem(draftKey, next);
              }}
              options={{
                fontSize: 13,
                minimap: { enabled: false },
                scrollBeyondLastLine: false,
                padding: { top: 14, bottom: 14 },
                fontFamily: "'JetBrains Mono Variable', monospace",
                automaticLayout: true,
                tabSize: 4,
              }}
            />
          </div>

          <div className="card p-5">
            <h2 className="mb-3 flex items-center gap-2 text-sm font-bold">
              Record your attempt
              <InfoHint label="About attempts">
                Record what happened while you practiced. Marking the problem as solved updates your progress and revision schedule.
              </InfoHint>
            </h2>
            <div className="mb-3 rounded-xl border border-slate-200 bg-slate-50 p-3 text-[11px] leading-5 text-slate-500 dark:border-white/[0.06] dark:bg-white/[0.03] dark:text-slate-400">
              <p className="font-semibold">Attempts: {p.progress.attemptsCount} · Correct: {p.progress.correctCount}</p>
              {p.progress.nextReviewAt && (
                <p className="mt-1 flex items-center gap-1"><Clock className="h-3 w-3" /> Next review {new Date(p.progress.nextReviewAt).toLocaleDateString()}</p>
              )}
              {p.progress.intervalDays > 0 && <ProgressBar value={Math.min(100, p.progress.intervalDays * 5)} className="mt-2" />}
            </div>
            <div className="mb-3">
              <label className="label" htmlFor="notes">Approach notes</label>
              <textarea id="notes" rows={3} value={notes} onChange={(e) => setNotes(e.target.value)} className="input resize-none text-xs" placeholder="Time/space complexity, what you missed, what to remember…" />
              <button onClick={saveNotes} className="btn-secondary mt-2 px-3 py-2 text-xs"><Save className="h-3.5 w-3.5" /> Save notes</button>
            </div>
            <div className="flex flex-wrap gap-2">
              <button onClick={() => submit(true)} disabled={submitting} className="btn-primary flex-1 bg-emerald-600 shadow-emerald-600/20 hover:bg-emerald-500">
                <CheckCircle2 className="h-4 w-4" /> I solved it
              </button>
              <button onClick={() => submit(false)} disabled={submitting} className="btn-secondary flex-1">
                <XCircle className="h-4 w-4" /> Not yet
              </button>
            </div>
          </div>

          {p.note && (
            <div className="card p-4 text-xs text-slate-500 dark:text-slate-400">
              <p className="mb-1 font-semibold text-slate-700 dark:text-slate-200">Your last note</p>
              {p.note}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
