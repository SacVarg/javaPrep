import { beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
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

const page: PageResponse<CodingProblemSummary> = {
  content: [problem],
  page: 0,
  size: 100,
  totalElements: 1,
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

describe('CodingPage combined problems and playground', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.stubGlobal('fetch', vi.fn().mockImplementation(async (url: string) => {
      if (url.startsWith('/api/coding/problems')) return jsonResponse(page);
      if (url === '/api/playground/exercises') return jsonResponse([]);
      return new Response(JSON.stringify({ message: 'not found' }), {
        status: 404,
        headers: { 'Content-Type': 'application/json' },
      });
    }));
  });

  it('keeps one Coding Practice navigation entry and no separate Playground menu item', () => {
    const items = NAV_GROUPS.flatMap((group) => group.items);
    expect(items.some((item) => item.to === '/playground')).toBe(false);
    expect(items.some((item) => item.to === '/coding' && item.label === 'Coding Practice')).toBe(true);
  });

  it('shows problems by default and switches to the embedded Java Playground tab', async () => {
    const user = userEvent.setup();
    renderCoding();

    expect(await screen.findByRole('heading', { name: 'Coding Practice' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Problems/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Java Playground' })).toBeInTheDocument();
    expect(await screen.findByText('Two Sum')).toBeInTheDocument();
    expect(screen.queryByText('Coding Playground')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Java Playground' }));

    expect(await screen.findByText('No playground exercises yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Problems/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Java Playground' })).toBeInTheDocument();
  });
});
