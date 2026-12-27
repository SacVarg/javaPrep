import { AlertCircle, CheckCircle2, Info, Loader2, RefreshCw } from 'lucide-react';
import { useState, type ReactNode } from 'react';

export const DIFFICULTY_STYLES: Record<string, string> = {
  EASY: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400 ring-1 ring-emerald-500/20',
  MEDIUM: 'bg-amber-500/10 text-amber-600 dark:text-amber-400 ring-1 ring-amber-500/20',
  HARD: 'bg-rose-500/10 text-rose-600 dark:text-rose-400 ring-1 ring-rose-500/20',
  EXPERT: 'bg-purple-500/10 text-purple-600 dark:text-purple-400 ring-1 ring-purple-500/20',
};

export const DIFFICULTY_LABELS: Record<string, string> = {
  EASY: 'Basic',
  MEDIUM: 'Intermediate',
  HARD: 'Advanced',
  EXPERT: 'Expert',
};

export const STATUS_STYLES: Record<string, string> = {
  NOT_STARTED: 'bg-slate-500/10 text-slate-500 dark:text-slate-400',
  LEARNING: 'bg-sky-500/10 text-sky-600 dark:text-sky-400',
  NEEDS_REVISION: 'bg-orange-500/10 text-orange-600 dark:text-orange-400',
  MASTERED: 'bg-emerald-500/10 text-emerald-600 dark:text-emerald-400',
};

export const STATUS_LABELS: Record<string, string> = {
  NOT_STARTED: 'Not started',
  LEARNING: 'Learning',
  NEEDS_REVISION: 'Needs revision',
  MASTERED: 'Mastered',
};

export function DifficultyBadge({ value }: { value?: string }) {
  if (!value) return null;
  return <span className={`badge ${DIFFICULTY_STYLES[value] ?? DIFFICULTY_STYLES.MEDIUM}`}>{DIFFICULTY_LABELS[value] ?? value}</span>;
}

export function StatusBadge({ value }: { value?: string }) {
  if (!value) return null;
  return (
    <span className={`badge ${STATUS_STYLES[value] ?? STATUS_STYLES.NOT_STARTED}`}>
      <span className="h-1.5 w-1.5 rounded-full bg-current" />
      {STATUS_LABELS[value] ?? value}
    </span>
  );
}

export function Tag({ children, className = '' }: { children: ReactNode; className?: string }) {
  return (
    <span className={`badge bg-slate-100 text-slate-600 dark:bg-white/[0.06] dark:text-slate-300 ${className}`}>{children}</span>
  );
}

export function Spinner() {
  return <Loader2 className="h-5 w-5 animate-spin text-indigo-500" />;
}

export function Loading({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="flex flex-col items-center justify-center gap-3 py-20 text-sm text-slate-500 dark:text-slate-400">
      <Spinner />
      {label}
    </div>
  );
}

export function ErrorState({ message, onRetry }: { message?: string; onRetry?: () => void }) {
  return (
    <div className="card flex flex-col items-center justify-center gap-3 p-10 text-center">
      <AlertCircle className="h-8 w-8 text-rose-500" />
      <p className="text-sm font-medium text-slate-700 dark:text-slate-200">{message || 'Something went wrong.'}</p>
      {onRetry && (
        <button className="btn-secondary" onClick={onRetry}>
          <RefreshCw className="h-4 w-4" /> Retry
        </button>
      )}
    </div>
  );
}

export function EmptyState({ icon, title, description, action }: { icon?: ReactNode; title: string; description?: string; action?: ReactNode }) {
  return (
    <div className="card flex flex-col items-center justify-center gap-3 px-6 py-14 text-center">
      {icon && <div className="rounded-2xl bg-indigo-500/10 p-3 text-indigo-500">{icon}</div>}
      <h3 className="text-base font-semibold">{title}</h3>
      {description && <p className="max-w-md text-sm text-slate-500 dark:text-slate-400">{description}</p>}
      {action}
    </div>
  );
}

export function InfoHint({ label, children }: { label: string; children: ReactNode }) {
  const [open, setOpen] = useState(false);
  return (
    <span className="relative inline-flex align-middle">
      <button
        type="button"
        aria-label={label}
        aria-expanded={open}
        title={label}
        onClick={() => setOpen((v) => !v)}
        onKeyDown={(e) => {
          if (e.key === 'Escape') setOpen(false);
        }}
        className="inline-flex h-6 w-6 items-center justify-center rounded-full text-slate-400 transition hover:bg-indigo-500/10 hover:text-indigo-500 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
      >
        <Info className="h-3.5 w-3.5" />
      </button>
      {open && (
        <span
          role="tooltip"
          className="absolute right-0 top-full z-40 mt-1.5 w-64 rounded-xl border border-slate-200 bg-white p-3 text-left text-xs font-normal leading-5 text-slate-600 shadow-xl dark:border-white/10 dark:bg-slate-900 dark:text-slate-300"
        >
          {children}
        </span>
      )}
    </span>
  );
}

