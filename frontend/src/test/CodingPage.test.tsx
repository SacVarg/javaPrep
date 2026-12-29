import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import CodingPage from '../pages/CodingPage';
import { NAV_GROUPS } from '../components/nav';
import type { CodingProblemSummary, PageResponse } from '../types/api';

const problem: CodingProblemSummary = {
  id: 1,
  slug: 'two-sum',
  title: 'Two Sum',
  topic: 'Arrays & Hashing',
  difficulty: 'EASY',
  tags: ['arrays', 'hashmap'],
  status: 'NOT_STARTED',
  bookmarked: false,
};

const bookmarkedProblem: CodingProblemSummary = {
  id: 2,
  slug: 'valid-parentheses',
  title: 'Valid Parentheses',
  topic: 'Stacks',
  difficulty: 'EASY',
  tags: ['stack', 'string'],
  status: 'LEARNING',
  bookmarked: true,
};

const page: PageResponse<CodingProblemSummary> = {
  content: [problem, bookmarkedProblem],
  page: 0,
  size: 100,
  totalElements: 2,
  totalPages: 1,
  first: true,
  last: true,
};

function jsonResponse(body: unknown) {
  return new Response(JSON.stringify(body), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function renderCoding() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/coding']}>
        <CodingPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('CodingPage practice list', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string) => {
      if (url.startsWith('/api/coding/problems')) return jsonResponse(page);
      return new Response(JSON.stringify({ message: 'not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }));
  });

  it('keeps one Coding Practice navigation entry with no Playground or execution menu item', () => {
    const items = NAV_GROUPS.flatMap((group) => group.items);
    expect(items.some((item) => item.to === '/playground')).toBe(false);
    expect(items.some((item) => item.to === '/coding' && item.label === 'Coding Practice')).toBe(true);
    expect(items.some((item) => /playground/i.test(item.label))).toBe(false);
  });

  it('shows the problem list with topic, difficulty, progress and bookmarks without a playground tab', async () => {
    renderCoding();

    expect(await screen.findByRole('heading', { name: 'Coding Practice' })).toBeInTheDocument();
    expect(await screen.findByText('Two Sum')).toBeInTheDocument();
    expect(screen.getByText('Valid Parentheses')).toBeInTheDocument();
    expect(screen.getAllByText('Arrays & Hashing').length).toBeGreaterThan(0);
    expect(screen.getByLabelText('Bookmarked')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Java Playground/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Problems/i })).not.toBeInTheDocument();
    expect(screen.queryByText(/Playground/i)).not.toBeInTheDocument();
  });
});
