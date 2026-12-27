import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCircle2, Eye, RefreshCw, RotateCcw, Sparkles, XCircle } from 'lucide-react';
import { api } from '../../services/api';
import type {
  AnswerConsolidationApplyResult,
  AnswerConsolidationPreview,
  AnswerConsolidationRollbackResult,
  AnswerConsolidationRunView,
  AnswerSections,
} from '../../types/api';
import { EmptyState, ErrorState, Loading, Tag } from '../../components/ui';

type ToastState = { message: string; tone: 'success' | 'error' } | null;

function formatDate(value?: string | null) {
  if (!value) return '—';
  try {
    return new Date(value).toLocaleString();
  } catch {
    return value;
  }
}

function SectionDiff({ label, before, after }: { label: string; before?: string; after?: string }) {
  const changed = (before ?? '') !== (after ?? '');
  if (!before && !after) return null;
  return (
    <div className="grid gap-2 md:grid-cols-2">
      <div className={`rounded-xl border p-3 ${changed ? 'border-amber-300 dark:border-amber-500/30' : 'border-slate-200 dark:border-white/10'}`}>
        <p className="mb-1.5 text-[10px] font-bold uppercase tracking-wide text-slate-400">Before · {label}</p>
        <pre className="scrollbar-thin max-h-52 overflow-auto whitespace-pre-wrap break-words font-sans text-xs leading-5 text-slate-600 dark:text-slate-300">
          {before || '(empty)'}
        </pre>
      </div>
      <div className={`rounded-xl border p-3 ${changed ? 'border-emerald-300 dark:border-emerald-500/30' : 'border-slate-200 dark:border-white/10'}`}>
        <p className="mb-1.5 text-[10px] font-bold uppercase tracking-wide text-slate-400">After · {label}</p>
        <pre className="scrollbar-thin max-h-52 overflow-auto whitespace-pre-wrap break-words font-sans text-xs leading-5 text-slate-600 dark:text-slate-300">
          {after || '(empty — removed duplicate)'}
        </pre>
      </div>
    </div>
  );
}

function SectionsPreview({ sections }: { sections: AnswerSections }) {
  const entries = [
    ['Interview-ready answer', sections.quick],
    ['Detailed explanation', sections.detailed],
    ['Real-world answer', sections.realWorld],
  ].filter(([, text]) => Boolean(text && text.trim()));
  return (
    <div className="mt-2 space-y-2">
      {entries.map(([label, text]) => (
        <div key={label} className="rounded-lg bg-slate-50 p-2.5 text-[11px] dark:bg-white/[0.03]">
          <p className="font-semibold text-slate-500 dark:text-slate-400">{label}</p>
          <pre className="mt-1 max-h-48 overflow-auto whitespace-pre-wrap break-words font-sans leading-5 text-slate-700 dark:text-slate-200">{text}</pre>
        </div>
      ))}
    </div>
  );
}

