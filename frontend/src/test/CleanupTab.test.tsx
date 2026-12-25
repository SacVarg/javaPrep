import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import CleanupTab from '../pages/admin/CleanupTab';
import type {
  CleanupArchivedQuestion, CleanupAuditEntry, CleanupPreview, CleanupRunView,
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

let state: {
  preview: CleanupPreview;
  runs: CleanupRunView[];
  archived: CleanupArchivedQuestion[];
  auditEntries: CleanupAuditEntry[];
  applyCalls: Array<Record<string, unknown>>;
  restoreCalls: string[];
  reverseCalls: string[];
};

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/admin/question-bank/cleanup/preview') return jsonResponse(state.preview);
    if (url === '/api/admin/question-bank/cleanup/runs') return jsonResponse(state.runs);
    if (url === '/api/admin/question-bank/cleanup/archived') return jsonResponse(state.archived);
    if (url.startsWith('/api/admin/question-bank/cleanup/audit')) return jsonResponse(state.auditEntries);
    if (url === '/api/admin/question-bank/cleanup/apply' && init?.method === 'POST') {
      state.applyCalls.push(JSON.parse(String(init.body)));
      state.preview = cleanPreview;
      state.runs = [appliedRun];
      state.archived = archived;
      state.auditEntries = audit;
      return jsonResponse({
        runId: 5,
        appliedAt: '2026-12-24T10:05:00.000Z',
        archivedCount: 1,
        categoryChangeCount: 1,
        needsReviewCount: 1,
        message: 'Archived 1 duplicate and updated 1 confident category.',
        run: appliedRun,
        refreshedPreview: cleanPreview,
      });
    }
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
      state.preview = { ...basePreview, fingerprint: 'fingerprint-after-reverse' };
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
      preview: basePreview,
      runs: [appliedRun],
      archived,
      auditEntries: audit,
      applyCalls: [],
      restoreCalls: [],
      reverseCalls: [],
    };
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    installFetchMock();
  });

  it('shows preview totals, retained vs duplicate questions, category corrections, needs-review items and auditability', async () => {
    renderCleanup();

    expect(await screen.findByText('Deterministic Question Bank Cleanup')).toBeInTheDocument();
    expect(await screen.findByText('12')).toBeInTheDocument();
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
    expect(screen.getByText(/Cleanup never guesses a category/)).toBeInTheDocument();

    expect(screen.getByText('QUESTION_CLEANUP_APPLIED')).toBeInTheDocument();
    expect(screen.getByText(/Archived 1 duplicate and updated 1 category/)).toBeInTheDocument();
    expect(screen.getByText(/Run #5/)).toBeInTheDocument();
  });

  it('confirms with the preview fingerprint, sends no mutations during preview, and refreshes to an already-clean state', async () => {
    const user = userEvent.setup();
    const { setToast } = renderCleanup();

    await screen.findByText(/Nothing has been changed yet/);
    expect(state.applyCalls).toHaveLength(0);

    await user.click(screen.getByRole('button', { name: /Confirm & apply cleanup/i }));

    await waitFor(() => expect(state.applyCalls).toEqual([{ fingerprint: 'fingerprint-abc123456789' }]));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('Archive 1 duplicate'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('Leave 1 uncertain question'));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('never permanently deleted'));
    await waitFor(() => expect(setToast).toHaveBeenCalledWith({
      message: 'Archived 1 duplicate and updated 1 confident category.',
      tone: 'success',
    }));
    await waitFor(() => expect(screen.getByRole('button', { name: /Confirm & apply cleanup/i })).toBeDisabled());
    expect(await screen.findByText(/Confirming again is a safe no-op/)).toBeInTheDocument();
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

  it('keeps confirm disabled when the bank is already clean', async () => {
    state.preview = cleanPreview;
    state.archived = [];
    renderCleanup();

    expect(await screen.findByText(/Confirming again is a safe no-op/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Confirm & apply cleanup/i })).toBeDisabled();
  });
});
