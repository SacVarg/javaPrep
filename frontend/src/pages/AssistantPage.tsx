import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Bot, MessageSquare, Send, ShieldAlert, Sparkles, User } from 'lucide-react';
import { api } from '../services/api';
import type { AiStatus } from '../types/api';
import { PageHeader, Spinner, Toast } from '../components/ui';

interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
  meta?: string;
}

const SUGGESTIONS = [
  'Explain volatile vs synchronized with a production example.',
  'How does Spring Boot auto-configuration actually work?',
  'What happens during a Kafka consumer rebalance and how do I handle duplicates?',
  'How would I debug a Hibernate N+1 query problem in production?',
  'What are the trade-offs between optimistic and pessimistic locking?',
];

export default function AssistantPage() {
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);

  const { data: status } = useQuery({
    queryKey: ['ai-status'],
    queryFn: () => api<AiStatus>('/api/ai/status'),
  });

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, sending]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 3500);
    return () => clearTimeout(t);
  }, [toast]);

  const send = async (text?: string) => {
    const message = (text ?? input).trim();
    if (!message || sending) return;
    setInput('');
    setToast(null);
    setMessages((m) => [...m, { role: 'user', content: message }]);
    setSending(true);
    try {
      const res = await api<{ answer: string; aiGenerated: boolean; provider: string; model: string; disclaimer: string }>('/api/ai/chat', {
        method: 'POST',
        body: { message },
      });
      setMessages((m) => [...m, { role: 'assistant', content: res.answer, meta: `${res.provider}${res.model ? ` · ${res.model}` : ''} — ${res.disclaimer}` }]);
    } catch (e) {
      setToast((e as Error).message);
    } finally {
      setSending(false);
    }
  };

  const available = status?.available;

  return (
    <div className="mx-auto max-w-4xl">
      <PageHeader
        eyebrow="Workspace"
        title="AI Study Assistant"
        subtitle="Optional AI-powered explanations using your configured provider. The platform works fully without AI — when no provider is configured, this page says so instead of pretending."
      />

      {toast && <div className="fixed right-5 top-20 z-50"><Toast message={toast} tone="error" /></div>}

      <div className={`mb-5 flex flex-col gap-3 rounded-2xl border p-4 sm:flex-row sm:items-center sm:justify-between ${available ? 'border-emerald-500/25 bg-emerald-500/[0.06]' : 'border-amber-500/25 bg-amber-500/[0.06]'}`}>
        <div className="flex items-start gap-3">
          {available ? <Sparkles className="mt-0.5 h-5 w-5 shrink-0 text-emerald-500" /> : <ShieldAlert className="mt-0.5 h-5 w-5 shrink-0 text-amber-500" />}
          <div>
            <p className="text-sm font-bold">{available ? `AI available · ${status?.provider}${status?.model ? ` / ${status.model}` : ''}` : 'AI provider not available'}</p>
            <p className="mt-0.5 text-xs leading-5 text-slate-600 dark:text-slate-300">{status?.message ?? 'Checking AI configuration…'}</p>
            {status && (
              <p className="mt-1 text-[11px] text-slate-500">Daily quota used: {status.requestsToday}/{status.dailyLimitPerUser} · remaining {status.remainingToday}</p>
            )}
          </div>
        </div>
        <Link to="/mock-interviews" className="btn-secondary shrink-0 text-xs"><MessageSquare className="h-3.5 w-3.5" /> Rule-based mock interviews</Link>
      </div>

      <div className="card flex min-h-[480px] flex-col overflow-hidden">
        <div className="flex-1 space-y-5 overflow-y-auto p-5">
          {messages.length === 0 && (
            <div className="flex flex-col items-center py-10 text-center">
              <div className="mb-3 flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-500/10 text-indigo-500"><Bot className="h-7 w-7" /></div>
              <h2 className="text-base font-bold">Ask about any backend interview topic</h2>
              <p className="mt-1.5 max-w-md text-xs leading-5 text-slate-500 dark:text-slate-400">
                Get a structured explanation with mechanism, trade-offs and a production angle. Seeded questions still provide model answers without any AI provider.
              </p>
              <div className="mt-6 flex flex-wrap justify-center gap-2">
                {SUGGESTIONS.map((s) => (
                  <button key={s} onClick={() => send(s)} disabled={sending} className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-left text-xs font-medium text-slate-600 transition hover:border-indigo-300 hover:text-indigo-600 dark:border-white/10 dark:bg-white/[0.03] dark:text-slate-300">
                    {s}
                  </button>
                ))}
              </div>
            </div>
          )}

          {messages.map((m, i) => (
            <div key={i} className={`flex gap-3 ${m.role === 'user' ? 'justify-end' : ''}`}>
              {m.role === 'assistant' && (
                <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-indigo-500/10 text-indigo-500"><Bot className="h-4 w-4" /></div>
              )}
              <div className={`max-w-[80%] rounded-2xl px-4 py-3 text-sm leading-7 ${m.role === 'user' ? 'bg-indigo-600 text-white' : 'border border-slate-200 bg-slate-50 text-slate-700 dark:border-white/[0.06] dark:bg-white/[0.03] dark:text-slate-200'}`}>
                <p className="whitespace-pre-wrap">{m.content}</p>
                {m.meta && <p className="mt-2 border-t border-slate-200/70 pt-2 text-[10px] text-slate-400 dark:border-white/10">{m.meta}</p>}
              </div>
              {m.role === 'user' && (
                <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-slate-200 text-slate-600 dark:bg-white/10 dark:text-slate-200"><User className="h-4 w-4" /></div>
              )}
            </div>
          ))}

          {sending && (
            <div className="flex items-center gap-3 text-xs text-slate-500">
              <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-indigo-500/10 text-indigo-500"><Bot className="h-4 w-4" /></div>
              <Spinner /> Thinking…
            </div>
          )}
          <div ref={bottomRef} />
        </div>

        <form
          onSubmit={(e) => { e.preventDefault(); send(); }}
          className="flex items-end gap-2 border-t border-slate-200 bg-slate-50/60 p-3 dark:border-white/[0.06] dark:bg-white/[0.02]"
        >
          <textarea
            rows={2}
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                send();
              }
            }}
            placeholder={available ? 'Ask a backend interview question… (Enter to send, Shift+Enter for newline)' : 'AI is not configured — you can still type, but the server will reject AI requests until a key is set.'}
            className="input flex-1 resize-none text-sm"
            maxLength={4000}
          />
          <button type="submit" disabled={sending || !input.trim()} className="btn-primary h-[52px] px-4">
            <Send className="h-4 w-4" />
          </button>
        </form>
      </div>
    </div>
  );
}
