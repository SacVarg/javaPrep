import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import CleanupTab from '../pages/admin/CleanupTab';
import type {
  CleanupArchivedQuestion, CleanupAuditEntry, CleanupJobView, CleanupPreview, CleanupRunView,
} from '../types/api';

const retained = {
  id: 10,
  slug: 'java-hashmap-retained',
  title: 'How does HashMap handle collisions?',
  subjectId: 1,
  subjectSlug: 'core-java',
  subjectTitle: 'Core Java',
  topicId: 2,
  topicSlug: 'collections',
  topicTitle: 'Collections',
  publicationStatus: 'PUBLISHED' as const,
  frequentlyAsked: true,
  completenessScore: 420,
  archived: false,
};

const duplicate = {
  id: 11,
  slug: 'java-hashmap-duplicate',
  title: 'How does HashMap handle collision?',
  subjectId: 1,
  subjectSlug: 'core-java',
  subjectTitle: 'Core Java',
  topicId: 2,
  topicSlug: 'collections',
  topicTitle: 'Collections',
  publicationStatus: 'DRAFT' as const,
  frequentlyAsked: false,
  completenessScore: 210,
  archived: false,
};

const basePreview: CleanupPreview = {
  generatedAt: '2026-12-24T10:00:00.000Z',
  totalAnalyzed: 12,
  duplicateGroupsCount: 1,
  duplicatesToArchive: 1,
  exactDuplicateGroupsCount: 0,
  exactDuplicatesToArchive: 0,
  similarDuplicateGroupsCount: 1,
  similarDuplicatesToArchive: 1,
  incorrectCategoriesCount: 1,
  recommendedCategoryChangesCount: 1,
  needsReviewCount: 1,
  exactDuplicateGroups: [],
  similarDuplicateGroups: [
    {
      key: 'similar:10,11',
      type: 'SIMILAR',
      retained,
      duplicates: [duplicate],
      maxScore: 0.91,
      reasons: ['high combined title and answer similarity'],
    },
  ],
  incorrectCategories: [],
  recommendedCategoryChanges: [
    {
      questionId: 20,
      title: 'What is a PostgreSQL partial index?',
      currentSubjectId: 2,
      currentSubjectTitle: 'Java Concurrency',
      currentTopicId: 5,
      currentTopicTitle: 'Locks',
      recommendedSubjectId: 6,
      recommendedSubjectSlug: 'databases',
      recommendedSubjectTitle: 'Databases',
      recommendedTopicId: 9,
      recommendedTopicSlug: 'indexes',
      recommendedTopicTitle: 'Indexes',
      confidence: 0.88,
      reason: 'Question title and answer mention PostgreSQL index predicates.',
      evidence: ['postgresql', 'partial index', 'predicate'],
    },
  ],
  needsReviewItems: [
    {
      questionId: 30,
      title: 'What is backpressure?',
      currentSubjectId: 3,
      currentSubjectTitle: 'Java Concurrency',
      currentTopicId: 7,
      currentTopicTitle: 'Reactive',
      confidence: 0.4,
      reason: 'Ambiguous taxonomy evidence; left unchanged for manual review.',
      evidence: ['flow control'],
    },
  ],
  fingerprint: 'fingerprint-abc123456789',
  alreadyClean: false,
};

const appliedRun: CleanupRunView = {
  id: 5,
  createdBy: 1,
  createdAt: '2026-12-24T10:05:00.000Z',
  fingerprint: 'fingerprint-abc123456789',
  status: 'APPLIED',
  archivedCount: 1,
  categoryChangeCount: 1,
  exactDuplicateCount: 0,
  similarDuplicateCount: 1,
  needsReviewCount: 1,
  archivedQuestions: [
    {
      questionId: 11,
      slug: duplicate.slug,
      title: duplicate.title,
      retainedQuestionId: 10,
      retainedTitle: retained.title,
      groupType: 'SIMILAR',
      score: 0.91,
      reasons: ['high combined title and answer similarity'],
    },
  ],
  categoryChanges: [
    {
      questionId: 20,
      title: 'What is a PostgreSQL partial index?',
      currentSubjectSlug: 'java-concurrency',
      currentTopicSlug: 'locks',
      recommendedSubjectSlug: 'databases',
      recommendedTopicSlug: 'indexes',
      confidence: 0.88,
    } as never,
  ],
};