export default function AnswerConsolidationTab({ setToast }: { setToast: (t: ToastState) => void }) {
  const queryClient = useQueryClient();
  const [preview, setPreview] = useState<AnswerConsolidationPreview | null>(null);
  const [previewing, setPreviewing] = useState(false);
  const [applying, setApplying] = useState(false);
  const [busyRunId, setBusyRunId] = useState<number | null>(null);
  const [expandedItem, setExpandedItem] = useState<number | null>(null);
  const [expandedRun, setExpandedRun] = useState<number | null>(null);

  const runsQuery = useQuery({
    queryKey: ['answer-consolidation-runs'],
    queryFn: () => api<AnswerConsolidationRunView[]>('/api/admin/question-bank/answer-consolidation/runs'),
  });

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['answer-consolidation-runs'] });
    queryClient.invalidateQueries({ queryKey: ['admin-questions'] });
    queryClient.invalidateQueries({ queryKey: ['questions'] });
    queryClient.invalidateQueries({ queryKey: ['question'] });
  };

  const loadPreview = async () => {
    setPreviewing(true);
    try {
      const result = await api<AnswerConsolidationPreview>('/api/admin/question-bank/answer-consolidation/preview');
      setPreview(result);
      setToast({
        message: result.questionsChanged === 0
          ? 'No duplicate answer sections found.'
          : `Preview ready: ${result.questionsChanged} question${result.questionsChanged === 1 ? '' : 's'} can be consolidated.`,
        tone: 'success',
      });
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setPreviewing(false);
    }
  };

  const applyPreview = async () => {
    if (!preview || preview.alreadyConsolidated) return;
    const ok = window.confirm(
      `Apply answer consolidation to ${preview.questionsChanged} question${preview.questionsChanged === 1 ? '' : 's'}?\n\n`
      + `• ${preview.duplicateBlocksRemoved} duplicate block${preview.duplicateBlocksRemoved === 1 ? '' : 's'} will be removed\n`
      + `• Every distinct paragraph, detail and code block is retained\n`
      + `• Original sections are preserved and can be restored with Roll back`,
    );
    if (!ok) return;
    setApplying(true);
    try {
      const result = await api<AnswerConsolidationApplyResult>('/api/admin/question-bank/answer-consolidation/apply', {
        method: 'POST',
        body: { fingerprint: preview.fingerprint },
      });
      setToast({ message: result.message, tone: 'success' });
      setPreview(result.refreshedPreview);
      setExpandedItem(null);
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setApplying(false);
    }
  };

  const rollback = async (run: AnswerConsolidationRunView) => {
    if (!window.confirm(
      `Roll back answer consolidation run #${run.id}?\n\n`
      + `This restores the preserved original answer sections for ${run.questionsChanged} question${run.questionsChanged === 1 ? '' : 's'} that have not been changed by a newer run.`,
    )) return;
    setBusyRunId(run.id);
    try {
      const result = await api<AnswerConsolidationRollbackResult>(
        `/api/admin/question-bank/answer-consolidation/runs/${run.id}/rollback`,
        { method: 'POST' },
      );
      setToast({ message: result.message, tone: 'success' });
      setPreview(null);
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setBusyRunId(null);
    }
  };

  return (
    <div className="space-y-5">
      <div className="card p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h2 className="flex items-center gap-2 text-sm font-bold"><Sparkles className="h-4 w-4 text-indigo-500" /> Duplicate answer sections</h2>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              {preview
                ? `${preview.totalQuestionsScanned} questions scanned · ${preview.questionsChanged} need consolidation`
                : 'Scan Question Bank answers for duplicated sections.'}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button onClick={loadPreview} disabled={previewing || applying} className="btn-secondary px-3 py-2 text-xs">
              <RefreshCw className={`h-3.5 w-3.5 ${previewing ? 'animate-spin' : ''}`} />
              {previewing ? 'Scanning…' : 'Preview consolidation'}
            </button>
            <button
              onClick={applyPreview}
              disabled={!preview || preview.alreadyConsolidated || applying || previewing}
              className="btn-primary px-3 py-2 text-xs disabled:opacity-60"
            >
              {applying ? 'Applying…' : 'Apply consolidation'}
            </button>
          </div>
        </div>

        {preview && (
          <>
            <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
              <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">Questions to update</p>
                <p className="mt-1 text-2xl font-bold">{preview.questionsChanged}</p>
              </div>
              <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">Duplicate blocks removed</p>
                <p className="mt-1 text-2xl font-bold">{preview.duplicateBlocksRemoved}</p>
              </div>
              <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">Characters before</p>
                <p className="mt-1 text-2xl font-bold">{preview.charsBefore.toLocaleString()}</p>
              </div>
              <div className="rounded-xl bg-emerald-500/10 p-3">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-emerald-600">Characters after</p>
                <p className="mt-1 text-2xl font-bold text-emerald-600">{preview.charsAfter.toLocaleString()}</p>
              </div>
            </div>
            <p className="mt-3 text-[11px] text-slate-400">
              Preview generated {formatDate(preview.generatedAt)} · plan {preview.fingerprint.slice(0, 12)}
              {preview.alreadyConsolidated ? ' · no changes to apply' : ' · nothing changed until you apply'}
            </p>
          </>
        )}
      </div>

      {preview && preview.items.length > 0 && (
        <div className="card p-5">
          <h2 className="mb-3 text-sm font-bold">Preview changes ({preview.items.length})</h2>
          <div className="space-y-3">
            {preview.items.map((item) => {
              const open = expandedItem === item.questionId;
              return (
                <div key={item.questionId} className="rounded-xl border border-slate-200 p-3.5 text-xs dark:border-white/10">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-semibold">#{item.questionId} · {item.title}</span>
                    <Tag>{item.publicationStatus}</Tag>
                    <span className="text-[11px] text-slate-500">-{item.charsBefore - item.charsAfter} chars · {item.removedBlocks} duplicate block{item.removedBlocks === 1 ? '' : 's'}</span>
                    <button
                      onClick={() => setExpandedItem(open ? null : item.questionId)}
                      className="btn-secondary ml-auto px-2.5 py-1.5 text-[11px]"
                    >
                      <Eye className="h-3 w-3" /> {open ? 'Hide preview' : 'Inspect preview'}
                    </button>
                  </div>
                  {item.reasons.length > 0 && (
                    <p className="mt-1.5 text-[11px] text-slate-500 dark:text-slate-400">{item.reasons.join(' · ')}</p>
                  )}
                  {open && (
                    <div className="mt-3 space-y-3">
                      <div className="grid gap-2 md:grid-cols-3">
                        {[
                          ['Interview-ready', 'quick'],
                          ['Detailed', 'detailed'],
                          ['Real-world', 'realWorld'],
                        ].map(([label, key]) => {
                          const before = item.before[key as keyof AnswerSections];
                          const after = item.after[key as keyof AnswerSections];
                          if (!before && !after) return null;
                          return (
                            <div key={key} className="rounded-lg bg-slate-50 p-2.5 text-[11px] dark:bg-white/[0.03]">
                              <p className="font-semibold text-slate-500">{label}</p>
                              <p className="mt-1 text-slate-500">
                                {(before || '').length.toLocaleString()} → {(after || '').length.toLocaleString()} chars
                                {!after && before ? ' · section removed as duplicate' : ''}
                              </p>
                            </div>
                          );
                        })}
                      </div>
                      <SectionDiff label="Interview-ready answer" before={item.before.quick} after={item.after.quick} />
                      <SectionDiff label="Detailed technical explanation" before={item.before.detailed} after={item.after.detailed} />
                      <SectionDiff label="Real-world answer" before={item.before.realWorld} after={item.after.realWorld} />
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}

      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold">Consolidation history ({runsQuery.data?.length ?? 0})</h2>
        {runsQuery.isLoading ? <Loading label="Loading consolidation runs…" /> : runsQuery.error ? (
          <ErrorState message={(runsQuery.error as Error).message} onRetry={() => runsQuery.refetch()} />
        ) : (runsQuery.data ?? []).length === 0 ? (
          <EmptyState
            icon={<Sparkles className="h-5 w-5" />}
            title="No answer consolidation applied yet"
            description="Generate a preview first — nothing changes until you confirm it."
          />
        ) : (
          <div className="space-y-3">
            {(runsQuery.data ?? []).map((run) => {
              const open = expandedRun === run.id;
              return (
                <div key={run.id} className="rounded-xl border border-slate-200 p-3.5 text-xs dark:border-white/10">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-bold">Run #{run.id}</span>
                    <span className={`badge ${run.status === 'APPLIED' ? 'bg-emerald-500/10 text-emerald-600' : 'bg-slate-500/10 text-slate-500'}`}>
                      {run.status === 'APPLIED' ? 'Applied' : 'Rolled back'}
                    </span>
                    <span className="text-slate-500">{formatDate(run.createdAt)}</span>
                    <span className="text-slate-500">
                      {run.questionsChanged} question{run.questionsChanged === 1 ? '' : 's'} · {run.sectionsBefore}→{run.sectionsAfter} sections · {run.charsBefore.toLocaleString()}→{run.charsAfter.toLocaleString()} chars
                    </span>
                    <button
                      onClick={() => setExpandedRun(open ? null : run.id)}
                      className="btn-secondary ml-auto px-2.5 py-1.5 text-[11px]"
                    >
                      <Eye className="h-3 w-3" /> {open ? 'Hide originals' : 'Show originals'}
                    </button>
                    {run.status === 'APPLIED' && (
                      <button
                        disabled={busyRunId === run.id}
                        onClick={() => rollback(run)}
                        className="btn-secondary px-2.5 py-1.5 text-[11px]"
                      >
                        <RotateCcw className="h-3 w-3" /> {busyRunId === run.id ? 'Rolling back…' : 'Roll back'}
                      </button>
                    )}
                  </div>
                  {run.rolledBackAt && <p className="mt-1 text-[11px] text-slate-400">Rolled back {formatDate(run.rolledBackAt)}</p>}
                  {open && (
                    <div className="mt-3 space-y-3">
                      {run.items.map((item) => (
                        <div key={item.questionId} className="rounded-xl bg-slate-50 p-3 text-[11px] dark:bg-white/[0.03]">
                          <p className="font-semibold">#{item.questionId} · {item.title}</p>
                          {item.reasons.length > 0 && <p className="mt-1 text-slate-500">{item.reasons.join(' · ')}</p>}
                          <div className="mt-2 grid gap-3 lg:grid-cols-2">
                            <div>
                              <p className="mb-1 flex items-center gap-1 font-semibold text-amber-700 dark:text-amber-300">
                                {item.rolledBackAt ? <RotateCcw className="h-3 w-3" /> : <XCircle className="h-3 w-3" />}
                                Preserved original
                              </p>
                              <SectionsPreview sections={item.original} />
                            </div>
                            <div>
                              <p className="mb-1 flex items-center gap-1 font-semibold text-emerald-700 dark:text-emerald-300">
                                <CheckCircle2 className="h-3 w-3" /> Consolidated
                              </p>
                              <SectionsPreview sections={item.consolidated} />
                            </div>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}
