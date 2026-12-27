import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import AnswerConsolidationTab from '../pages/admin/AnswerConsolidationTab';
import type {
  AnswerConsolidationPreview,
  AnswerConsolidationRunView,
  AnswerSections,
} from '../types/api';

const shared = 'Use an immutable value object for money and validate inputs at the API boundary.';

const before: AnswerSections = {
  quick: shared,
  detailed: shared,
  realWorld: shared,
};

const after: AnswerSections = {
  quick: shared,
  detailed: '',
  realWorld: '',
};

const initialPreview: AnswerConsolidationPreview = {
  generatedAt: '2026-12-27T01:00:00.000Z',
  totalQuestionsScanned: 186,
  questionsChanged: 1,
  duplicateBlocksRemoved: 2,
  charsBefore: shared.length * 3,
  charsAfter: shared.length,
  items: [
    {
      questionId: 10,
      slug: 'money-value-object',
      title: 'How should money be represented in a domain model?',
      subjectSlug: 'core-java',
      subjectTitle: 'Core Java',
      publicationStatus: 'PUBLISHED',
      before,
      after,
      removedBlocks: 2,
      reasons: ['Consolidated duplicate answer sections into the interview-ready answer.'],
      charsBefore: shared.length * 3,
      charsAfter: shared.length,
    },
  ],
  fingerprint: 'fingerprint-plan-1234567890',
  alreadyConsolidated: false,
};

const refreshedPreview: AnswerConsolidationPreview = {
  ...initialPreview,
  generatedAt: '2026-12-27T01:01:00.000Z',
  questionsChanged: 0,
  duplicateBlocksRemoved: 0,
  charsBefore: shared.length * 3,
  charsAfter: shared.length * 3,
  items: [],
  fingerprint: 'fingerprint-empty-000000',
  alreadyConsolidated: true,
};

const appliedRun: AnswerConsolidationRunView = {
  id: 5,
  createdBy: 1,
  createdAt: '2026-12-27T01:01:00.000Z',
  updatedAt: '2026-12-27T01:01:00.000Z',
  fingerprint: initialPreview.fingerprint,
  status: 'APPLIED',
  questionsChanged: 1,
  sectionsBefore: 3,
  sectionsAfter: 1,
  charsBefore: shared.length * 3,
  charsAfter: shared.length,
  rolledBackAt: null,
  rolledBackBy: null,
  items: [
    {
      questionId: 10,
      slug: 'money-value-object',
      title: 'How should money be represented in a domain model?',
      original: before,
      consolidated: after,
      removedBlocks: 2,
      reasons: ['Consolidated duplicate answer sections into the interview-ready answer.'],
      rolledBackAt: null,
    },
  ],
};

const rolledBackRun: AnswerConsolidationRunView = {
  ...appliedRun,
  status: 'ROLLED_BACK',
  rolledBackAt: '2026-12-27T01:02:00.000Z',
  rolledBackBy: 1,
  items: appliedRun.items.map((item) => ({ ...item, rolledBackAt: '2026-12-27T01:02:00.000Z' })),
};

let phase: 'initial' | 'applied' | 'rolledBack';
let applyBodies: unknown[];
let rollbackCalls: number[];

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  phase = 'initial';
  applyBodies = [];
  rollbackCalls = [];
  vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/admin/question-bank/answer-consolidation/preview') {
      return jsonResponse(phase === 'applied' ? refreshedPreview : initialPreview);
    }
    if (url === '/api/admin/question-bank/answer-consolidation/apply' && init?.method === 'POST') {
      applyBodies.push(JSON.parse(String(init.body)));
      phase = 'applied';
      return jsonResponse({
        runId: 5,
        appliedAt: appliedRun.createdAt,
        questionsChanged: 1,
        message: 'Consolidated duplicate answer sections on 1 question. Originals were saved for rollback.',
        run: appliedRun,
        refreshedPreview,
      });
    }
    if (url === '/api/admin/question-bank/answer-consolidation/runs') {
      return jsonResponse(phase === 'applied' ? [appliedRun] : phase === 'rolledBack' ? [rolledBackRun] : []);
    }
    if (url === '/api/admin/question-bank/answer-consolidation/runs/5/rollback' && init?.method === 'POST') {
      rollbackCalls.push(5);
      phase = 'rolledBack';
      return jsonResponse({
        runId: 5,
        alreadyRolledBack: false,
        restoredQuestions: 1,
        skipped: 0,
        message: 'Rolled back consolidation run #5: restored 1 question.',
        run: rolledBackRun,
      });
    }
    if (url.startsWith('/api/admin/question-bank/answer-consolidation/runs/5')) {
      return jsonResponse(phase === 'rolledBack' ? rolledBackRun : appliedRun);
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  }));
}

function renderTab(setToast: (value: { message: string; tone: 'success' | 'error' } | null) => void) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <AnswerConsolidationTab setToast={setToast} />
    </QueryClientProvider>,
  );
}

describe('AnswerConsolidationTab', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    installFetchMock();
  });

  it('previews read-only diffs, applies with the fingerprint, shows preserved originals and rolls back', async () => {
    const user = userEvent.setup();
    const setToast = vi.fn();
    renderTab(setToast);

    expect(await screen.findByText('No answer consolidation applied yet')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Preview consolidation/i }));

    expect(await screen.findByText(/186 questions scanned · 1 need consolidation/)).toBeInTheDocument();
    expect(screen.getByText('Preview changes (1)')).toBeInTheDocument();
    expect(screen.getByText(/How should money be represented in a domain model\?/)).toBeInTheDocument();
    expect(screen.getByText(/nothing changed until you apply/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Inspect preview/i }));
    expect(screen.getAllByText('Before · Interview-ready answer').length).toBeGreaterThan(0);
    expect(screen.getAllByText(shared).length).toBeGreaterThan(0);
    expect(screen.getAllByText('(empty — removed duplicate)').length).toBeGreaterThan(0);

    await user.click(screen.getByRole('button', { name: 'Apply consolidation' }));
    await waitFor(() => expect(applyBodies).toEqual([{ fingerprint: initialPreview.fingerprint }]));
    expect(setToast).toHaveBeenLastCalledWith({
      message: 'Consolidated duplicate answer sections on 1 question. Originals were saved for rollback.',
      tone: 'success',
    });
    expect(await screen.findByText(/no changes to apply/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Apply consolidation' })).toBeDisabled();

    expect(await screen.findByText('Run #5')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Show originals/i }));
    expect(screen.getByText('Preserved original')).toBeInTheDocument();
    expect(screen.getByText('Consolidated')).toBeInTheDocument();
    expect(screen.getAllByText(shared).length).toBeGreaterThan(0);

    await user.click(screen.getByRole('button', { name: /Roll back/i }));
    await waitFor(() => expect(rollbackCalls).toEqual([5]));
    expect(setToast).toHaveBeenLastCalledWith({
      message: 'Rolled back consolidation run #5: restored 1 question.',
      tone: 'success',
    });
    expect(await screen.findByText('Rolled back')).toBeInTheDocument();
  });
});