const archived: CleanupArchivedQuestion[] = [
  {
    question: { ...duplicate, archived: true, archivedAt: '2026-12-24T10:05:00.000Z' },
    archivedByRunId: 5,
    archiveReason: 'Similar duplicate archived by deterministic cleanup run #5',
    archivedAt: '2026-12-24T10:05:00.000Z',
    archivedBy: 1,
  },
];

const audit: CleanupAuditEntry[] = [
  {
    id: 1,
    userId: 1,
    action: 'QUESTION_CLEANUP_APPLIED',
    entityType: 'CLEANUP_RUN',
    entityId: 5,
    details: 'Archived 1 duplicate and updated 1 category',
    createdAt: '2026-12-24T10:05:00.000Z',
  },
];

const cleanPreview: CleanupPreview = {
  ...basePreview,
  duplicateGroupsCount: 0,
  duplicatesToArchive: 0,
  similarDuplicateGroupsCount: 0,
  similarDuplicatesToArchive: 0,
  incorrectCategoriesCount: 0,
  recommendedCategoryChangesCount: 0,
  needsReviewCount: 0,
  similarDuplicateGroups: [],
  recommendedCategoryChanges: [],
  needsReviewItems: [],
  alreadyClean: true,
  fingerprint: 'fingerprint-clean000000',
};

function makeJob(overrides: Partial<CleanupJobView> = {}): CleanupJobView {
  return {
    id: 7,
    createdBy: 1,
    createdAt: '2026-12-24T10:00:00.000Z',
    updatedAt: '2026-12-24T10:00:01.000Z',
    startedAt: '2026-12-24T10:00:00.100Z',
    analysisCompletedAt: '2026-12-24T10:00:01.000Z',
    status: 'READY_TO_APPLY',
    phase: 'READY',
    fingerprint: basePreview.fingerprint,
    totalQuestions: 12,
    processedQuestions: 12,
    progressPercent: 100,
    duplicateGroupsCount: 1,
    duplicatesToArchive: 1,
    categoryCorrectionsCount: 1,
    needsReviewCount: 1,
    errorCount: 0,
    lastError: null,
    preview: basePreview,
    applyTotal: 0,
    applyProcessed: 0,
    archivedAppliedCount: 0,
    categoryChangesAppliedCount: 0,
    runId: null,
    run: null,
    resultMessage: null,
    ...overrides,
  };
}

const readyJob = makeJob();

const applyingJob = makeJob({
  status: 'APPLYING',
  phase: 'ARCHIVE',
  progressPercent: 50,
  applyTotal: 2,
  applyProcessed: 1,
  archivedAppliedCount: 1,
  categoryChangesAppliedCount: 0,
  runId: 5,
  run: { ...appliedRun, status: 'APPLYING', archivedCount: 1, categoryChangeCount: 0 },
});

const completedJob = makeJob({
  status: 'COMPLETED',
  phase: 'DONE',
  progressPercent: 100,
  applyTotal: 2,
  applyProcessed: 2,
  archivedAppliedCount: 1,
  categoryChangesAppliedCount: 1,
  runId: 5,
  run: appliedRun,
  completedAt: '2026-12-24T10:05:00.000Z',
  resultMessage: 'Archived 1 duplicate and updated 1 category.',
});

const queuedJob = makeJob({
  id: 8,
  status: 'QUEUED',
  phase: 'SNAPSHOT',
  progressPercent: 0,
  fingerprint: null,
  totalQuestions: 12,
  processedQuestions: 0,
  duplicateGroupsCount: 0,
  duplicatesToArchive: 0,
  categoryCorrectionsCount: 0,
  needsReviewCount: 0,
  preview: null,
});

