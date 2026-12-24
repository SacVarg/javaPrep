import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, Bot, MessageSquare, Play, ShieldAlert, Sparkles } from 'lucide-react';
import { api } from '../services/api';
import type { AiStatus, MockInterviewDetail, MockInterviewSummary } from '../types/api';
import { ErrorState, Loading, PageHeader, Toast } from '../components/ui';

export const MOCK_MODES = [
  { value: 'FULL_TECHNICAL', label: 'Full Technical (all subjects)' },
  { value: 'CORE_JAVA', label: 'Core Java' },
  { value: 'ADVANCED_JAVA', label: 'Advanced Java' },
  { value: 'SPRING_BOOT', label: 'Spring Boot' },
  { value: 'SPRING_SECURITY', label: 'Spring Security' },
  { value: 'MICROSERVICES', label: 'Microservices' },
  { value: 'DATABASE_SQL', label: 'Database & SQL' },
  { value: 'KAFKA', label: 'Kafka & Messaging' },
  { value: 'CODING', label: 'Coding' },
  { value: 'SYSTEM_DESIGN', label: 'System Design' },
  { value: 'AWS_DEVOPS', label: 'AWS & DevOps' },
  { value: 'AI_ENGINEERING', label: 'AI Engineering' },
  { value: 'SENIOR_BACKEND', label: 'Senior Backend' },
];