export function PageHeader({ title, subtitle, actions, eyebrow }: { title: string; subtitle?: string; actions?: ReactNode; eyebrow?: string }) {
  return (
    <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
      <div>
        {eyebrow && <p className="mb-1 text-xs font-bold uppercase tracking-[0.18em] text-indigo-500">{eyebrow}</p>}
        <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white sm:text-3xl">{title}</h1>
        {subtitle && <p className="mt-1.5 max-w-2xl text-sm leading-6 text-slate-500 dark:text-slate-400">{subtitle}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function ProgressBar({ value, className = '' }: { value: number; className?: string }) {
  const clamped = Math.max(0, Math.min(100, value));
  return (
    <div className={`h-2 w-full overflow-hidden rounded-full bg-slate-200 dark:bg-white/10 ${className}`}>
      <div className="h-full rounded-full bg-gradient-to-r from-indigo-500 to-violet-500 transition-all" style={{ width: `${clamped}%` }} />
    </div>
  );
}

export function StatCard({ label, value, hint, icon, accent = 'indigo' }: { label: string; value: ReactNode; hint?: string; icon?: ReactNode; accent?: string }) {
  const accents: Record<string, string> = {
    indigo: 'bg-indigo-500/10 text-indigo-500',
    emerald: 'bg-emerald-500/10 text-emerald-500',
    amber: 'bg-amber-500/10 text-amber-500',
    rose: 'bg-rose-500/10 text-rose-500',
    violet: 'bg-violet-500/10 text-violet-500',
    sky: 'bg-sky-500/10 text-sky-500',
  };
  return (
    <div className="card card-hover p-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="text-xs font-medium uppercase tracking-wide text-slate-500 dark:text-slate-400">{label}</p>
          <p className="mt-1.5 text-2xl font-bold tracking-tight">{value}</p>
          {hint && <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">{hint}</p>}
        </div>
        {icon && <div className={`rounded-xl p-2.5 ${accents[accent] ?? accents.indigo}`}>{icon}</div>}
      </div>
    </div>
  );
}

export function Tabs({ tabs, active, onChange }: { tabs: { key: string; label: string; count?: number }[]; active: string; onChange: (key: string) => void }) {
  return (
    <div className="flex flex-wrap gap-1 rounded-xl border border-slate-200 bg-slate-100/60 p-1 dark:border-white/[0.06] dark:bg-white/[0.03]">
      {tabs.map((t) => (
        <button
          key={t.key}
          onClick={() => onChange(t.key)}
          className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition sm:text-sm ${
            active === t.key
              ? 'bg-white text-indigo-600 shadow-sm dark:bg-white/10 dark:text-indigo-300'
              : 'text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-white'
          }`}
        >
          {t.label}
          {t.count !== undefined && <span className="ml-1.5 opacity-60">{t.count}</span>}
        </button>
      ))}
    </div>
  );
}

export function Toast({ message, tone = 'success' }: { message: string; tone?: 'success' | 'error' }) {
  return (
    <div
      className={`flex items-center gap-2 rounded-xl border px-3.5 py-2.5 text-sm shadow-lg ${
        tone === 'success'
          ? 'border-emerald-500/30 bg-emerald-50 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-300'
          : 'border-rose-500/30 bg-rose-50 text-rose-700 dark:bg-rose-500/10 dark:text-rose-300'
      }`}
    >
      {tone === 'success' ? <CheckCircle2 className="h-4 w-4" /> : <AlertCircle className="h-4 w-4" />}
      {message}
    </div>
  );
}

/** Lightweight markdown-ish renderer for seeded answer prose and code blocks. */
export function RichText({ text, className = '' }: { text?: string | null; className?: string }) {
  if (!text) return null;
  const blocks = text.split(/```/);
  return (
    <div className={`prose-answer ${className}`}>
      {blocks.map((block, i) => {
        if (i % 2 === 1) {
          const lines = block.replace(/^\w+\n/, '').split('\n');
          return (
            <pre key={i} className="scrollbar-thin my-3 overflow-x-auto rounded-xl border border-slate-200 bg-slate-950 p-4 text-xs leading-6 text-slate-100 dark:border-white/10">
              <code>{lines.join('\n').trim()}</code>
            </pre>
          );
        }
        const paragraphs = block.split(/\n{2,}/);
        return paragraphs.map((p, j) =>
          p.trim() ? (
            <p key={`${i}-${j}`} className="mb-2.5 whitespace-pre-line">
              {renderInline(p.trim())}
            </p>
          ) : null,
        );
      })}
    </div>
  );
}

function renderInline(text: string): ReactNode {
  const parts = text.split(/(`[^`]+`|\*\*[^*]+\*\*)/g);
  return parts.map((part, i) => {
    if (part.startsWith('`') && part.endsWith('`')) {
      return (
        <code key={i} className="rounded-md bg-indigo-500/10 px-1.5 py-0.5 text-[0.85em] text-indigo-600 dark:text-indigo-300">
          {part.slice(1, -1)}
        </code>
      );
    }
    if (part.startsWith('**') && part.endsWith('**')) {
      return <strong key={i} className="font-semibold text-slate-900 dark:text-white">{part.slice(2, -2)}</strong>;
    }
    return <span key={i}>{part}</span>;
  });
}