let state: {
  job: CleanupJobView | null;
  runs: CleanupRunView[];
  archived: CleanupArchivedQuestion[];
  auditEntries: CleanupAuditEntry[];
  startCalls: Array<Record<string, unknown>>;
  resumeCalls: number[];
  applyCalls: Array<{ jobId: number; body: Record<string, unknown> }>;
  restoreCalls: string[];
  reverseCalls: string[];
  completeOnNextLatest: CleanupJobView | null;
  pendingLatestGets: number;
};

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/admin/question-bank/cleanup/jobs/latest') {
      if (state.completeOnNextLatest) {
        state.pendingLatestGets -= 1;
        if (state.pendingLatestGets <= 0) {
          state.job = state.completeOnNextLatest;
          state.completeOnNextLatest = null;
          state.runs = [appliedRun];
          state.archived = archived;
          state.auditEntries = audit;
        }
      }
      if (!state.job) return new Response(null, { status: 204 });
      return jsonResponse(state.job);
    }
    if (url === '/api/admin/question-bank/cleanup/jobs' && init?.method === 'POST') {
      state.startCalls.push(JSON.parse(String(init.body)));
      state.job = queuedJob;
      return jsonResponse(state.job);
    }
    const applyMatch = url.match(/^\/api\/admin\/question-bank\/cleanup\/jobs\/(\d+)\/apply$/);
    if (applyMatch && init?.method === 'POST') {
      state.applyCalls.push({ jobId: Number(applyMatch[1]), body: JSON.parse(String(init.body)) });
      state.job = applyingJob;
      state.completeOnNextLatest = completedJob;
      state.pendingLatestGets = 2;
      return jsonResponse(applyingJob);
    }
    const resumeMatch = url.match(/^\/api\/admin\/question-bank\/cleanup\/jobs\/(\d+)\/resume$/);
    if (resumeMatch && init?.method === 'POST') {
      state.resumeCalls.push(Number(resumeMatch[1]));
      if (state.job) {
        const applying = state.job.runId != null || state.job.applyTotal > 0;
        state.job = {
          ...state.job,
          status: applying ? 'APPLYING' : 'QUEUED',
          phase: applying ? state.job.phase : 'SNAPSHOT',
          lastError: null,
        };
      }
      return jsonResponse(state.job);
    }
    if (url === '/api/admin/question-bank/cleanup/runs') return jsonResponse(state.runs);
    if (url === '/api/admin/question-bank/cleanup/archived') return jsonResponse(state.archived);
    if (url.startsWith('/api/admin/question-bank/cleanup/audit')) return jsonResponse(state.auditEntries);
    const restoreMatch = url.match(/^\/api\/admin\/question-bank\/cleanup\/archived\/(\d+)\/restore$/);
    if (restoreMatch && init?.method === 'POST') {
      state.restoreCalls.push(restoreMatch[1]);
      state.archived = [];
      return jsonResponse({
        questionId: Number(restoreMatch[1]),
        slug: duplicate.slug,
        title: duplicate.title,
        restored: true,
        message: `Restored question #${restoreMatch[1]} to the active bank.`,
      });
    }
    const reverseMatch = url.match(/^\/api\/admin\/question-bank\/cleanup\/runs\/(\d+)\/reverse$/);
    if (reverseMatch && init?.method === 'POST') {
      state.reverseCalls.push(reverseMatch[1]);
      state.runs = [{ ...appliedRun, status: 'REVERSED', reversedAt: '2026-12-24T10:10:00.000Z' }];
      state.archived = [];
      state.job = makeJob({ preview: { ...basePreview, fingerprint: 'fingerprint-after-reverse' } });
      return jsonResponse({
        runId: 5,
        alreadyReversed: false,
        restoredQuestions: 1,
        revertedCategoryChanges: 1,
        skipped: 0,
        message: 'Reversed cleanup run #5.',
        run: state.runs[0],
      });
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  }));
}

function renderCleanup() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const setToast = vi.fn();
  render(
    <QueryClientProvider client={queryClient}>
      <CleanupTab setToast={setToast} />
    </QueryClientProvider>,
  );
  return { setToast };
}

