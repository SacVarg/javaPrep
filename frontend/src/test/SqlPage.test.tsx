import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import SqlPage from '../pages/SqlPage';
import { runSqlExercise, type SqlRunOutcome } from '../utils/sqlRunner';
import type { SqlExerciseDetail, SqlExerciseSummary } from '../types/api';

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
      aria-label="SQL editor"
      data-language={language}
      value={value ?? ''}
      onChange={(e) => onChange?.(e.target.value)}
    />
  ),
}));

vi.mock('../utils/sqlRunner', () => ({
  runSqlExercise: vi.fn(),
}));

const runMock = vi.mocked(runSqlExercise);

const summary: SqlExerciseSummary = {
  id: 4,
  slug: 'second-highest-salary',
  title: 'Second Highest Salary',
  difficulty: 'EASY',
  topic: 'Subqueries',
  status: 'NOT_STARTED',
  bookmarked: false,
};

const detail: SqlExerciseDetail = {
  id: 4,
  slug: 'second-highest-salary',
  title: 'Second Highest Salary',
  difficulty: 'EASY',
  topic: 'Subqueries',
  description: 'Return the second highest distinct salary.',
  schemaSql: 'CREATE TABLE employees (id SERIAL PRIMARY KEY, name TEXT, salary INTEGER);',
  sampleDataSql: "INSERT INTO employees (name, salary) VALUES ('Alice', 100000), ('Bob', 80000);",
  expectedResult: 'second_highest_salary\n---------------------\n80000\n',
  hint: 'Use DISTINCT with OFFSET 1 LIMIT 1.',
  solutionSql: 'SELECT 80000 AS second_highest_salary;',
  explanation: 'Offset skips the top salary.',
  progress: {
    entityType: 'SQL_EXERCISE',
    entityId: 4,
    status: 'NOT_STARTED',
    attemptsCount: 0,
    correctCount: 0,
    intervalDays: 0,
    easeFactor: 2.5,
    repetitions: 0,
  },
  bookmarked: false,
};

let progressBodies: unknown[];

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  progressBodies = [];
  const fetchMock = vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/sql-exercises') return jsonResponse([summary]);
    if (url === '/api/sql-exercises/second-highest-salary') return jsonResponse(detail);
    if (url === '/api/progress' && init?.method === 'PUT') {
      progressBodies.push(JSON.parse(String(init.body)));
      return jsonResponse({});
    }
    return new Response(JSON.stringify({ message: 'not found' }), {
      status: 404,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function renderSqlPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/sql/second-highest-salary']}>
        <Routes>
          <Route path="/sql/:slug" element={<SqlPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const passedOutcome: SqlRunOutcome = {
  status: 'PASSED',
  message: 'Your result matches the expected output.',
  durationMs: 23,
  actual: { columns: ['second_highest_salary'], rows: [['80000']], command: 'SELECT' },
  expected: { columns: ['second_highest_salary'], rows: [['80000']] },
};

describe('SqlPage practice workflow', () => {
  beforeEach(() => {
    runMock.mockReset();
    localStorage.clear();
  });

  it('runs SQL in the isolated browser engine, shows results, resets the editor and keeps progress actions', async () => {
    installFetchMock();
    runMock.mockResolvedValue(passedOutcome);
    const user = userEvent.setup();
    renderSqlPage();

    expect(await screen.findByRole('heading', { name: 'Second Highest Salary' })).toBeInTheDocument();
    const editor = screen.getByLabelText('SQL editor');
    expect(editor).toHaveAttribute('data-language', 'sql');
    expect(editor).toHaveValue('');

    const query = 'SELECT 80000 AS second_highest_salary;';
    fireEvent.change(editor, { target: { value: query } });
    expect(localStorage.getItem('academy_sql_second-highest-salary')).toBe(query);

    await user.click(screen.getByRole('button', { name: /Run SQL/i }));

    expect(await screen.findByText('Your result matches the expected output.')).toBeInTheDocument();
    expect(screen.getByText('Passed')).toBeInTheDocument();
    expect(screen.getByText('23 ms')).toBeInTheDocument();
    expect(screen.getByText('Your result (1 row)')).toBeInTheDocument();
    expect(screen.getAllByText('80000').length).toBeGreaterThan(0);
    expect(runMock).toHaveBeenCalledWith({
      schemaSql: detail.schemaSql,
      sampleDataSql: detail.sampleDataSql,
      expectedResult: detail.expectedResult,
      sql: query,
    });

    await user.click(screen.getByRole('button', { name: /Reset/i }));
    expect(screen.getByLabelText('SQL editor')).toHaveValue('');
    expect(localStorage.getItem('academy_sql_second-highest-salary')).toBe('');
    expect(screen.queryByText('Your result matches the expected output.')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Still learning/i }));
    await waitFor(() => expect(progressBodies).toHaveLength(1));
    expect(progressBodies[0]).toEqual({ entityType: 'SQL_EXERCISE', entityId: 4, status: 'LEARNING' });
  });

  it('shows expected-vs-actual differences for a failed query and SQL errors separately', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderSqlPage();
    await screen.findByRole('heading', { name: 'Second Highest Salary' });

    fireEvent.change(screen.getByLabelText('SQL editor'), { target: { value: 'SELECT 100000 AS second_highest_salary;' } });
    runMock.mockResolvedValueOnce({
      status: 'FAILED',
      message: 'Row 1, column "second_highest_salary": expected 80000, got 100000.',
      durationMs: 17,
      actual: { columns: ['second_highest_salary'], rows: [['100000']], command: 'SELECT' },
      expected: { columns: ['second_highest_salary'], rows: [['80000']] },
    });
    await user.click(screen.getByRole('button', { name: /Run SQL/i }));

    expect(await screen.findByText('Failed')).toBeInTheDocument();
    expect(screen.getByText(/expected 80000, got 100000/)).toBeInTheDocument();
    expect(screen.getByText('Your result (1 row)')).toBeInTheDocument();
    expect(screen.getByText('Expected result')).toBeInTheDocument();

    runMock.mockResolvedValueOnce({
      status: 'ERROR',
      error: 'syntax error at or near "FROM"',
      message: 'syntax error at or near "FROM"',
      durationMs: 3,
    });
    await user.click(screen.getByRole('button', { name: /Run SQL/i }));

    expect(await screen.findByText('SQL error')).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('syntax error at or near "FROM"');
  });
});