export default function MockInterviewsPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [mode, setMode] = useState('FULL_TECHNICAL');
  const [evaluator, setEvaluator] = useState<'RULE_BASED' | 'AI'>('RULE_BASED');
  const [questionCount, setQuestionCount] = useState(5);
  const [starting, setStarting] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const { data: interviews, isLoading, error, refetch } = useQuery({
    queryKey: ['mock-interviews'],
    queryFn: () => api<MockInterviewSummary[]>('/api/mock-interviews'),
  });

  const { data: aiStatus } = useQuery({
    queryKey: ['ai-status'],
    queryFn: () => api<AiStatus>('/api/ai/status'),
  });

  const start = async () => {
    setStarting(true);
    setToast(null);
    try {
      const detail = await api<MockInterviewDetail>('/api/mock-interviews', {
        method: 'POST',
        body: { mode, evaluator, questionCount },
      });
      queryClient.invalidateQueries({ queryKey: ['mock-interviews'] });
      navigate(`/mock-interviews/${detail.id}`);
    } catch (e) {
      setToast((e as Error).message);
    } finally {
      setStarting(false);
    }
  };

  return (
    <div>
      <PageHeader
        eyebrow="Practice"
        title="Mock Interviews"
        subtitle="Simulate a real interview loop: one question at a time, timed free-text answers, structured scoring and feedback. Rule-based evaluation always works; AI evaluation requires a configured provider."
      />

      {toast && <div className="mb-4"><Toast message={toast} tone="error" /></div>}

      <div className="grid gap-5 lg:grid-cols-[380px_1fr]">
        <div className="card h-fit p-5">
          <h2 className="mb-4 flex items-center gap-2 text-sm font-bold"><Play className="h-4 w-4 text-indigo-500" /> Configure session</h2>
          <div className="space-y-4">
            <div>
              <label className="label" htmlFor="mode">Interview mode</label>
              <select id="mode" value={mode} onChange={(e) => setMode(e.target.value)} className="input text-sm">
                {MOCK_MODES.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
              </select>
            </div>
            <div>
              <span className="label">Evaluator</span>
              <div className="grid grid-cols-2 gap-2">
                <button
                  onClick={() => setEvaluator('RULE_BASED')}
                  className={`rounded-xl border p-3 text-left transition ${evaluator === 'RULE_BASED' ? 'border-indigo-500 bg-indigo-500/10' : 'border-slate-200 hover:border-indigo-300 dark:border-white/10'}`}
                >
                  <p className="flex items-center gap-1.5 text-xs font-bold"><Sparkles className="h-3.5 w-3.5 text-indigo-500" /> Rule-based</p>
                  <p className="mt-1 text-[10px] leading-4 text-slate-500">Keyword and structure heuristics. Always available.</p>
                </button>
                <button
                  onClick={() => setEvaluator('AI')}
                  className={`rounded-xl border p-3 text-left transition ${evaluator === 'AI' ? 'border-indigo-500 bg-indigo-500/10' : 'border-slate-200 hover:border-indigo-300 dark:border-white/10'} ${!aiStatus?.available ? 'opacity-60' : ''}`}
                >
                  <p className="flex items-center gap-1.5 text-xs font-bold"><Bot className="h-3.5 w-3.5 text-violet-500" /> AI</p>
                  <p className="mt-1 text-[10px] leading-4 text-slate-500">{aiStatus?.available ? 'LLM evaluation with the configured provider.' : 'Not configured'}</p>
                </button>
              </div>
              {evaluator === 'AI' && !aiStatus?.available && (
                <div className="mt-2 flex gap-2 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-[11px] leading-5 text-amber-700 dark:text-amber-300">
                  <ShieldAlert className="mt-0.5 h-3.5 w-3.5 shrink-0" />
                  <span>{aiStatus?.message || 'AI provider is not configured. Starting an AI interview will fail until it is.'} Rule-based evaluation is fully functional.</span>
                </div>
              )}
            </div>
            <div>
              <label className="label" htmlFor="count">Questions: {questionCount}</label>
              <input id="count" type="range" min={3} max={10} value={questionCount} onChange={(e) => setQuestionCount(Number(e.target.value))} className="w-full accent-indigo-600" />
              <div className="flex justify-between text-[10px] text-slate-400"><span>3</span><span>10</span></div>
            </div>
            <button onClick={start} disabled={starting} className="btn-primary w-full">
              <Play className="h-4 w-4" /> {starting ? 'Preparing questions…' : 'Start mock interview'}
            </button>
            <p className="text-[11px] leading-5 text-slate-500 dark:text-slate-400">
              Answers are evaluated for technical accuracy, depth, practical experience, problem solving and communication. Results feed your revision schedule.
            </p>
          </div>
        </div>

        <div>
          <h2 className="mb-3 flex items-center gap-2 text-sm font-bold"><MessageSquare className="h-4 w-4 text-indigo-500" /> Past interviews</h2>
          {isLoading ? (
            <Loading label="Loading interviews…" />
          ) : error ? (
            <ErrorState message={(error as Error).message} onRetry={() => refetch()} />
          ) : !interviews || interviews.length === 0 ? (
            <div className="card p-8 text-center">
              <div className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-2xl bg-indigo-500/10 text-indigo-500"><MessageSquare className="h-6 w-6" /></div>
              <h3 className="text-sm font-bold">No mock interviews yet</h3>
              <p className="mx-auto mt-1.5 max-w-sm text-xs leading-5 text-slate-500 dark:text-slate-400">Configure a session on the left. Start with 5 questions in Rule-based mode to calibrate.</p>
            </div>
          ) : (
            <div className="space-y-3">
              {interviews.map((iv) => (
                <Link key={iv.id} to={`/mock-interviews/${iv.id}`} className="card card-hover flex items-center gap-4 p-4">
                  <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-indigo-500/10 text-sm font-bold text-indigo-500">
                    {iv.totalScore != null ? iv.totalScore.toFixed(0) : '—'}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-bold">{iv.title}</p>
                    <p className="mt-0.5 text-[11px] text-slate-500">
                      {iv.mode.replace(/_/g, ' ')} · {iv.answeredCount}/{iv.questionCount} answered · {iv.evaluator === 'AI' ? 'AI evaluator' : 'Rule-based'} · {new Date(iv.createdAt).toLocaleDateString()}
                    </p>
                  </div>
                  <span className={`badge ${iv.status === 'COMPLETED' ? 'bg-emerald-500/10 text-emerald-600' : iv.status === 'IN_PROGRESS' ? 'bg-sky-500/10 text-sky-600' : 'bg-slate-500/10 text-slate-500'}`}>
                    {iv.status.replace('_', ' ')}
                  </span>
                  <ArrowRight className="h-4 w-4 shrink-0 text-slate-400" />
                </Link>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
