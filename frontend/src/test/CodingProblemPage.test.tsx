import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CodingProblemPage from '../pages/CodingProblemPage';
import type { CodingProblemDetail, CodingRunResult } from '../types/api';

vi.mock('../components/CodeEditor', () => ({
  default: ({
    value,
    onChange,
    language,
  }: {
    value?: string;
    onChange?: (value: string) => void;
    language?: string;
  }) => (
    <textarea
      aria-label="Code editor"
      data-language={language}
      value={value ?? ''}
      onChange={(e) => onChange?.(e.target.value)}
    />
  ),
}));

const detail: CodingProblemDetail = {
  id: 7,
  slug: 'two-sum',
  title: 'Two Sum',
  topic: 'Arrays & Hashing',
  difficulty: 'EASY',
  description: 'Return the indices of two numbers that add up to target.',
  constraints: '2 <= nums.length <= 10^4',
  inputFormat: 'Line 1: nums. Line 2: target.',
  outputFormat: 'Two space-separated indices.',
  exampleInput: '2 7 11 15\n9',
  exampleOutput: '0 1',
  starterCode: 'public class Solution { public int[] twoSum(int[] nums, int target) { return new int[]{}; } }',
  hints: ['Use a HashMap.'],
  expectedApproach: 'One pass hash map.',
  timeComplexity: 'O(n)',
  spaceComplexity: 'O(n)',
  edgeCases: ['Duplicate values'],
  explanation: 'Store seen values.',
  testCases: [
    { input: '2 7 11 15\n9', expectedOutput: '0 1', explanation: 'Classic example' },
    { input: '3 2 4\n6', expectedOutput: '1 2', explanation: 'Complement lookup' },
  ],
  tags: ['arrays', 'hashmap'],
  progress: {
    entityType: 'CODING_PROBLEM',
    entityId: 7,
    status: 'NOT_STARTED',
    attemptsCount: 0,
    correctCount: 0,
    intervalDays: 0,
    easeFactor: 2.5,
    repetitions: 0,
  },
  bookmarked: false,
};

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  const captured: { runBody: Record<string, unknown> | null } = { runBody: null };
  const fetchMock = vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url.startsWith('/api/coding/problems/two-sum') && !url.endsWith('/run') && (!init?.method || init.method === 'GET')) {
      return jsonResponse(detail);
    }
    if (url === '/api/coding/problems/two-sum/run' && init?.method === 'POST') {
      captured.runBody = JSON.parse(String(init.body));
      return jsonResponse(runResponse);
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return captured;
}

