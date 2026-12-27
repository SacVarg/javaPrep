import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import CodeEditor from '../components/CodeEditor';
import { Link, useParams } from 'react-router-dom';
import {
  AlertTriangle, ArrowLeft, Bookmark, CheckCircle2, ChevronDown, ChevronUp, Clock, Code2, Eye,
  Lightbulb, Loader2, Play, RotateCcw, Save, Terminal, XCircle,
} from 'lucide-react';
import { api } from '../services/api';
import type { CodingAttemptResult, CodingProblemDetail, CodingRunResult } from '../types/api';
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
  const [selfPassed, setSelfPassed] = useState<boolean | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [runResult, setRunResult] = useState<CodingRunResult | null>(null);
  const [running, setRunning] = useState(false);
  const [runError, setRunError] = useState<string | null>(null);
  const [stdin, setStdin] = useState('');
  const [expectedOutput, setExpectedOutput] = useState('');
  const [customResult, setCustomResult] = useState<CodingRunResult | null>(null);
  const [customRunning, setCustomRunning] = useState(false);
  const [customError, setCustomError] = useState<string | null>(null);
  const [startedAt] = useState(Date.now());
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  const draftKey = `academy_code_${slug}`;

  const { data: p, isLoading, error, refetch } = useQuery({
    queryKey: ['coding-problem', slug, showSolution],
    queryFn: () => api<CodingProblemDetail>(`/api/coding/problems/${slug}`, { params: { includeSolution: showSolution } }),
    enabled: !!slug,
  });

  useEffect(() => {
    if (p) {
      setCode(localStorage.getItem(draftKey) ?? p.starterCode ?? '');
      setNotes(p.note ?? '');
      setRunResult(null);
      setRunError(null);
      setCustomResult(null);
      setCustomError(null);
      const firstCase = p.testCases[0];
      setStdin(firstCase?.input ?? p.exampleInput ?? '');
      setExpectedOutput(firstCase?.expectedOutput ?? p.exampleOutput ?? '');
    }
  }, [p?.id]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 2600);
    return () => clearTimeout(t);
  }, [toast]);

  if (isLoading) return <Loading label="Loading problem…" />;
  if (error || !p) return <ErrorState message={(error as Error)?.message} onRetry={() => refetch()} />;

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['coding-problem', slug] });
    queryClient.invalidateQueries({ queryKey: ['coding-problems'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const submit = async (passed: boolean | null) => {
    setSubmitting(true);
    try {
      const seconds = Math.min(7200, Math.round((Date.now() - startedAt) / 1000));
      const res = await api<CodingAttemptResult>(`/api/coding/problems/${slug}/attempts`, {
        method: 'POST',
        body: { code, selfReportedPassed: passed, notes, timeSpentSeconds: seconds },
      });
      if (passed === true) localStorage.removeItem(draftKey);
      setToast({
        message: passed === true ? 'Attempt saved — problem marked mastered.' : passed === false ? 'Attempt saved — keep iterating.' : 'Attempt saved.',
        tone: 'success',
      });
      setSelfPassed(null);
      refresh();
      void res;
    } catch (e) {
      setToast({ message: (e as Error).message, tone: 'error' });
    } finally {
      setSubmitting(false);
    }
  };

  const toggleBookmark = async () => {
    await api(p.bookmarked ? `/api/bookmarks/CODING_PROBLEM/${p.id}` : '/api/bookmarks', {
      method: p.bookmarked ? 'DELETE' : 'POST',
      body: p.bookmarked ? undefined : { entityType: 'CODING_PROBLEM', entityId: p.id },
    });
    refresh();
  };

  const resetCode = () => {
    if (!p) return;
    const starter = p.starterCode ?? '';
    setCode(starter);
    localStorage.setItem(draftKey, starter);
    setRunResult(null);
    setRunError(null);
    setCustomResult(null);
    setCustomError(null);
  };

  const useSampleInput = (sample: { input: string; expectedOutput: string }) => {
    setStdin(sample.input);
    setExpectedOutput(sample.expectedOutput);
    setCustomResult(null);
    setCustomError(null);
  };

  const runWithStdin = async () => {
    if (!p) return;
    setCustomRunning(true);
    setCustomError(null);
    try {
      const result = await api<CodingRunResult>(`/api/coding/problems/${p.slug}/run`, {
        method: 'POST',
        body: {
          code,
          stdin,
          expectedOutput: expectedOutput.trim().length > 0 ? expectedOutput : null,
        },
      });
      setCustomResult(result);
    } catch (err) {
      setCustomResult(null);
      setCustomError((err as Error).message);
    } finally {
      setCustomRunning(false);
    }
  };

  const runCode = async () => {
    if (!p) return;
    setRunning(true);
    setRunError(null);
    try {
      const result = await api<CodingRunResult>(`/api/coding/problems/${p.slug}/run`, {
        method: 'POST',
        body: { code },
      });
      setRunResult(result);
    } catch (err) {
      setRunResult(null);
      setRunError((err as Error).message);
    } finally {
      setRunning(false);
    }
  };

  const saveNotes = async () => {
    if (!notes.trim()) {
      await api(`/api/notes/CODING_PROBLEM/${p.id}`, { method: 'DELETE' });
    } else {
      await api('/api/notes', { method: 'PUT', body: { entityType: 'CODING_PROBLEM', entityId: p.id, content: notes } });
    }
    setToast({ message: 'Notes saved.', tone: 'success' });
    refresh();
  };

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

      <div className="grid gap-5 xl:grid-cols-2">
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
                    <p className="text-xs"><span className="font-semibold text-slate-500">Input:</span> <span className="font-mono">{tc.input}</span></p>
                    <p className="mt-1 text-xs"><span className="font-semibold text-slate-500">Expected:</span> <span className="font-mono">{tc.expectedOutput}</span></p>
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

          {(p.expectedApproach || p.explanation || p.timeComplexity || p.edgeCases.length > 0) && (
            <div className="card p-5">
              <h2 className="mb-3 text-sm font-bold">Approach & complexity</h2>
              {p.expectedApproach && <RichText text={p.expectedApproach} />}
              <div className="mt-3 flex flex-wrap gap-2">
                {p.timeComplexity && <Tag>Time: {p.timeComplexity}</Tag>}
                {p.spaceComplexity && <Tag>Space: {p.spaceComplexity}</Tag>}
              </div>
              {p.edgeCases.length > 0 && (
                <div className="mt-3">
                  <p className="label">Edge cases</p>
                  <ul className="list-inside list-disc space-y-1 text-xs leading-6 text-slate-600 dark:text-slate-300">
                    {p.edgeCases.map((e, i) => <li key={i}>{e}</li>)}
                  </ul>
                </div>
              )}
              {p.explanation && <div className="mt-3"><RichText text={p.explanation} /></div>}
            </div>
          )}

          <div className="card p-5">
            <div className="flex items-center justify-between gap-3">
              <h2 className="text-sm font-bold">Reference solution</h2>
              <button onClick={() => setShowSolution((v) => !v)} className="btn-secondary px-3 py-2 text-xs">
                <Eye className="h-3.5 w-3.5" /> {showSolution ? 'Hide solution' : 'Reveal solution'}
              </button>
            </div>
            {!showSolution ? null : p.javaSolution ? (
              <pre className="scrollbar-thin mt-3 max-h-[480px] overflow-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
                <code>{p.javaSolution}</code>
              </pre>
            ) : (
              <p className="mt-2 text-xs text-slate-500">No solution stored for this problem.</p>
            )}
          </div>
        </div>

        <div className="space-y-4">
          <div className="card overflow-hidden">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 px-4 py-3 dark:border-white/[0.06]">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Code2 className="h-4 w-4 text-indigo-500" /> Java Solution</h2>
              <div className="flex flex-wrap items-center gap-2">
                <span className="hidden items-center gap-1 text-[11px] text-slate-400 sm:flex"><Terminal className="h-3 w-3" /> Draft saved locally</span>
                <button type="button" onClick={resetCode} disabled={running} className="btn-secondary px-2.5 py-1.5 text-xs disabled:opacity-60">
                  <RotateCcw className="h-3.5 w-3.5" /> Reset Code
                </button>
                <button type="button" onClick={runCode} disabled={running} className="btn-primary px-3 py-1.5 text-xs disabled:opacity-60">
                  {running ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
                  {running ? 'Running…' : 'Run Code'}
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
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Terminal className="h-4 w-4 text-indigo-500" /> Custom input run</h2>
              <button type="button" onClick={runWithStdin} disabled={customRunning} className="btn-primary px-3 py-1.5 text-xs disabled:opacity-60">
                {customRunning ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
                {customRunning ? 'Running…' : 'Run with stdin'}
              </button>
            </div>
            {p.testCases.length > 0 && (
              <div className="mb-3 flex flex-wrap items-center gap-1.5">
                <span className="text-[11px] text-slate-500 dark:text-slate-400">Use sample:</span>
                {p.testCases.map((tc, i) => (
                  <button key={i} type="button" onClick={() => useSampleInput(tc)} className="btn-secondary px-2 py-1 text-[11px]">
                    Sample {i + 1}
                  </button>
                ))}
              </div>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label className="label" htmlFor="coding-stdin">Standard input (stdin)</label>
                <textarea
                  id="coding-stdin"
                  rows={4}
                  spellCheck={false}
                  value={stdin}
                  onChange={(e) => setStdin(e.target.value)}
                  placeholder="Input passed to your program…"
                  className="input w-full resize-y font-mono text-xs leading-6"
                />
              </div>
              <div>
                <label className="label" htmlFor="coding-expected-output">Expected output (optional)</label>
                <textarea
                  id="coding-expected-output"
                  rows={4}
                  spellCheck={false}
                  value={expectedOutput}
                  onChange={(e) => setExpectedOutput(e.target.value)}
                  placeholder="Leave empty to skip comparison…"
                  className="input w-full resize-y font-mono text-xs leading-6"
                />
              </div>
            </div>
          </div>

          {customError && (
            <div role="alert" className="flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-50 px-4 py-3 text-sm text-rose-700 dark:bg-rose-500/10 dark:text-rose-300">
              <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{customError}</span>
            </div>
          )}

          {customResult && (
            <div className="card p-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-sm font-bold">Custom run result</h2>
                <div className="flex flex-wrap items-center gap-2 text-[11px]">
                  <span className={`badge ring-1 ${
                    !customResult.executed
                      ? 'bg-amber-500/10 text-amber-700 ring-amber-500/20 dark:text-amber-300'
                      : customResult.allPassed
                      ? 'bg-emerald-500/10 text-emerald-700 ring-emerald-500/20 dark:text-emerald-300'
                      : 'bg-rose-500/10 text-rose-700 ring-rose-500/20 dark:text-rose-300'
                  }`}>
                    {!customResult.executed
                      ? customResult.status === 'UNAVAILABLE' ? 'Execution unavailable' : 'Execution did not run'
                      : customResult.allPassed ? 'Passed' : 'Failed'}
                  </span>
                  {customResult.executed && (
                    <span className="flex items-center gap-1 text-slate-500 dark:text-slate-400">
                      <Clock className="h-3.5 w-3.5" /> {customResult.durationMs} ms
                      {customResult.cases[0]?.exitCode !== null && customResult.cases[0]?.exitCode !== undefined
                        ? ` · exit ${customResult.cases[0].exitCode}` : ''}
                    </span>
                  )}
                </div>
              </div>
              {!customResult.executed ? (
                <div className="mt-4 rounded-xl border border-amber-500/30 bg-amber-50 p-4 text-xs leading-6 text-amber-950 dark:bg-amber-500/10 dark:text-amber-100">
                  <p className="font-semibold">
                    {customResult.status === 'UNAVAILABLE'
                      ? 'Execution is unavailable on this deployment — no code was executed.'
                      : 'Execution did not run — no code was executed.'}
                  </p>
                  <p className="mt-1">{customResult.message}</p>
                </div>
              ) : (
                <div className="mt-3 space-y-3">
                  <p className={`text-xs leading-5 ${customResult.allPassed ? 'text-emerald-700 dark:text-emerald-300' : 'text-rose-700 dark:text-rose-300'}`}>
                    {customResult.message}
                  </p>
                  {customResult.compilerOutput?.trim() && (
                    <div>
                      <p className="label">Compiler output</p>
                      <pre className="scrollbar-thin mt-1.5 max-h-64 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-rose-200 bg-rose-50 p-3.5 font-mono text-xs leading-6 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200">
                        {customResult.compilerOutput}
                      </pre>
                    </div>
                  )}
                  {customResult.cases[0]?.stderr?.trim() && (
                    <div>
                      <p className="label">Standard error (stderr)</p>
                      <pre className="scrollbar-thin mt-1.5 max-h-64 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-rose-200 bg-rose-50 p-3.5 font-mono text-xs leading-6 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200">
                        {customResult.cases[0].stderr}
                      </pre>
                    </div>
                  )}
                  <div className="grid gap-3 sm:grid-cols-2">
                    <div>
                      <p className="label">Standard output (stdout)</p>
                      <pre className="scrollbar-thin mt-1.5 max-h-56 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-slate-200 bg-slate-50 p-3.5 font-mono text-xs leading-6 dark:border-white/[0.06] dark:bg-white/[0.03]">
                        {customResult.cases[0]?.actualOutput || '(no output)'}
                      </pre>
                    </div>
                    {customResult.cases[0]?.expectedOutput !== undefined && customResult.cases[0]?.expectedOutput !== '' && (
                      <div>
                        <p className="label">Expected output</p>
                        <pre className="scrollbar-thin mt-1.5 max-h-56 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-slate-200 bg-slate-50 p-3.5 font-mono text-xs leading-6 dark:border-white/[0.06] dark:bg-white/[0.03]">
                          {customResult.cases[0].expectedOutput}
                        </pre>
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          )}

          {runError && (
            <div role="alert" className="flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-50 px-4 py-3 text-sm text-rose-700 dark:bg-rose-500/10 dark:text-rose-300">
              <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
              <span>{runError}</span>
            </div>
          )}

          {runResult && (
            <div className="card p-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-sm font-bold">Run result</h2>
                <div className="flex flex-wrap items-center gap-2 text-[11px]">
                  <span className={`badge ring-1 ${
                    !runResult.executed
                      ? 'bg-amber-500/10 text-amber-700 ring-amber-500/20 dark:text-amber-300'
                      : runResult.allPassed
                      ? 'bg-emerald-500/10 text-emerald-700 ring-emerald-500/20 dark:text-emerald-300'
                      : 'bg-rose-500/10 text-rose-700 ring-rose-500/20 dark:text-rose-300'
                  }`}>
                    {!runResult.executed
                      ? runResult.status === 'UNAVAILABLE' ? 'Execution unavailable' : 'Execution did not run'
                      : runResult.allPassed
                      ? `All tests passed (${runResult.passedCount}/${runResult.totalCount})`
                      : `${runResult.passedCount}/${runResult.totalCount} passed`}
                  </span>
                  {runResult.executed && (
                    <span className="flex items-center gap-1 text-slate-500 dark:text-slate-400">
                      <Clock className="h-3.5 w-3.5" /> {runResult.durationMs} ms
                    </span>
                  )}
                </div>
              </div>

              {!runResult.executed ? (
                <div className="mt-4 rounded-xl border border-amber-500/30 bg-amber-50 p-4 text-amber-950 dark:bg-amber-500/10 dark:text-amber-100">
                  <div className="flex items-start gap-2.5">
                    <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
                    <div className="space-y-1.5 text-xs leading-6">
                      <p className="font-semibold">
                        {runResult.status === 'UNAVAILABLE'
                          ? 'Execution is unavailable on this deployment — no code was executed.'
                          : 'Execution did not run — no code was executed.'}
                      </p>
                      <p>{runResult.message}</p>
                    </div>
                  </div>
                </div>
              ) : (
                <div className="mt-3 space-y-3">
                  <p className={`text-xs leading-5 ${
                    runResult.allPassed ? 'text-emerald-700 dark:text-emerald-300' : 'text-slate-500 dark:text-slate-400'
                  }`}>
                    {runResult.message}
                  </p>
                  {runResult.compilerOutput?.trim() && (
                    <div>
                      <p className="label">Compiler output</p>
                      <pre className="scrollbar-thin mt-1.5 max-h-64 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-rose-200 bg-rose-50 p-3.5 font-mono text-xs leading-6 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200">
                        {runResult.compilerOutput}
                      </pre>
                    </div>
                  )}

                  <div className="space-y-3">
                    {runResult.cases.map((c) => {
                      const badge = c.skipped
                        ? 'bg-slate-500/10 text-slate-600 ring-slate-500/20 dark:text-slate-300'
                        : c.passed
                        ? 'bg-emerald-500/10 text-emerald-700 ring-emerald-500/20 dark:text-emerald-300'
                        : 'bg-rose-500/10 text-rose-700 ring-rose-500/20 dark:text-rose-300';
                      const label = c.skipped ? 'Not run' : c.passed ? 'Passed' : 'Failed';
                      return (
                        <div key={c.index} className={`rounded-xl border p-3.5 ${
                          c.skipped
                            ? 'border-slate-200 bg-slate-50/60 dark:border-white/[0.06] dark:bg-white/[0.02]'
                            : c.passed
                            ? 'border-emerald-500/25 bg-emerald-500/[0.04]'
                            : 'border-rose-500/25 bg-rose-500/[0.04]'
                        }`}>
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <p className="text-xs font-bold">Test case {c.index}</p>
                            <div className="flex flex-wrap items-center gap-2 text-[11px]">
                              <span className={`badge ring-1 ${badge}`}>{label}</span>
                              {!c.skipped && (
                                <span className="text-slate-500 dark:text-slate-400">
                                  {c.durationMs} ms{c.exitCode !== null && c.exitCode !== undefined ? ` · exit ${c.exitCode}` : ''}
                                  {c.timedOut ? ' · timed out' : ''}
                                </span>
                              )}
                            </div>
                          </div>
                          {c.skipped && <p className="mt-2 text-[11px] leading-5 text-slate-500 dark:text-slate-400">{c.message}</p>}
                          <div className="mt-2.5 grid gap-2 sm:grid-cols-2">
                            <div>
                              <p className="label">Input</p>
                              <pre className="scrollbar-thin mt-1 max-h-32 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-slate-200 bg-white/80 p-2 font-mono text-[11px] leading-5 dark:border-white/[0.06] dark:bg-black/20">{c.input || '(empty)'}</pre>
                            </div>
                            <div>
                              <p className="label">Expected output</p>
                              <pre className="scrollbar-thin mt-1 max-h-32 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-slate-200 bg-white/80 p-2 font-mono text-[11px] leading-5 dark:border-white/[0.06] dark:bg-black/20">{c.expectedOutput || '(empty)'}</pre>
                            </div>
                          </div>
                          {!c.skipped && (
                            <div className="mt-2">
                              <p className="label">Your output</p>
                              <pre className="scrollbar-thin mt-1 max-h-40 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-slate-200 bg-white/80 p-2 font-mono text-[11px] leading-5 dark:border-white/[0.06] dark:bg-black/20">{c.actualOutput?.length ? c.actualOutput : '(no output)'}</pre>
                            </div>
                          )}
                          {c.stderr?.trim() && (
                            <div className="mt-2">
                              <p className="label">Standard error (stderr)</p>
                              <pre className="scrollbar-thin mt-1 max-h-40 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-rose-200 bg-rose-50 p-2 font-mono text-[11px] leading-5 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200">{c.stderr}</pre>
                            </div>
                          )}
                          {c.compilerOutput?.trim() && c.compilerOutput.trim() !== (runResult.compilerOutput ?? '').trim() && (
                            <div className="mt-2">
                              <p className="label">Compiler output</p>
                              <pre className="scrollbar-thin mt-1 max-h-40 overflow-auto whitespace-pre-wrap break-words rounded-lg border border-rose-200 bg-rose-50 p-2 font-mono text-[11px] leading-5 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200">{c.compilerOutput}</pre>
                            </div>
                          )}
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}
            </div>
          )}

          <div className="card p-5">
            <h2 className="mb-3 flex items-center gap-2 text-sm font-bold">
              Record your attempt
              <InfoHint label="About attempts">
                Code runs in the separate isolated sandbox runner, never inside the API server. Passing marks the problem as mastered and schedules a revision.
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
            <button onClick={() => submit(null)} disabled={submitting} className="btn-ghost mt-2 w-full py-2 text-xs">
              <Play className="h-3.5 w-3.5" /> Save attempt without status change
            </button>
            {selfPassed !== null && <span className="sr-only">{String(selfPassed)}</span>}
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
