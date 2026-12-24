import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { DifficultyBadge, EmptyState, ProgressBar, RichText, StatusBadge } from '../components/ui';

describe('UI primitives', () => {
  it('renders difficulty and status badges with readable labels', () => {
    render(
      <div>
        <DifficultyBadge value="EASY" />
        <DifficultyBadge value="HARD" />
        <DifficultyBadge value="EXPERT" />
        <StatusBadge value="NEEDS_REVISION" />
      </div>,
    );
    expect(screen.getByText('Basic')).toBeInTheDocument();
    expect(screen.getByText('Advanced')).toBeInTheDocument();
    expect(screen.getByText('Expert')).toBeInTheDocument();
    expect(screen.getByText('Needs revision')).toBeInTheDocument();
  });

  it('renders a clamped progress bar width', () => {
    const { container } = render(<ProgressBar value={140} />);
    const fill = container.querySelector('.bg-gradient-to-r') as HTMLElement;
    expect(fill.style.width).toBe('100%');
  });

  it('renders inline code, bold text and fenced code blocks without executing markup', () => {
    const md = 'Use **happens-before** with `volatile`.\n\n```java\nint x = 1;\n```';
    render(<RichText text={md} />);
    expect(screen.getByText('happens-before').tagName).toBe('STRONG');
    expect(screen.getByText('volatile').tagName).toBe('CODE');
    expect(screen.getByText('int x = 1;')).toBeInTheDocument();
  });

  it('shows empty state title and action', () => {
    render(<EmptyState title="Nothing here" description="Try again" action={<button>Retry</button>} />);
    expect(screen.getByText('Nothing here')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
  });
});
