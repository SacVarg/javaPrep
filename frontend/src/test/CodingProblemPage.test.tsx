import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CodingProblemPage from '../pages/CodingProblemPage';
import type { CodingProblemDetail } from '../types/api';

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
  javaSolution: null,
};

const javaSolution = `class Solution {
  public int[] twoSum(int[] nums, int target) {
    Map<Integer, Integer> seen = new HashMap<>();
    for (int i = 0; i < nums.length; i++) {
      int need = target - nums[i];
      if (seen.containsKey(need)) return new int[]{seen.get(need), i};
      seen.put(nums[i], i);
    }
    return new int[]{};
  }
}`;

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

let fetchMock: ReturnType<typeof vi.fn>;
let attemptBodies: unknown[];

function installFetchMock() {
  attemptBodies = [];
  fetchMock = vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url.startsWith('/api/coding/problems/two-sum/attempts') && init?.method === 'POST') {
      attemptBodies.push(JSON.parse(String(init.body)));
      return jsonResponse({ attemptId: 1, progress: detail.progress });
    }
    if (url.startsWith('/api/coding/problems/two-sum')) {
      if (url.includes('includeSolution=true')) {
        return jsonResponse({ ...detail, javaSolution });
      }
      return jsonResponse(detail);
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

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

describe('CodingProblemPage static practice workflow', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('shows the problem and local draft editor without execution controls, and persists local edits', async () => {
    installFetchMock();
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Two Sum' })).toBeInTheDocument();
    expect(screen.getByText('Return the indices of two numbers that add up to target.')).toBeInTheDocument();
    expect(screen.getByText('Sample test cases')).toBeInTheDocument();

    const editor = screen.getByLabelText('Code editor');
    expect(editor).toHaveValue(detail.starterCode);

    const draft = 'public class Solution { public int[] twoSum(int[] nums, int target) { return new int[]{0, 1}; } }';
    fireEvent.change(editor, { target: { value: draft } });
    expect(localStorage.getItem('academy_code_two-sum')).toBe(draft);

    await userEvent.setup().click(screen.getByRole('button', { name: /Reset Code/i }));
    expect(screen.getByLabelText('Code editor')).toHaveValue(detail.starterCode);
    expect(localStorage.getItem('academy_code_two-sum')).toBe(detail.starterCode);

    expect(screen.queryByRole('button', { name: /Run Code/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Run with stdin/i })).not.toBeInTheDocument();
    expect(screen.queryByText(/sandbox|runner|Execution/i)).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('/run'))).toBe(false);
  });

  it('keeps the solution collapsed until View Solution is opened and then shows the full learning content', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });

    expect(screen.queryByText('Java solution')).not.toBeInTheDocument();
    expect(screen.queryByText(javaSolution)).not.toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('includeSolution=true'))).toBe(false);

    await user.click(screen.getByRole('button', { name: 'View Solution' }));

    expect(await screen.findByText('Java solution')).toBeInTheDocument();
    expect(screen.getAllByText(/class Solution/).length).toBeGreaterThan(0);
    expect(screen.getByText('One pass hash map.')).toBeInTheDocument();
    expect(screen.getByText('Store seen values.')).toBeInTheDocument();
    expect(screen.getByText('Time: O(n)')).toBeInTheDocument();
    expect(screen.getByText('Space: O(n)')).toBeInTheDocument();
    expect(screen.getByText('Duplicate values')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Hide Solution' })).toBeInTheDocument();
    await waitFor(() => {
      expect(fetchMock.mock.calls.some(([url]) => String(url).includes('includeSolution=true'))).toBe(true);
    });
  });

  it('records a self-reported attempt without submitting code for execution', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderPage();

    await screen.findByRole('heading', { name: 'Two Sum' });
    await user.click(screen.getByRole('button', { name: /I solved it/i }));

    await waitFor(() => expect(attemptBodies).toHaveLength(1));
    expect(attemptBodies[0]).toMatchObject({
      code: detail.starterCode,
      selfReportedPassed: true,
    });
    expect(screen.getByText('Attempt saved — problem marked mastered.')).toBeInTheDocument();
  });
});
