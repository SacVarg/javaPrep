import { useEffect, useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  AlertTriangle, CheckCircle2, ChevronDown, ChevronUp, Clock, Code2, Eye, EyeOff, Lightbulb,
  Loader2, Play, RotateCcw, Terminal, XCircle,
} from 'lucide-react';
import CodeEditor from '../components/CodeEditor';
import { api } from '../services/api';
import type {
  PlaygroundExerciseDetail, PlaygroundExerciseSummary, PlaygroundRunResult,
} from '../types/api';
import { DifficultyBadge, EmptyState, ErrorState, Loading, PageHeader, Tag } from '../components/ui';
import { useTheme } from '../context/ThemeContext';

function draftKey(slug: string) {
  return `academy_playground_${slug}`;
}

function statusLabel(result: PlaygroundRunResult) {
  if (result.status === 'UNAVAILABLE') return 'Execution unavailable';
  if (result.status === 'TIMEOUT' || result.timedOut) return 'Timed out';
  if (result.status === 'FAILED' || (result.compilerOutput && result.compilerOutput.trim())) return 'Compilation failed';
  if (result.status === 'ERROR') return 'Runner error';
  if (result.exitCode !== null && result.exitCode !== undefined && result.exitCode !== 0) {
    return `Finished with exit code ${result.exitCode}`;
  }
  return 'Completed';
}

function statusTone(result: PlaygroundRunResult) {
  if (!result.executed || result.status === 'ERROR') return 'bg-amber-500/10 text-amber-700 dark:text-amber-300 ring-amber-500/20';
  if (result.timedOut || result.status === 'TIMEOUT') return 'bg-amber-500/10 text-amber-700 dark:text-amber-300 ring-amber-500/20';
  if (result.status === 'FAILED' || (result.compilerOutput && result.compilerOutput.trim())) {
    return 'bg-rose-500/10 text-rose-700 dark:text-rose-300 ring-rose-500/20';
  }
  if (result.exitCode !== null && result.exitCode !== undefined && result.exitCode !== 0) {
    return 'bg-rose-500/10 text-rose-700 dark:text-rose-300 ring-rose-500/20';
  }
  return 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 ring-emerald-500/20';
}

function OutputBlock({ title, content, tone = 'slate' }: { title: string; content: string; tone?: 'slate' | 'rose' }) {
  return (
    <div>
      <p className="label">{title}</p>
      <pre
        className={`scrollbar-thin mt-1.5 max-h-72 overflow-auto whitespace-pre-wrap break-words rounded-xl border p-3.5 font-mono text-xs leading-6 ${
          tone === 'rose'
            ? 'border-rose-200 bg-rose-50 text-rose-900 dark:border-rose-500/20 dark:bg-rose-500/5 dark:text-rose-200'
            : 'border-slate-200 bg-slate-50 text-slate-800 dark:border-white/[0.06] dark:bg-white/[0.03] dark:text-slate-200'
        }`}
      >
        {content}
      </pre>
    </div>
  );
}

