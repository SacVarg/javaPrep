import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import PlaygroundPage from '../pages/PlaygroundPage';
import type { PlaygroundExerciseDetail, PlaygroundExerciseSummary, PlaygroundRunResult } from '../types/api';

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

const exerciseSummary: PlaygroundExerciseSummary = {
  id: 1,
  slug: 'java-sum-two-numbers',
  title: 'Sum Two Numbers',
  language: 'JAVA',
  difficulty: 'EASY',
  topic: 'Java Basics',
  summary: 'Read two integers and print their sum.',
  sampleCount: 1,
};

const exerciseDetail: PlaygroundExerciseDetail = {
  id: 1,
  slug: 'java-sum-two-numbers',
  title: 'Sum Two Numbers',
  language: 'JAVA',
  difficulty: 'EASY',
  topic: 'Java Basics',
  description: 'Read two integers from standard input and print their sum.\n\nKeep the class named Main.',
  starterCode: 'public class Main { /* starter */ }',
  solutionCode: 'public class Main { public static void main(String[] args) { /* solution */ } }',
  hints: ['Use Scanner.nextInt() for both numbers.', 'Print the sum with System.out.println.'],
  samples: [
    {
      id: 11,
      input: '2 3\n',
      expectedOutput: '5\n',
      explanation: '2 + 3 = 5.',
    },
  ],
};