let runResponse: CodingRunResult;

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/coding/two-sum']}>
        <Routes>
          <Route path="/coding/:slug" element={<CodingProblemPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('CodingProblemPage execution', () => {
  beforeEach(() => {
    localStorage.clear();
    runResponse = {
      status: 'COMPLETED',
      language: 'JAVA',
      executed: true,
      compilerOutput: '',
      durationMs: 120,
      passedCount: 2,
      totalCount: 2,
      allPassed: true,
      timedOut: false,
      message: 'All 2 sample test cases passed.',
      cases: [
        {
          index: 1,
          input: '2 7 11 15\n9',
          expectedOutput: '0 1',
          actualOutput: '0 1\n',
          stderr: '',
          compilerOutput: '',
          exitCode: 0,
          durationMs: 60,
          timedOut: false,
          passed: true,
          skipped: false,
          message: 'Executed in the isolated sandbox.',
        },
        {
          index: 2,
          input: '3 2 4\n6',
          expectedOutput: '1 2',
          actualOutput: '1 2\n',
          stderr: '',
          compilerOutput: '',
          exitCode: 0,
          durationMs: 60,
          timedOut: false,
          passed: true,
          skipped: false,
          message: 'Executed in the isolated sandbox.',
        },
      ],
    };
  });

  it('edits the skeleton draft, resets code, runs it, and shows passed test cases', async () => {
    const captured = installFetchMock();
    const user = userEvent.setup();
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Two Sum' })).toBeInTheDocument();
    const editor = screen.getByLabelText('Code editor');
    expect(editor).toHaveValue(detail.starterCode);

    const solution = 'public class Solution { public int[] twoSum(int[] nums, int target) { return new int[]{0, 1}; } }';
    fireEvent.change(editor, { target: { value: solution } });
    expect(localStorage.getItem('academy_code_two-sum')).toBe(solution);

    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText('All tests passed (2/2)')).toBeInTheDocument();
    expect(screen.getByText('All 2 sample test cases passed.')).toBeInTheDocument();
    expect(screen.getAllByText('Passed')).toHaveLength(2);
    expect(captured.runBody).toEqual({ code: solution });

    await user.click(screen.getByRole('button', { name: /Reset Code/i }));
    expect(screen.getByLabelText('Code editor')).toHaveValue(detail.starterCode);
    expect(screen.queryByText('All 2 sample test cases passed.')).not.toBeInTheDocument();
  });

  it('shows compiler errors and marks remaining test cases as not run', async () => {
    runResponse = {
      status: 'FAILED',
      language: 'JAVA',
      executed: true,
      compilerOutput: 'Solution.java:1: error: class, interface, or enum expected',
      durationMs: 35,
      passedCount: 0,
      totalCount: 2,
      allPassed: false,
      timedOut: false,
      message: 'Compilation failed. Fix the compiler errors and run again.',
      cases: [
        {
          index: 1,
          input: '2 7 11 15\n9',
          expectedOutput: '0 1',
          actualOutput: '',
          stderr: '',
          compilerOutput: 'Solution.java:1: error: class, interface, or enum expected',
          exitCode: 1,
          durationMs: 35,
          timedOut: false,
          passed: false,
          skipped: false,
          message: 'Compilation failed.',
        },
        {
          index: 2,
          input: '3 2 4\n6',
          expectedOutput: '1 2',
          actualOutput: '',
          stderr: '',
          compilerOutput: 'Solution.java:1: error: class, interface, or enum expected',
          exitCode: null,
          durationMs: 0,
          timedOut: false,
          passed: false,
          skipped: true,
          message: 'Not run because compilation failed.',
        },
      ],
    };
    installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText('0/2 passed')).toBeInTheDocument();
    expect(screen.getByText('Compilation failed. Fix the compiler errors and run again.')).toBeInTheDocument();
    expect(screen.getByText('Compiler output')).toBeInTheDocument();
    expect(screen.getAllByText('Solution.java:1: error: class, interface, or enum expected').length).toBeGreaterThan(0);
    expect(screen.getByText('Not run')).toBeInTheDocument();
    expect(screen.getByText('Not run because compilation failed.')).toBeInTheDocument();
  });

  it('shows runtime errors and failed output comparisons per test case', async () => {
    runResponse = {
      status: 'FAILED',
      language: 'JAVA',
      executed: true,
      compilerOutput: '',
      durationMs: 90,
      passedCount: 0,
      totalCount: 2,
      allPassed: false,
      timedOut: false,
      message: '0 of 2 sample test cases passed.',
      cases: [
        {
          index: 1,
          input: '2 7 11 15\n9',
          expectedOutput: '0 1',
          actualOutput: '0 0\n',
          stderr: '',
          compilerOutput: '',
          exitCode: 0,
          durationMs: 45,
          timedOut: false,
          passed: false,
          skipped: false,
          message: 'Executed in the isolated sandbox.',
        },
        {
          index: 2,
          input: '3 2 4\n6',
          expectedOutput: '1 2',
          actualOutput: '',
          stderr: 'java.lang.ArrayIndexOutOfBoundsException: Index 4',
          compilerOutput: '',
          exitCode: 1,
          durationMs: 45,
          timedOut: false,
          passed: false,
          skipped: false,
          message: 'Executed in the isolated sandbox.',
        },
      ],
    };
    installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText('0/2 passed')).toBeInTheDocument();
    expect(screen.getByText('Standard error (stderr)')).toBeInTheDocument();
    expect(screen.getByText(/ArrayIndexOutOfBoundsException/)).toBeInTheDocument();
    expect(screen.getAllByText('Failed')).toHaveLength(2);
  });

  it('runs custom stdin with optional expected-output comparison through the same coding endpoint', async () => {
    runResponse = {
      status: 'COMPLETED',
      language: 'JAVA',
      executed: true,
      compilerOutput: '',
      durationMs: 74,
      passedCount: 1,
      totalCount: 1,
      allPassed: true,
      timedOut: false,
      message: 'Your output matches the expected output.',
      cases: [
        {
          index: 1,
          input: '2 7 11 15\n9',
          expectedOutput: '0 1',
          actualOutput: '0 1\n',
          stderr: '',
          compilerOutput: '',
          exitCode: 0,
          durationMs: 32,
          timedOut: false,
          passed: true,
          skipped: false,
          message: 'Executed in the isolated sandbox.',
        },
      ],
    };
    const captured = installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });
    fireEvent.change(screen.getByLabelText('Standard input (stdin)'), { target: { value: '2 7 11 15\n9' } });
    fireEvent.change(screen.getByLabelText('Expected output (optional)'), { target: { value: '0 1' } });
    await user.click(screen.getByRole('button', { name: /Run with stdin/i }));

    expect(await screen.findByText('Your output matches the expected output.')).toBeInTheDocument();
    expect(screen.getByText('Custom run result')).toBeInTheDocument();
    expect(screen.getByText('Passed')).toBeInTheDocument();
    expect(screen.getByText('74 ms · exit 0')).toBeInTheDocument();
    expect(screen.getByText('Standard output (stdout)')).toBeInTheDocument();
    expect(screen.getAllByText('0 1').length).toBeGreaterThan(0);
    expect(captured.runBody).toEqual({
      code: detail.starterCode,
      stdin: '2 7 11 15\n9',
      expectedOutput: '0 1',
    });
  });

  it('shows a clear unavailable warning when the isolated runner is disabled', async () => {
    runResponse = {
      status: 'UNAVAILABLE',
      language: 'JAVA',
      executed: false,
      compilerOutput: '',
      durationMs: 0,
      passedCount: 0,
      totalCount: 2,
      allPassed: false,
      timedOut: false,
      cases: [],
      message: 'The isolated sandbox runner is not enabled on this deployment (PLAYGROUND_RUNNER_ENABLED=false). No code was executed.',
    };
    installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText('Execution is unavailable on this deployment — no code was executed.')).toBeInTheDocument();
    expect(screen.getByText(/PLAYGROUND_RUNNER_ENABLED=false/)).toBeInTheDocument();
    expect(screen.queryByText('All tests passed (2/2)')).not.toBeInTheDocument();
  });
});
