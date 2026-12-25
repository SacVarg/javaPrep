import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle, CheckCircle2, RefreshCw, RotateCcw, ShieldCheck, Trash2, XCircle,
} from 'lucide-react';
import { api } from '../../services/api';
import type {
  CleanupAppliedArchive, CleanupApplyResult, CleanupArchivedQuestion, CleanupAuditEntry,
  CleanupCategoryChange, CleanupDuplicateGroup, CleanupNeedsReviewItem, CleanupPreview,
  CleanupQuestionRef, CleanupRestoreResult, CleanupReverseResult, CleanupRunView,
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

function QuestionRefLine({ q, muted = false }: { q: CleanupQuestionRef; muted?: boolean }) {
  return (
    <div className={`rounded-lg border p-2.5 text-xs ${muted ? 'border-slate-200 bg-slate-50 dark:border-white/10 dark:bg-white/[0.02]' : 'border-indigo-200 bg-indigo-50/50 dark:border-indigo-500/30 dark:bg-indigo-500/10'}`}>
      <div className="flex flex-wrap items-center gap-1.5">
        <span className="font-semibold">#{q.id} · {q.title}</span>
        <span className={`badge ${q.publicationStatus === 'PUBLISHED' ? 'bg-emerald-500/10 text-emerald-600' : 'bg-amber-500/10 text-amber-600'}`}>{q.publicationStatus}</span>
        {q.frequentlyAsked && <Tag>frequently asked</Tag>}
      </div>
      <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
        {q.subjectTitle ?? 'Unknown subject'}{q.topicTitle ? ` · ${q.topicTitle}` : ''} · completeness score {q.completenessScore}
      </p>
    </div>
  );
}

function DuplicateGroups({ title, groups, tone }: {
  title: string; groups: CleanupDuplicateGroup[]; tone: 'exact' | 'similar';
}) {
  if (groups.length === 0) return null;
  return (
    <div className="card p-5">
      <h2 className="mb-3 text-sm font-bold">{title} ({groups.length} group{groups.length === 1 ? '' : 's'})</h2>
      <div className="space-y-3">
        {groups.map((group) => (
          <div key={group.key} className={`rounded-xl border p-3.5 ${tone === 'exact' ? 'border-rose-200 dark:border-rose-500/30' : 'border-amber-200 dark:border-amber-500/30'}`}>
            <div className="mb-2 flex flex-wrap items-center gap-2 text-xs">
              <span className={`badge ${tone === 'exact' ? 'bg-rose-500/10 text-rose-600' : 'bg-amber-500/10 text-amber-700'}`}>
                {tone === 'exact' ? 'Exact duplicate group' : 'Potential similar duplicate group'}
              </span>
              <span className="text-slate-500">Score {group.maxScore}</span>
              <span className="text-slate-500">{group.reasons.join('; ')}</span>
            </div>
            <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wide text-slate-400">Retained question</p>
            <QuestionRefLine q={group.retained} />
            <p className="mb-1.5 mt-3 text-[11px] font-semibold uppercase tracking-wide text-slate-400">
              Duplicate{group.duplicates.length === 1 ? '' : 's'} to archive ({group.duplicates.length})
            </p>
            <div className="space-y-2">
              {group.duplicates.map((d) => <QuestionRefLine key={d.id} q={d} muted />)}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function CategoryChangeRows({ changes }: { changes: CleanupCategoryChange[] }) {
  if (changes.length === 0) return <p className="text-xs text-slate-500">No confident category corrections.</p>;
  return (
    <div className="space-y-2">
      {changes.map((c) => (
        <div key={c.questionId} className="rounded-xl border border-slate-200 p-3 text-xs dark:border-white/10">
          <p className="font-semibold">#{c.questionId} · {c.title}</p>
          <div className="mt-1 flex flex-wrap items-center gap-2">
            <span className="rounded-md bg-rose-500/10 px-2 py-0.5 text-[11px] text-rose-600">
              {c.currentSubjectTitle ?? 'Unknown'}{c.currentTopicTitle ? ` / ${c.currentTopicTitle}` : ''}
            </span>
            <span className="text-slate-400">→</span>
            <span className="rounded-md bg-emerald-500/10 px-2 py-0.5 text-[11px] text-emerald-600">
              {c.recommendedSubjectTitle ?? 'Unknown'}{c.recommendedTopicTitle ? ` / ${c.recommendedTopicTitle}` : ''}
            </span>
            <span className="text-[11px] text-slate-500">confidence {c.confidence}</span>
          </div>
          <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">{c.reason}</p>
          {c.evidence.length > 0 && <p className="mt-1 text-[10px] text-slate-400">Evidence: {c.evidence.join(' · ')}</p>}
        </div>
      ))}
    </div>
  );
}

function NeedsReviewRows({ items }: { items: CleanupNeedsReviewItem[] }) {
  if (items.length === 0) return <p className="text-xs text-slate-500">No questions need manual review.</p>;
  return (
    <div className="max-h-[440px] space-y-2 overflow-y-auto pr-1">
      {items.map((item) => (
        <div key={item.questionId} className="rounded-xl border border-amber-200 p-3 text-xs dark:border-amber-500/30">
          <p className="font-semibold">#{item.questionId} · {item.title}</p>
          <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
            Current: {item.currentSubjectTitle ?? 'Unknown'}{item.currentTopicTitle ? ` / ${item.currentTopicTitle}` : ''}
            {item.suggestedSubjectTitle ? ` · Suggested: ${item.suggestedSubjectTitle}${item.suggestedTopicTitle ? ` / ${item.suggestedTopicTitle}` : ''}` : ''}
            {' '}· confidence {item.confidence}
          </p>
          <p className="mt-1 text-[11px] text-amber-700 dark:text-amber-300">{item.reason}</p>
          {item.evidence.length > 0 && <p className="mt-1 text-[10px] text-slate-400">Evidence: {item.evidence.join(' · ')}</p>}
        </div>
      ))}
    </div>
  );
}

function AppliedArchiveRows({ rows }: { rows: CleanupAppliedArchive[] }) {
  if (rows.length === 0) return null;
  return (
    <div className="mt-2 space-y-1.5">
      {rows.map((r) => (
        <div key={r.questionId} className="rounded-lg bg-slate-50 p-2 text-[11px] dark:bg-white/[0.03]">
          <span className="font-semibold">#{r.questionId} {r.title}</span> archived as duplicate of retained #{r.retainedQuestionId} {r.retainedTitle}
          <span className="text-slate-500"> · {r.groupType} · score {r.score} · {r.reasons.join('; ')}</span>
        </div>
      ))}
    </div>
  );
}

export default function CleanupTab({ setToast }: { setToast: (t: ToastState) => void }) {
  const queryClient = useQueryClient();
  const [applying, setApplying] = useState(false);
  const [busyRunId, setBusyRunId] = useState<number | null>(null);
  const [busyArchivedId, setBusyArchivedId] = useState<number | null>(null);

  const previewQuery = useQuery({
    queryKey: ['cleanup-preview'],
    queryFn: () => api<CleanupPreview>('/api/admin/question-bank/cleanup/preview'),
  });
  const runsQuery = useQuery({
    queryKey: ['cleanup-runs'],
    queryFn: () => api<CleanupRunView[]>('/api/admin/question-bank/cleanup/runs'),
  });
  const archivedQuery = useQuery({
    queryKey: ['cleanup-archived'],
    queryFn: () => api<CleanupArchivedQuestion[]>('/api/admin/question-bank/cleanup/archived'),
  });
  const auditQuery = useQuery({
    queryKey: ['cleanup-audit'],
    queryFn: () => api<CleanupAuditEntry[]>('/api/admin/question-bank/cleanup/audit', { params: { limit: 50 } }),
  });

  const preview = previewQuery.data;
  const isLoading = previewQuery.isLoading;
  const error = previewQuery.error;

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['cleanup-preview'] });
    queryClient.invalidateQueries({ queryKey: ['cleanup-runs'] });
    queryClient.invalidateQueries({ queryKey: ['cleanup-archived'] });
    queryClient.invalidateQueries({ queryKey: ['cleanup-audit'] });
    queryClient.invalidateQueries({ queryKey: ['admin-questions'] });
    queryClient.invalidateQueries({ queryKey: ['questions'] });
    queryClient.invalidateQueries({ queryKey: ['subjects'] });
    queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
  };

  const refreshAll = () => {
    previewQuery.refetch();
    runsQuery.refetch();
    archivedQuery.refetch();
    auditQuery.refetch();
  };

  const applyCleanup = async () => {
    if (!preview) return;
    const ok = window.confirm(
      `Confirm deterministic cleanup?\n\n`
      + `• Archive ${preview.duplicatesToArchive} duplicate question${preview.duplicatesToArchive === 1 ? '' : 's'} (never permanently deleted; the most complete copy per group is retained)\n`
      + `• Update ${preview.recommendedCategoryChangesCount} confidently misclassified categor${preview.recommendedCategoryChangesCount === 1 ? 'y' : 'ies'}\n`
      + `• Leave ${preview.needsReviewCount} uncertain question${preview.needsReviewCount === 1 ? '' : 's'} marked Needs Review without guessing\n\n`
      + `Every change is recorded in audit history and can be restored or reversed.`,
    );
    if (!ok) return;
    setApplying(true);
    try {
      const result = await api<CleanupApplyResult>('/api/admin/question-bank/cleanup/apply', {
        method: 'POST',
        body: { fingerprint: preview.fingerprint },
      });
      setToast({ message: result.message, tone: 'success' });
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setApplying(false);
    }
  };

  const reverseRun = async (run: CleanupRunView) => {
    const ok = window.confirm(
      `Reverse cleanup run #${run.id}?\n\nThis restores ${run.archivedCount} archived question${run.archivedCount === 1 ? '' : 's'} and reverts ${run.categoryChangeCount} category change${run.categoryChangeCount === 1 ? '' : 's'} that are still in the state applied by this run.`,
    );
    if (!ok) return;
    setBusyRunId(run.id);
    try {
      const result = await api<CleanupReverseResult>(`/api/admin/question-bank/cleanup/runs/${run.id}/reverse`, { method: 'POST' });
      setToast({ message: result.message, tone: 'success' });
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setBusyRunId(null);
    }
  };

  const restoreQuestion = async (archived: CleanupArchivedQuestion) => {
    const q = archived.question;
    if (!window.confirm(`Restore "${q.title}" to the active question bank? Its answers, code, references and metadata are preserved.`)) return;
    setBusyArchivedId(q.id);
    try {
      const result = await api<CleanupRestoreResult>(`/api/admin/question-bank/cleanup/archived/${q.id}/restore`, { method: 'POST' });
      setToast({ message: result.message, tone: 'success' });
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setBusyArchivedId(null);
    }
  };

  return (
    <div className="space-y-5">
      <div className="card p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="max-w-3xl">
            <h2 className="flex items-center gap-2 text-sm font-bold"><ShieldCheck className="h-4 w-4 text-indigo-500" /> Deterministic Question Bank Cleanup</h2>
            <p className="mt-1.5 text-xs leading-5 text-slate-500 dark:text-slate-400">
              No AI or external services are used. The preview is read-only and applies the same normalization, exact/near-duplicate similarity and taxonomy rules used by creation/import warnings.
              Confirming archives duplicate questions (never deletes them), preserves the most complete copy per group, updates only confident category corrections, leaves uncertain items as Needs Review, and logs every change in audit history.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button onClick={refreshAll} className="btn-secondary px-3 py-2 text-xs"><RefreshCw className="h-3.5 w-3.5" /> Refresh analysis</button>
            <button
              onClick={applyCleanup}
              disabled={!preview || preview.alreadyClean || applying}
              className="btn-primary px-3 py-2 text-xs"
              title={!preview ? 'Preview is required before confirming' : preview.alreadyClean ? 'No changes to apply' : 'Archive duplicates and apply confident category corrections'}
            >
              <CheckCircle2 className="h-3.5 w-3.5" /> {applying ? 'Applying cleanup…' : 'Confirm & apply cleanup'}
            </button>
          </div>
        </div>

        {isLoading ? <Loading label="Analyzing the question bank…" /> : error ? (
          <div className="mt-4"><ErrorState message={(error as Error).message} onRetry={() => previewQuery.refetch()} /></div>
        ) : preview ? (
          <>
            <div className="mt-5 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
              <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">Questions analyzed</p>
                <p className="mt-1 text-2xl font-bold">{preview.totalAnalyzed}</p>
              </div>
              <div className="rounded-xl bg-rose-500/10 p-3">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-rose-500">Exact duplicates</p>
                <p className="mt-1 text-2xl font-bold text-rose-600">{preview.exactDuplicatesToArchive}</p>
                <p className="text-[11px] text-slate-500">to archive · {preview.exactDuplicateGroupsCount} group{preview.exactDuplicateGroupsCount === 1 ? '' : 's'}</p>
              </div>
              <div className="rounded-xl bg-amber-500/10 p-3">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-amber-600">Potential similar duplicates</p>
                <p className="mt-1 text-2xl font-bold text-amber-600">{preview.similarDuplicatesToArchive}</p>
                <p className="text-[11px] text-slate-500">to archive · {preview.similarDuplicateGroupsCount} group{preview.similarDuplicateGroupsCount === 1 ? '' : 's'}</p>
              </div>
              <div className="rounded-xl bg-indigo-500/10 p-3">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-indigo-500">Category corrections</p>
                <p className="mt-1 text-2xl font-bold text-indigo-600">{preview.recommendedCategoryChangesCount}</p>
                <p className="text-[11px] text-slate-500">{preview.incorrectCategoriesCount} incorrect categor{preview.incorrectCategoriesCount === 1 ? 'y' : 'ies'}</p>
              </div>
              <div className="rounded-xl bg-sky-500/10 p-3">
                <p className="text-[10px] font-semibold uppercase tracking-wide text-sky-600">Needs Review</p>
                <p className="mt-1 text-2xl font-bold text-sky-600">{preview.needsReviewCount}</p>
                <p className="text-[11px] text-slate-500">left unchanged · not guessed</p>
              </div>
            </div>
            <div className={`mt-4 flex flex-wrap items-center gap-2 rounded-xl p-3 text-xs ${preview.alreadyClean ? 'bg-emerald-500/10 text-emerald-700 dark:text-emerald-300' : 'bg-amber-500/10 text-amber-800 dark:text-amber-200'}`}>
              {preview.alreadyClean ? <CheckCircle2 className="h-4 w-4" /> : <AlertCircle className="h-4 w-4" />}
              <span>
                {preview.alreadyClean
                  ? 'No duplicate archiving or confident category corrections remain. Confirming again is a safe no-op.'
                  : `Preview generated ${formatDate(preview.generatedAt)}. Nothing has been changed yet. Confirm to archive ${preview.duplicatesToArchive} duplicate${preview.duplicatesToArchive === 1 ? '' : 's'} and update ${preview.recommendedCategoryChangesCount} categor${preview.recommendedCategoryChangesCount === 1 ? 'y' : 'ies'}.`}
              </span>
              <span className="ml-auto font-mono text-[10px] text-slate-400">plan {preview.fingerprint.slice(0, 12)}</span>
            </div>
          </>
        ) : null}
      </div>

      {preview && !error && (
        <>
          <DuplicateGroups title="Exact duplicate groups" groups={preview.exactDuplicateGroups} tone="exact" />
          <DuplicateGroups title="Potential similar duplicate groups" groups={preview.similarDuplicateGroups} tone="similar" />

          <div className="card p-5">
            <h2 className="mb-3 text-sm font-bold">Incorrect categories · recommended category changes ({preview.recommendedCategoryChanges.length})</h2>
            <CategoryChangeRows changes={preview.recommendedCategoryChanges} />
          </div>

          <div className="card p-5">
            <h2 className="mb-1 text-sm font-bold">Needs Review ({preview.needsReviewItems.length})</h2>
            <p className="mb-3 text-xs text-slate-500 dark:text-slate-400">These questions have weak or ambiguous taxonomy evidence. Cleanup never guesses a category for them; review them manually in Question Review.</p>
            <NeedsReviewRows items={preview.needsReviewItems} />
          </div>
        </>
      )}

      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold">Applied cleanup runs ({runsQuery.data?.length ?? 0})</h2>
        {runsQuery.isLoading ? <Loading label="Loading cleanup runs…" /> : runsQuery.error ? (
          <ErrorState message={(runsQuery.error as Error).message} onRetry={() => runsQuery.refetch()} />
        ) : (runsQuery.data ?? []).length === 0 ? (
          <EmptyState icon={<ShieldCheck className="h-5 w-5" />} title="No cleanup has been applied yet" description="A preview is always required first. Confirmed cleanup runs appear here with everything they changed." />
        ) : (
          <div className="space-y-3">
            {(runsQuery.data ?? []).map((run) => (
              <div key={run.id} className="rounded-xl border border-slate-200 p-3.5 text-xs dark:border-white/10">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-bold">Run #{run.id}</span>
                  <span className={`badge ${run.status === 'REVERSED' ? 'bg-slate-500/10 text-slate-500' : 'bg-emerald-500/10 text-emerald-600'}`}>{run.status}</span>
                  <span className="text-slate-500">{formatDate(run.createdAt)}</span>
                  <span className="text-slate-500">archived {run.archivedCount} · category changes {run.categoryChangeCount} · needs review {run.needsReviewCount}</span>
                  {run.status === 'APPLIED' && (
                    <button disabled={busyRunId === run.id} onClick={() => reverseRun(run)} className="btn-secondary ml-auto px-2.5 py-1.5 text-[11px]">
                      <RotateCcw className="h-3 w-3" /> {busyRunId === run.id ? 'Reversing…' : 'Reverse run'}
                    </button>
                  )}
                </div>
                {run.reversedAt && <p className="mt-1 text-[11px] text-slate-400">Reversed {formatDate(run.reversedAt)}</p>}
                <AppliedArchiveRows rows={run.archivedQuestions} />
                {run.categoryChanges.length > 0 && (
                  <div className="mt-2 space-y-1.5">
                    {run.categoryChanges.map((c) => (
                      <div key={c.questionId} className="rounded-lg bg-slate-50 p-2 text-[11px] dark:bg-white/[0.03]">
                        <span className="font-semibold">#{c.questionId} {c.title}</span>: {c.currentSubjectSlug}/{c.currentTopicSlug} → {c.recommendedSubjectSlug}/{c.recommendedTopicSlug} (confidence {c.confidence})
                      </div>
                    ))}
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold">Archived questions ({archivedQuery.data?.length ?? 0})</h2>
        <p className="mb-3 text-xs text-slate-500 dark:text-slate-400">Archived duplicates are excluded from all learner lists and can be restored at any time with their answers, code, references and metadata intact.</p>
        {archivedQuery.isLoading ? <Loading label="Loading archived questions…" /> : archivedQuery.error ? (
          <ErrorState message={(archivedQuery.error as Error).message} onRetry={() => archivedQuery.refetch()} />
        ) : (archivedQuery.data ?? []).length === 0 ? (
          <p className="text-xs text-slate-500">No archived questions.</p>
        ) : (
          <div className="space-y-2">
            {(archivedQuery.data ?? []).map((a) => (
              <div key={a.question.id} className="flex flex-wrap items-start justify-between gap-3 rounded-xl border border-slate-200 p-3 text-xs dark:border-white/10">
                <div className="min-w-0 flex-1">
                  <p className="font-semibold">#{a.question.id} · {a.question.title}</p>
                  <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">
                    Archived {formatDate(a.archivedAt)}{a.archivedByRunId ? ` · run #${a.archivedByRunId}` : ''}{a.archiveReason ? ` · ${a.archiveReason}` : ''}
                  </p>
                  <p className="mt-1 text-[11px] text-slate-500">{a.question.subjectTitle ?? 'Unknown'}{a.question.topicTitle ? ` · ${a.question.topicTitle}` : ''}</p>
                </div>
                <button disabled={busyArchivedId === a.question.id} onClick={() => restoreQuestion(a)} className="btn-secondary px-2.5 py-1.5 text-[11px]">
                  <RotateCcw className="h-3 w-3" /> {busyArchivedId === a.question.id ? 'Restoring…' : 'Restore question'}
                </button>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="card p-5">
        <h2 className="mb-3 text-sm font-bold">Cleanup audit history ({auditQuery.data?.length ?? 0})</h2>
        {auditQuery.isLoading ? <Loading label="Loading audit history…" /> : auditQuery.error ? (
          <ErrorState message={(auditQuery.error as Error).message} onRetry={() => auditQuery.refetch()} />
        ) : (auditQuery.data ?? []).length === 0 ? (
          <p className="text-xs text-slate-500">No cleanup audit entries yet.</p>
        ) : (
          <div className="max-h-[380px] overflow-y-auto">
            <table className="w-full min-w-[760px] text-left text-[11px]">
              <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-400 dark:bg-white/[0.03]">
                <tr><th className="px-3 py-2">When</th><th className="px-3 py-2">Action</th><th className="px-3 py-2">Entity</th><th className="px-3 py-2">Details</th><th className="px-3 py-2">Admin</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-white/[0.05]">
                {(auditQuery.data ?? []).map((entry) => (
                  <tr key={entry.id} className="align-top">
                    <td className="whitespace-nowrap px-3 py-2 text-slate-500">{formatDate(entry.createdAt)}</td>
                    <td className="px-3 py-2 font-semibold">{entry.action}</td>
                    <td className="px-3 py-2">{entry.entityType ?? '—'}{entry.entityId != null ? ` #${entry.entityId}` : ''}</td>
                    <td className="max-w-[420px] break-words px-3 py-2 text-slate-500 dark:text-slate-400">{entry.details ?? '—'}</td>
                    <td className="px-3 py-2 text-slate-500">{entry.userId ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
