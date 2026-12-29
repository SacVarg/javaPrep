import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import SqlPage from '../pages/SqlPage';
import type { SqlExerciseDetail, SqlExerciseSummary } from '../types/api';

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
  solutionSql: 'SELECT DISTINCT salary AS second_highest_salary FROM employees ORDER BY salary DESC OFFSET 1 LIMIT 1;',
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
let bookmarkBodies: unknown[];
let fetchMock: ReturnType<typeof vi.fn>;

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function installFetchMock() {
  progressBodies = [];
  bookmarkBodies = [];
  fetchMock = vi.fn().mockImplementation(async (url: string, init?: RequestInit) => {
    if (url === '/api/sql-exercises') return jsonResponse([summary]);
    if (url === '/api/sql-exercises/second-highest-salary') return jsonResponse(detail);
    if (url === '/api/progress' && init?.method === 'PUT') {
      progressBodies.push(JSON.parse(String(init.body)));
      return jsonResponse({});
    }
    if (url === '/api/bookmarks' && init?.method === 'POST') {
      bookmarkBodies.push(JSON.parse(String(init.body)));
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

describe('SqlPage static learning workflow', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('shows the exercise content and keeps the SQL answer collapsed until View SQL Answer is opened', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderSqlPage();

    expect(await screen.findByRole('heading', { name: 'Second Highest Salary' })).toBeInTheDocument();
    expect(screen.getByText('Return the second highest distinct salary.')).toBeInTheDocument();
    expect(screen.getByText(/CREATE TABLE employees/)).toBeInTheDocument();
    expect(screen.getByText(/INSERT INTO employees/)).toBeInTheDocument();
    expect(screen.getAllByText(/80000/).length).toBeGreaterThan(0);

    expect(screen.queryByText(detail.solutionSql)).not.toBeInTheDocument();
    expect(screen.queryByText('Offset skips the top salary.')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('SQL editor')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Run SQL/i })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'View SQL Answer' }));

    expect(await screen.findByText(detail.solutionSql)).toBeInTheDocument();
    expect(screen.getByText('Offset skips the top salary.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Hide SQL Answer' })).toBeInTheDocument();
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('/run'))).toBe(false);
  });

  it('shows hints, records progress and bookmarks without any runner UI', async () => {
    installFetchMock();
    const user = userEvent.setup();
    renderSqlPage();

    await screen.findByRole('heading', { name: 'Second Highest Salary' });
    await user.click(screen.getByRole('button', { name: 'Show hint' }));
    expect(screen.getByText(detail.hint!)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Still learning/i }));
    await waitFor(() => expect(progressBodies).toHaveLength(1));
    expect(progressBodies[0]).toEqual({ entityType: 'SQL_EXERCISE', entityId: 4, status: 'LEARNING' });

    await user.click(screen.getByRole('button', { name: /Bookmark/i }));
    await waitFor(() => expect(bookmarkBodies).toHaveLength(1));
    expect(bookmarkBodies[0]).toEqual({ entityType: 'SQL_EXERCISE', entityId: 4 });
  });
});