describe('CleanupTab', () => {
  beforeEach(() => {
    state = {
      job: readyJob,
      runs: [appliedRun],
      archived,
      auditEntries: audit,
      startCalls: [],
      resumeCalls: [],
      applyCalls: [],
      restoreCalls: [],
      reverseCalls: [],
      completeOnNextLatest: null,
      pendingLatestGets: 0,
    };
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    installFetchMock();
  });

  it('restores a saved ready analysis and shows preview totals, duplicate groups, categories, needs review and auditability', async () => {
    renderCleanup();

    expect(await screen.findByText('Question Bank Cleanup')).toBeInTheDocument();
    expect(await screen.findByText('Ready to apply')).toBeInTheDocument();
    expect(screen.getByText('12')).toBeInTheDocument();
    expect(screen.getByText(/Potential similar duplicates/)).toBeInTheDocument();
    expect(screen.getAllByText(/Potential similar duplicate group/).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/How does HashMap handle collisions\?/).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/How does HashMap handle collision\?/).length).toBeGreaterThan(0);
    expect(screen.getByText(/Retained question/)).toBeInTheDocument();
    expect(screen.getByText(/duplicate to archive \(1\)/i)).toBeInTheDocument();

    expect(screen.getByText(/Java Concurrency \/ Locks/)).toBeInTheDocument();
    expect(screen.getByText(/Databases \/ Indexes/)).toBeInTheDocument();
    expect(screen.getAllByText(/confidence 0\.88/).length).toBeGreaterThan(0);

    expect(screen.getByText(/Ambiguous taxonomy evidence; left unchanged for manual review/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'About Needs Review' }));
    expect(screen.getByText(/Cleanup never guesses a category/)).toBeInTheDocument();

    expect(screen.getByText('QUESTION_CLEANUP_APPLIED')).toBeInTheDocument();
    expect(screen.getByText(/Archived 1 duplicate and updated 1 category/)).toBeInTheDocument();
    expect(screen.getByText(/Run #5/)).toBeInTheDocument();
  });

  it('starts a persistent background analysis job immediately when none has been saved', async () => {
    state.job = null;
    state.runs = [];
    state.archived = [];
    state.auditEntries = [];
    const user = userEvent.setup();
    const { setToast } = renderCleanup();

    expect(await screen.findByText(/No cleanup analysis has been saved yet/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Analyze question bank/i }));

    await waitFor(() => expect(state.startCalls).toEqual([{ refresh: false }]));
    expect(await screen.findByText('Queued')).toBeInTheDocument();
    expect(screen.getByText(/Job #8/)).toBeInTheDocument();
    expect(setToast).toHaveBeenCalledWith({ message: 'Cleanup analysis job #8 queued.', tone: 'success' });
  });

  it('confirms with the job fingerprint, shows applying progress, polls to completion and refreshes history', async () => {
    const user = userEvent.setup();
    const { setToast } = renderCleanup();

    await screen.findByText(/Nothing has been changed yet/);
    expect(state.applyCalls).toHaveLength(0);

    await user.click(screen.getByRole('button', { name: /Confirm & apply cleanup/i }));

    await waitFor(() => expect(state.applyCalls).toEqual([
      { jobId: 7, body: { fingerprint: 'fingerprint-abc123456789' } },
    ]));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('Archive 1 duplicate'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('Leave 1 uncertain question'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('never permanently deleted'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('saved batches'));

    expect(await screen.findByText('Applying changes')).toBeInTheDocument();
    expect(screen.getByText(/1 \/ 2 operations/)).toBeInTheDocument();
    expect(screen.getByText(/Archived 1 duplicate · 0 category changes applied/)).toBeInTheDocument();

    expect(await screen.findByText('Completed', {}, { timeout: 4000 })).toBeInTheDocument();
    await waitFor(() => expect(setToast).toHaveBeenCalledWith({
      message: 'Archived 1 duplicate and updated 1 category.',
      tone: 'success',
    }));
    expect(screen.getByText(/2 \/ 2 operations/)).toBeInTheDocument();
    expect(screen.getByText(/Archived 1 duplicate · 1 category change applied/)).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText('Applied cleanup runs (1)')).toBeInTheDocument());
  });

  it('does not apply cleanup when the admin cancels confirmation', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false);
    const user = userEvent.setup();
    renderCleanup();

    await screen.findByText(/Nothing has been changed yet/);
    await user.click(screen.getByRole('button', { name: /Confirm & apply cleanup/i }));
    await waitFor(() => expect(window.confirm).toHaveBeenCalled());
    expect(state.applyCalls).toHaveLength(0);
  });

  it('shows the saved error for an interrupted analysis and resumes from the checkpoint', async () => {
    state.job = makeJob({
      status: 'INTERRUPTED',
      phase: 'COMPARE',
      progressPercent: 57,
      processedQuestions: 12,
      duplicateGroupsCount: 0,
      categoryCorrectionsCount: 0,
      preview: null,
      errorCount: 1,
      lastError: 'Cleanup job was interrupted by a server restart or outage. Saved progress will resume from the last checkpoint.',
    });
    const user = userEvent.setup();
    const { setToast } = renderCleanup();

    expect(await screen.findByText('Interrupted')).toBeInTheDocument();
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Cleanup job was interrupted');
    expect(alert).toHaveTextContent('Saved progress will resume from the last checkpoint.');
    expect(screen.getByText(/Questions processed: 12 \/ 12/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Resume analysis/i }));
    await waitFor(() => expect(state.resumeCalls).toEqual([7]));
    expect(await screen.findByText('Queued')).toBeInTheDocument();
    expect(setToast).toHaveBeenCalledWith({
      message: 'Resuming cleanup analysis job #7 from its last checkpoint.',
      tone: 'success',
    });
  });

  it('shows a sanitized failed-apply error and resumes applying from saved operation checkpoints', async () => {
    state.job = makeJob({
      status: 'FAILED',
      phase: 'READY',
      progressPercent: 50,
      applyTotal: 2,
      applyProcessed: 1,
      archivedAppliedCount: 1,
      categoryChangesAppliedCount: 0,
      runId: 5,
      run: { ...appliedRun, status: 'FAILED', archivedCount: 1, categoryChangeCount: 0 },
      errorCount: 1,
      lastError: 'Database timeout password=*** token=*** jdbc:***',
    });
    const user = userEvent.setup();
    renderCleanup();

    expect(await screen.findByText('Failed')).toBeInTheDocument();
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Cleanup job failed');
    expect(alert).toHaveTextContent('Database timeout password=*** token=*** jdbc:***');
    expect(screen.getByText(/1 \/ 2 operations/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start new analysis/i })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: /Resume apply/i }));
    await waitFor(() => expect(state.resumeCalls).toEqual([7]));
    expect(await screen.findByText('Applying changes')).toBeInTheDocument();
  });

  it('restores one archived question and reverses an applied cleanup run', async () => {
    const user = userEvent.setup();
    const { setToast } = renderCleanup();

    const archivedCard = (await screen.findByText('Archived questions (1)')).closest('.card') as HTMLElement;
    await user.click(within(archivedCard).getByRole('button', { name: /Restore question/i }));
    await waitFor(() => expect(state.restoreCalls).toEqual(['11']));
    expect(setToast).toHaveBeenCalledWith({
      message: 'Restored question #11 to the active bank.',
      tone: 'success',
    });

    const runsCard = screen.getByText('Applied cleanup runs (1)').closest('.card') as HTMLElement;
    await user.click(within(runsCard).getByRole('button', { name: /Reverse run/i }));
    await waitFor(() => expect(state.reverseCalls).toEqual(['5']));
    expect(setToast).toHaveBeenCalledWith({
      message: 'Reversed cleanup run #5.',
      tone: 'success',
    });
  });

  it('keeps confirm disabled when the saved plan is already clean', async () => {
    state.job = makeJob({ preview: cleanPreview, fingerprint: cleanPreview.fingerprint });
    state.runs = [];
    state.archived = [];
    renderCleanup();

    expect(await screen.findByText(/Confirming again is a safe no-op/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Confirm & apply cleanup/i })).toBeDisabled();
  });
});