let runPayload: PlaygroundRunResult;
let capturedRunBody: Record<string, unknown> | null;

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  capturedRunBody = null;
  const fetchMock = vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/playground/exercises') return jsonResponse([exerciseSummary]);
    if (url === '/api/playground/exercises/java-sum-two-numbers') return jsonResponse(exerciseDetail);
    if (url === '/api/playground/run' && init?.method === 'POST') {
      capturedRunBody = JSON.parse(String(init.body));
      return jsonResponse(runPayload);
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function renderPlayground() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/playground']}>
        <PlaygroundPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('PlaygroundPage', () => {
  beforeEach(() => {
    localStorage.clear();
    runPayload = {
      status: 'UNAVAILABLE',
      language: 'JAVA',
      stdout: '',
      stderr: '',
      compilerOutput: '',
      durationMs: 0,
      timedOut: false,
      executed: false,
      expectedOutput: '5\n',
      outputMatches: null,
      comparisonMessage: 'Not compared because no code was executed.',
      message: 'The isolated sandbox runner is not enabled on this deployment (PLAYGROUND_RUNNER_ENABLED=false). No code was executed.',
    };
  });

  it('loads exercises, starter code, sample input/output, and starts with sample comparison selected', async () => {
    installFetchMock();
    renderPlayground();

    expect(await screen.findByRole('heading', { name: 'Sum Two Numbers' })).toBeInTheDocument();
    expect(screen.getByText(/Read two integers from standard input/)).toBeInTheDocument();
    expect(screen.getByLabelText('Code editor')).toHaveValue(exerciseDetail.starterCode);
    expect(screen.getByLabelText('Code editor')).toHaveAttribute('data-language', 'java');
    expect(screen.getByLabelText('Standard input (stdin)')).toHaveValue('2 3\n');
    expect(screen.getByText('Expected output')).toBeInTheDocument();
    expect(screen.getByText('5')).toBeInTheDocument();
    expect(screen.getByText('Sample 1')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Run Code/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Reset Code/i })).toBeInTheDocument();
  });

  it('shows a clear UNAVAILABLE result when the isolated runner is disabled and never fakes output', async () => {
    const fetchMock = installFetchMock();
    const user = userEvent.setup();
    renderPlayground();

    await screen.findByRole('heading', { name: 'Sum Two Numbers' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText(/Execution is unavailable on this deployment/)).toBeInTheDocument();
    expect(screen.getAllByText(/no code was executed/i).length).toBeGreaterThan(0);
    expect(screen.getByText(/PLAYGROUND_RUNNER_ENABLED=false/)).toBeInTheDocument();
    expect(screen.queryByText('Standard output (stdout)')).not.toBeInTheDocument();
    expect(screen.queryByText('(no output)')).not.toBeInTheDocument();
    expect(screen.getByText(/Not compared because no code was executed/)).toBeInTheDocument();

    const runCall = fetchMock.mock.calls.find(([url]) => url === '/api/playground/run');
    expect(runCall).toBeTruthy();
    expect(capturedRunBody).toEqual({
      language: 'JAVA',
      code: exerciseDetail.starterCode,
      stdin: '2 3\n',
      exerciseSlug: 'java-sum-two-numbers',
      sampleId: 11,
    });
  });

  it('renders stdout and a successful expected-output comparison from the isolated runner', async () => {
    runPayload = {
      status: 'COMPLETED',
      language: 'JAVA',
      stdout: '5\n',
      stderr: '',
      compilerOutput: '',
      exitCode: 0,
      durationMs: 42,
      timedOut: false,
      executed: true,
      expectedOutput: '5\n',
      outputMatches: true,
      comparisonMessage: 'Your output matches the expected output.',
      message: 'Executed in the isolated sandbox.',
    };
    installFetchMock();
    const user = userEvent.setup();
    renderPlayground();

    await screen.findByRole('heading', { name: 'Sum Two Numbers' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText('Your output matches the expected output.')).toBeInTheDocument();
    expect(screen.getByText('Standard output (stdout)')).toBeInTheDocument();
    expect(screen.getByText('42 ms · exit 0')).toBeInTheDocument();
    expect(screen.queryByText(/Execution is unavailable/)).not.toBeInTheDocument();
  });

  it('renders compiler errors, stderr, and mismatched-output feedback', async () => {
    runPayload = {
      status: 'FAILED',
      language: 'JAVA',
      stdout: '4\n',
      stderr: 'warning on stderr',
      compilerOutput: 'Main.java:1: error: ";" expected',
      exitCode: 1,
      durationMs: 88,
      timedOut: false,
      executed: true,
      expectedOutput: '5\n',
      outputMatches: false,
      comparisonMessage: 'Your output does not match the expected output. Compare stdout with the sample expected output.',
      message: 'Compilation failed.',
    };
    installFetchMock();
    const user = userEvent.setup();
    renderPlayground();

    await screen.findByRole('heading', { name: 'Sum Two Numbers' });
    await user.click(screen.getByRole('button', { name: /Run Code/i }));

    expect(await screen.findByText(/does not match the expected output/)).toBeInTheDocument();
    expect(screen.getByText('Compiler output')).toBeInTheDocument();
    expect(screen.getByText('Main.java:1: error: ";" expected')).toBeInTheDocument();
    expect(screen.getByText('Standard error (stderr)')).toBeInTheDocument();
    expect(screen.getByText('warning on stderr')).toBeInTheDocument();
  });

  it('supports editing drafts, resetting code, revealing/loading the solution, and custom stdin', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderPlayground();

    await screen.findByRole('heading', { name: 'Sum Two Numbers' });
    const editor = screen.getByLabelText('Code editor');
    fireEvent.change(editor, { target: { value: 'class Main {}' } });
    expect(localStorage.getItem('academy_playground_java-sum-two-numbers')).toBe('class Main {}');

    await user.click(screen.getByRole('button', { name: /Reset Code/i }));
    expect(screen.getByLabelText('Code editor')).toHaveValue(exerciseDetail.starterCode);
    expect(localStorage.getItem('academy_playground_java-sum-two-numbers')).toBe(exerciseDetail.starterCode);

    const stdin = screen.getByLabelText('Standard input (stdin)');
    await user.clear(stdin);
    await user.type(stdin, '9 9');
    expect(screen.getByText(/Custom input — comparison off/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Run Code/i }));
    await waitFor(() =>
      expect(capturedRunBody).toMatchObject({
        stdin: '9 9',
        sampleId: null,
        exerciseSlug: 'java-sum-two-numbers',
      }),
    );

    await user.click(screen.getByRole('button', { name: /Reveal sample solution/i }));
    expect(screen.getByText(exerciseDetail.solutionCode)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Load sample solution into editor/i }));
    expect(screen.getByLabelText('Code editor')).toHaveValue(exerciseDetail.solutionCode);
    expect(localStorage.getItem('academy_playground_java-sum-two-numbers')).toBe(exerciseDetail.solutionCode);
  });

  it('reveals hints progressively', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderPlayground();

    await screen.findByRole('heading', { name: 'Sum Two Numbers' });
    await user.click(screen.getByRole('button', { name: /Show hints/i }));
    expect(screen.queryByText(/Use Scanner\.nextInt/)).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Reveal hint 1 of 2/i }));
    expect(screen.getByText(/Use Scanner\.nextInt/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /Reveal hint 2 of 2/i }));
    expect(screen.getByText(/Print the sum with System\.out\.println/)).toBeInTheDocument();
  });
});