export default function PlaygroundPage() {
  const { theme } = useTheme();
  const [activeSlug, setActiveSlug] = useState('');
  const [code, setCode] = useState('');
  const [stdin, setStdin] = useState('');
  const [selectedSampleId, setSelectedSampleId] = useState<number | null>(null);
  const [runResult, setRunResult] = useState<PlaygroundRunResult | null>(null);
  const [running, setRunning] = useState(false);
  const [apiError, setApiError] = useState<string | null>(null);
  const [showSolution, setShowSolution] = useState(false);
  const [showHints, setShowHints] = useState(false);
  const [revealedHints, setRevealedHints] = useState(0);

  const {
    data: exercises,
    isLoading: listLoading,
    error: listError,
    refetch: refetchList,
  } = useQuery({
    queryKey: ['playground-exercises'],
    queryFn: () => api<PlaygroundExerciseSummary[]>('/api/playground/exercises'),
  });

  useEffect(() => {
    if (!activeSlug && exercises && exercises.length > 0) {
      setActiveSlug(exercises[0].slug);
    }
  }, [activeSlug, exercises]);

  const {
    data: exercise,
    isLoading: detailLoading,
    error: detailError,
    refetch: refetchDetail,
  } = useQuery({
    queryKey: ['playground-exercise', activeSlug],
    queryFn: () => api<PlaygroundExerciseDetail>(`/api/playground/exercises/${activeSlug}`),
    enabled: !!activeSlug,
  });

  useEffect(() => {
    if (!exercise) return;
    const saved = localStorage.getItem(draftKey(exercise.slug));
    setCode(saved ?? exercise.starterCode ?? '');
    setStdin(exercise.samples[0]?.input ?? '');
    setSelectedSampleId(exercise.samples[0]?.id ?? null);
    setRunResult(null);
    setApiError(null);
    setShowSolution(false);
    setShowHints(false);
    setRevealedHints(0);
  }, [exercise?.id, exercise?.slug]);

  const selectedSample = useMemo(
    () => exercise?.samples.find((sample) => sample.id === selectedSampleId) ?? null,
    [exercise, selectedSampleId],
  );

  const updateCode = (value: string) => {
    setCode(value);
    if (exercise) localStorage.setItem(draftKey(exercise.slug), value);
  };

  const useSample = (sampleId: number, input: string) => {
    setSelectedSampleId(sampleId);
    setStdin(input);
    setRunResult(null);
    setApiError(null);
  };

  const updateStdin = (value: string) => {
    setStdin(value);
    if (selectedSample && value !== selectedSample.input) {
      setSelectedSampleId(null);
    }
  };

  const resetCode = () => {
    if (!exercise) return;
    updateCode(exercise.starterCode ?? '');
    setRunResult(null);
    setApiError(null);
  };

  const loadSolution = () => {
    if (!exercise) return;
    updateCode(exercise.solutionCode ?? '');
    setShowSolution(true);
    setRunResult(null);
    setApiError(null);
  };

  const runCode = async () => {
    if (!exercise) return;
    setRunning(true);
    setApiError(null);
    try {
      const result = await api<PlaygroundRunResult>('/api/playground/run', {
        method: 'POST',
        body: {
          language: exercise.language,
          code,
          stdin,
          exerciseSlug: exercise.slug,
          sampleId: selectedSampleId,
        },
      });
      setRunResult(result);
    } catch (err) {
      setRunResult(null);
      setApiError((err as Error).message);
    } finally {
      setRunning(false);
    }
  };

  if (listLoading) return <Loading label="Loading coding playground…" />;
  if (listError) return <ErrorState message={(listError as Error).message} onRetry={() => refetchList()} />;

  return (
    <div>
      <PageHeader
        eyebrow="Practice"
        title="Coding Playground"
        subtitle="Write and run beginner Java exercises with syntax highlighting, sample input/output, hints and ready sample solutions. Code runs only in a separate isolated sandbox runner, never in the API server or your browser."
      />

      <div className="mb-5 rounded-xl border border-indigo-500/20 bg-indigo-500/[0.06] px-4 py-3 text-xs leading-6 text-slate-600 dark:text-slate-300">
        <span className="font-semibold text-indigo-600 dark:text-indigo-300">Sandbox safety:</span>{' '}
        The playground never compiles or runs untrusted code inside the Spring Boot app. If the isolated runner is not enabled or
        unreachable on this deployment, a run returns a clear <span className="font-mono font-semibold">UNAVAILABLE</span> result
        instead of falling back to unsafe execution. The editor, samples and sample solutions still work for learning.
      </div>

      {!exercises || exercises.length === 0 ? (
        <EmptyState
          icon={<Code2 className="h-6 w-6" />}
          title="No playground exercises yet"
          description="Java playground exercises will appear here once seeded."
        />
      ) : (
        <div className="grid gap-5 lg:grid-cols-12">
          <div className="lg:col-span-4 xl:col-span-3">
            <div className="card p-3">
              <p className="px-2 pb-2 pt-1 text-[11px] font-bold uppercase tracking-[0.14em] text-slate-400">
                Exercises ({exercises.length})
              </p>
              <div className="space-y-1.5">
                {exercises.map((item) => {
                  const active = item.slug === activeSlug;
                  return (
                    <button
                      key={item.id}
                      type="button"
                      onClick={() => setActiveSlug(item.slug)}
                      className={`w-full rounded-xl px-3 py-2.5 text-left transition ${
                        active
                          ? 'bg-indigo-500/10 text-indigo-700 ring-1 ring-indigo-500/30 dark:text-indigo-200'
                          : 'hover:bg-slate-100 dark:hover:bg-white/[0.05]'
                      }`}
                    >
                      <span className="flex items-center justify-between gap-2">
                        <span className="text-sm font-semibold leading-5">{item.title}</span>
                        <DifficultyBadge value={item.difficulty} />
                      </span>
                      <span className="mt-1 flex flex-wrap items-center gap-2 text-[11px] text-slate-500 dark:text-slate-400">
                        <span>{item.topic}</span>
                        <span>·</span>
                        <span>{item.sampleCount} sample{item.sampleCount === 1 ? '' : 's'}</span>
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="space-y-5 lg:col-span-8 xl:col-span-9">
            {detailLoading && <Loading label="Loading exercise…" />}
            {detailError && (
              <ErrorState message={(detailError as Error).message} onRetry={() => refetchDetail()} />
            )}

            {exercise && !detailLoading && !detailError && (
              <>
                <div className="card p-5">
                  <div className="flex flex-wrap items-center gap-2">
                    <h2 className="mr-1 text-xl font-bold tracking-tight">{exercise.title}</h2>
                    <DifficultyBadge value={exercise.difficulty} />
                    <Tag>{exercise.language}</Tag>
                    <Tag>{exercise.topic}</Tag>
                  </div>
                  <p className="mt-3 whitespace-pre-line text-sm leading-7 text-slate-600 dark:text-slate-300">
                    {exercise.description}
                  </p>
                </div>

                <div className="grid gap-5 xl:grid-cols-2">
                  <div className="card overflow-hidden">
                    <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 px-4 py-3 dark:border-white/[0.06]">
                      <h2 className="flex items-center gap-2 text-sm font-bold">
                        <Code2 className="h-4 w-4 text-indigo-500" /> Java Code
                      </h2>
                      <div className="flex flex-wrap items-center gap-2">
                        <button
                          type="button"
                          onClick={resetCode}
                          className="btn-secondary px-2.5 py-1.5 text-xs"
                        >
                          <RotateCcw className="h-3.5 w-3.5" /> Reset Code
                        </button>
                        <button
                          type="button"
                          onClick={runCode}
                          disabled={running}
                          className="btn-primary px-3 py-1.5 text-xs disabled:opacity-60"
                        >
                          {running ? <Loader2 className="h-3.5 w-3.5 animate-spin" /> : <Play className="h-3.5 w-3.5" />}
                          {running ? 'Running…' : 'Run Code'}
                        </button>
                      </div>
                    </div>
                    <CodeEditor
                      height="430px"
                      language="java"
                      theme={theme === 'dark' ? 'vs-dark' : 'light'}
                      value={code}
                      onChange={(value) => updateCode(value ?? '')}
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

                  <div className="space-y-5">
                    <div className="card p-5">
                      <div className="mb-2 flex flex-wrap items-center justify-between gap-2">
                        <label htmlFor="playground-stdin" className="flex items-center gap-2 text-sm font-bold">
                          <Terminal className="h-4 w-4 text-indigo-500" /> Standard input (stdin)
                        </label>
                        <span className="text-[11px] text-slate-500 dark:text-slate-400">
                          {selectedSample ? `Comparing with sample ${exercise.samples.findIndex((s) => s.id === selectedSample.id) + 1}` : 'Custom input — comparison off'}
                        </span>
                      </div>
                      <textarea
                        id="playground-stdin"
                        value={stdin}
                        onChange={(e) => updateStdin(e.target.value)}
                        rows={5}
                        spellCheck={false}
                        placeholder="Type custom input here, or choose a sample below…"
                        className="input w-full resize-y font-mono text-xs leading-6"
                      />
                      <p className="mt-2 text-[11px] leading-5 text-slate-500 dark:text-slate-400">
                        The selected sample fills stdin and enables expected-output comparison. Editing stdin switches to custom input.
                      </p>
                    </div>

                    <div className="card p-5">
                      <h2 className="mb-3 text-sm font-bold">Sample I/O</h2>
                      {exercise.samples.length === 0 ? (
                        <p className="text-xs text-slate-500">No samples provided for this exercise.</p>
                      ) : (
                        <div className="space-y-3">
                          {exercise.samples.map((sample, index) => {
                            const selected = sample.id === selectedSampleId;
                            return (
                              <div
                                key={sample.id}
                                className={`rounded-xl border p-3.5 ${
                                  selected
                                    ? 'border-indigo-500/40 bg-indigo-500/[0.06]'
                                    : 'border-slate-200 bg-slate-50 dark:border-white/[0.06] dark:bg-white/[0.03]'
                                }`}
                              >
                                <div className="flex items-center justify-between gap-2">
                                  <p className="text-xs font-bold">
                                    Sample {index + 1}
                                    {selected && <span className="ml-2 text-[10px] font-semibold uppercase tracking-wide text-indigo-500">Selected</span>}
                                  </p>
                                  <button
                                    type="button"
                                    onClick={() => useSample(sample.id, sample.input)}
                                    className="btn-secondary px-2.5 py-1 text-[11px]"
                                  >
                                    Use sample {index + 1}
                                  </button>
                                </div>
                                <div className="mt-2.5 grid gap-2 sm:grid-cols-2">
                                  <div>
                                    <p className="text-[10px] font-bold uppercase tracking-wide text-slate-400">Input</p>
                                    <pre className="scrollbar-thin mt-1 overflow-auto rounded-lg bg-white/80 p-2 font-mono text-[11px] leading-5 dark:bg-black/20">{sample.input || '(empty)'}</pre>
                                  </div>
                                  <div>
                                    <p className="text-[10px] font-bold uppercase tracking-wide text-slate-400">Expected output</p>
                                    <pre className="scrollbar-thin mt-1 overflow-auto rounded-lg bg-white/80 p-2 font-mono text-[11px] leading-5 dark:bg-black/20">{sample.expectedOutput || '(empty)'}</pre>
                                  </div>
                                </div>
                                {sample.explanation && (
                                  <p className="mt-2 text-[11px] leading-5 text-slate-500 dark:text-slate-400">{sample.explanation}</p>
                                )}
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  </div>
                </div>

                {apiError && (
                  <div role="alert" className="flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-50 px-4 py-3 text-sm text-rose-700 dark:bg-rose-500/10 dark:text-rose-300">
                    <XCircle className="mt-0.5 h-4 w-4 shrink-0" />
                    <span>{apiError}</span>
                  </div>
                )}

                {runResult && (
                  <div className="card p-5">
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <h2 className="text-sm font-bold">Run result</h2>
                      <div className="flex flex-wrap items-center gap-2 text-[11px]">
                        <span className={`badge ring-1 ${statusTone(runResult)}`}>{statusLabel(runResult)}</span>
                        {runResult.executed && (
                          <span className="flex items-center gap-1 text-slate-500 dark:text-slate-400">
                            <Clock className="h-3.5 w-3.5" /> {runResult.durationMs} ms
                            {runResult.exitCode !== null && runResult.exitCode !== undefined ? ` · exit ${runResult.exitCode}` : ''}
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
                            {runResult.comparisonMessage && (
                              <p className="text-amber-800 dark:text-amber-200">{runResult.comparisonMessage}</p>
                            )}
                          </div>
                        </div>
                      </div>
                    ) : (
                      <div className="mt-4 space-y-4">
                        {runResult.message && (
                          <p className="text-xs leading-5 text-slate-500 dark:text-slate-400">{runResult.message}</p>
                        )}
                        {runResult.timedOut && (
                          <div className="flex items-start gap-2 rounded-xl border border-amber-500/30 bg-amber-50 p-3 text-xs text-amber-800 dark:bg-amber-500/10 dark:text-amber-200">
                            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
                            Execution timed out in the sandbox. Check for infinite loops or waiting on input that was not provided.
                          </div>
                        )}
                        {runResult.comparisonMessage && (
                          <div
                            className={`flex items-start gap-2 rounded-xl border p-3 text-xs leading-5 ${
                              runResult.outputMatches === true
                                ? 'border-emerald-500/30 bg-emerald-50 text-emerald-800 dark:bg-emerald-500/10 dark:text-emerald-200'
                                : 'border-rose-500/30 bg-rose-50 text-rose-800 dark:bg-rose-500/10 dark:text-rose-200'
                            }`}
                          >
                            {runResult.outputMatches === true
                              ? <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
                              : <XCircle className="mt-0.5 h-4 w-4 shrink-0" />}
                            <span>{runResult.comparisonMessage}</span>
                          </div>
                        )}
                        {runResult.compilerOutput?.trim() && (
                          <OutputBlock title="Compiler output" content={runResult.compilerOutput} tone="rose" />
                        )}
                        {runResult.stderr?.trim() && (
                          <OutputBlock title="Standard error (stderr)" content={runResult.stderr} tone="rose" />
                        )}
                        <OutputBlock
                          title="Standard output (stdout)"
                          content={runResult.stdout?.length ? runResult.stdout : '(no output)'}
                        />
                        {runResult.expectedOutput !== null && runResult.expectedOutput !== undefined && (
                          <OutputBlock title="Expected output" content={runResult.expectedOutput || '(empty)'} />
                        )}
                      </div>
                    )}

                    {!runResult.executed && runResult.expectedOutput !== null && runResult.expectedOutput !== undefined && (
                      <div className="mt-4">
                        <OutputBlock title="Expected output" content={runResult.expectedOutput || '(empty)'} />
                      </div>
                    )}
                  </div>
                )}

                <div className="card p-5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="flex items-center gap-2 text-sm font-bold">
                      <Lightbulb className="h-4 w-4 text-amber-500" /> Hints ({exercise.hints.length})
                    </h2>
                    <button
                      type="button"
                      onClick={() => setShowHints((v) => !v)}
                      className="btn-secondary px-2.5 py-1.5 text-xs"
                    >
                      {showHints ? <ChevronUp className="h-3.5 w-3.5" /> : <ChevronDown className="h-3.5 w-3.5" />}
                      {showHints ? 'Hide hints' : 'Show hints'}
                    </button>
                  </div>
                  {showHints && (
                    <div className="mt-3 space-y-2">
                      {exercise.hints.slice(0, revealedHints).map((hint, index) => (
                        <div key={index} className="rounded-xl bg-amber-500/10 p-3 text-xs leading-6 text-amber-900 dark:text-amber-200">
                          <span className="font-bold">Hint {index + 1}: </span>{hint}
                        </div>
                      ))}
                      {revealedHints < exercise.hints.length ? (
                        <button
                          type="button"
                          onClick={() => setRevealedHints((n) => n + 1)}
                          className="btn-secondary px-2.5 py-1.5 text-xs"
                        >
                          Reveal hint {revealedHints + 1} of {exercise.hints.length}
                        </button>
                      ) : (
                        <p className="text-[11px] text-slate-400">All hints revealed. Try it in the editor before loading the sample solution.</p>
                      )}
                    </div>
                  )}
                </div>

                <div className="card p-5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h2 className="text-sm font-bold">Sample solution</h2>
                    <div className="flex flex-wrap items-center gap-2">
                      <button
                        type="button"
                        onClick={() => setShowSolution((v) => !v)}
                        className="btn-secondary px-2.5 py-1.5 text-xs"
                      >
                        {showSolution ? <EyeOff className="h-3.5 w-3.5" /> : <Eye className="h-3.5 w-3.5" />}
                        {showSolution ? 'Hide sample solution' : 'Reveal sample solution'}
                      </button>
                      {showSolution && (
                        <button
                          type="button"
                          onClick={loadSolution}
                          className="btn-primary px-2.5 py-1.5 text-xs"
                        >
                          Load sample solution into editor
                        </button>
                      )}
                    </div>
                  </div>
                  {!showSolution ? (
                    <p className="mt-2 text-xs leading-5 text-slate-500 dark:text-slate-400">
                      Try solving the exercise first, compare with your own approach, then reveal the sample solution if you get stuck.
                    </p>
                  ) : exercise.solutionCode ? (
                    <pre className="scrollbar-thin mt-3 max-h-[420px] overflow-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
                      <code>{exercise.solutionCode}</code>
                    </pre>
                  ) : (
                    <p className="mt-2 text-xs text-slate-500">No sample solution is stored for this exercise.</p>
                  )}
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
