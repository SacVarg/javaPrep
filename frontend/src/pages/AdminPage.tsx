import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Bot, CheckCircle2, Globe, Link2, Plus, Save, ShieldCheck, XCircle } from 'lucide-react';
import { api } from '../services/api';
import type { AdminAiConfig, ResourceView, SubjectSummary } from '../types/api';
import { useAuth } from '../context/AuthContext';
import { EmptyState, ErrorState, Loading, PageHeader, Tabs, Tag, Toast } from '../components/ui';

interface JobView {
  id: number;
  url: string;
  status: string;
  errorMessage?: string;
  httpStatus?: number;
  contentType?: string;
  title?: string;
  summary?: string;
  resourceId?: number;
  requestedBy?: number;
  createdAt: string;
  completedAt?: string;
}

export default function AdminPage() {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const [tab, setTab] = useState('resources');
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null);

  // Ingestion form
  const [url, setUrl] = useState('');
  const [subjectId, setSubjectId] = useState('');
  const [topicLabel, setTopicLabel] = useState('');
  const [sourceType, setSourceType] = useState('INGESTED');
  const [publisher, setPublisher] = useState('');
  const [ingesting, setIngesting] = useState(false);
  const [ingestResult, setIngestResult] = useState<string | null>(null);

  // Manual resource form
  const [mTitle, setMTitle] = useState('');
  const [mUrl, setMUrl] = useState('');
  const [mPublisher, setMPublisher] = useState('');
  const [mSummary, setMSummary] = useState('');
  const [mSubjectId, setMSubjectId] = useState('');

  // AI config
  const [aiForm, setAiForm] = useState<Partial<AdminAiConfig>>({});
  const [savingAi, setSavingAi] = useState(false);

  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  const { data: jobs = [], isLoading: jobsLoading, error: jobsError, refetch: refetchJobs } = useQuery({
    queryKey: ['admin-jobs'],
    queryFn: () => api<JobView[]>('/api/admin/resources/jobs'),
    enabled: user?.role === 'ADMIN',
  });

  const { data: aiConfig, isLoading: aiLoading, refetch: refetchAi } = useQuery({
    queryKey: ['admin-ai-config'],
    queryFn: () => api<AdminAiConfig>('/api/admin/ai/config'),
    enabled: user?.role === 'ADMIN' && tab === 'ai',
  });

  useEffect(() => {
    if (aiConfig) setAiForm({ baseUrl: aiConfig.baseUrl, model: aiConfig.model, enabled: aiConfig.enabled, maxOutputTokens: aiConfig.maxOutputTokens, temperature: aiConfig.temperature, dailyRequestLimit: aiConfig.dailyRequestLimit });
  }, [aiConfig]);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 4000);
    return () => clearTimeout(t);
  }, [toast]);

  if (user?.role !== 'ADMIN') {
    return (
      <div className="mx-auto max-w-lg py-20 text-center">
        <ShieldCheck className="mx-auto h-10 w-10 text-slate-400" />
        <h1 className="mt-4 text-xl font-bold">Admin access required</h1>
        <p className="mt-2 text-sm text-slate-500">This console is restricted to accounts with the ADMIN role. The backend enforces this on every admin endpoint.</p>
      </div>
    );
  }

  const ingest = async (e: React.FormEvent) => {
    e.preventDefault();
    setIngesting(true);
    setIngestResult(null);
    setToast(null);
    try {
      const res = await api<{ jobId: number; status: string; duplicate: boolean; message?: string; resource?: ResourceView }>('/api/admin/resources/ingest', {
        method: 'POST',
        body: {
          url: url.trim(),
          subjectId: subjectId ? Number(subjectId) : undefined,
          topicLabel: topicLabel || undefined,
          sourceType,
          publisher: publisher || undefined,
        },
      });
      setIngestResult(res.message || (res.duplicate ? 'Duplicate URL — existing resource returned.' : `Ingested: ${res.resource?.title ?? 'success'}`));
      setUrl('');
      setTopicLabel('');
      setPublisher('');
      queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
      queryClient.invalidateQueries({ queryKey: ['resources'] });
      setToast({ message: 'Ingestion request completed.', tone: 'success' });
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
    } finally {
      setIngesting(false);
    }
  };

  const createManual = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      await api('/api/admin/resources', {
        method: 'POST',
        body: {
          url: mUrl.trim(),
          title: mTitle.trim(),
          publisher: mPublisher.trim() || undefined,
          summary: mSummary.trim(),
          sourceType: 'EDUCATIONAL',
          subjectId: mSubjectId ? Number(mSubjectId) : undefined,
        },
      });
      setToast({ message: 'Curated resource created.', tone: 'success' });
      setMTitle(''); setMUrl(''); setMPublisher(''); setMSummary(''); setMSubjectId('');
      queryClient.invalidateQueries({ queryKey: ['resources'] });
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  const saveAi = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingAi(true);
    try {
      await api('/api/admin/ai/config', {
        method: 'PUT',
        body: {
          baseUrl: aiForm.baseUrl,
          model: aiForm.model,
          enabled: aiForm.enabled,
          maxOutputTokens: aiForm.maxOutputTokens ? Number(aiForm.maxOutputTokens) : undefined,
          temperature: aiForm.temperature !== undefined ? Number(aiForm.temperature) : undefined,
          dailyRequestLimit: aiForm.dailyRequestLimit ? Number(aiForm.dailyRequestLimit) : undefined,
        },
      });
      setToast({ message: 'AI configuration updated. API keys are never stored in the database.', tone: 'success' });
      queryClient.invalidateQueries({ queryKey: ['admin-ai-config'] });
      queryClient.invalidateQueries({ queryKey: ['ai-status'] });
      refetchAi();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSavingAi(false);
    }
  };

  return (
    <div>
      <PageHeader eyebrow="Admin" title="Admin Console" subtitle="Manage optional AI provider settings and curated resource ingestion. Every endpoint here is role-protected on the server." />
      {toast && <div className="mb-4"><Toast message={toast.message} tone={toast.tone} /></div>}
      <div className="mb-5"><Tabs tabs={[{ key: 'resources', label: 'Resource Ingestion' }, { key: 'ai', label: 'AI Provider' }, { key: 'jobs', label: `Jobs (${jobs.length})` }]} active={tab} onChange={setTab} /></div>

      {tab === 'resources' && (
        <div className="grid gap-5 lg:grid-cols-2">
          <form onSubmit={ingest} className="card space-y-4 p-5">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-bold"><Globe className="h-4 w-4 text-indigo-500" /> Ingest public URL</h2>
              <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">
                Fetches a public HTML/text page and stores only title, metadata and a short summary with attribution — never the full page. Protected against SSRF: only http/https on ports 80/443, no credentials in URL, DNS results and every redirect hop are checked against private, loopback, link-local and metadata ranges; robots.txt is respected; size and timeout limits apply.
              </p>
            </div>
            <div>
              <label className="label" htmlFor="i-url">URL</label>
              <input id="i-url" type="url" required className="input" placeholder="https://example.com/article" value={url} onChange={(e) => setUrl(e.target.value)} />
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label className="label" htmlFor="i-subject">Subject (optional)</label>
                <select id="i-subject" className="input" value={subjectId} onChange={(e) => setSubjectId(e.target.value)}>
                  <option value="">Unassigned</option>
                  {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
                </select>
              </div>
              <div>
                <label className="label" htmlFor="i-source">Source type</label>
                <select id="i-source" className="input" value={sourceType} onChange={(e) => setSourceType(e.target.value)}>
                  {['INGESTED', 'OFFICIAL', 'EDUCATIONAL', 'COMMUNITY'].map((s) => <option key={s} value={s}>{s}</option>)}
                </select>
              </div>
              <div>
                <label className="label" htmlFor="i-topic">Topic label</label>
                <input id="i-topic" className="input" placeholder="e.g. JVM GC tuning" value={topicLabel} onChange={(e) => setTopicLabel(e.target.value)} />
              </div>
              <div>
                <label className="label" htmlFor="i-pub">Publisher override</label>
                <input id="i-pub" className="input" placeholder="Optional" value={publisher} onChange={(e) => setPublisher(e.target.value)} />
              </div>
            </div>
            <button type="submit" disabled={ingesting} className="btn-primary"><Link2 className="h-4 w-4" /> {ingesting ? 'Fetching & extracting…' : 'Ingest URL'}</button>
            {ingestResult && <p className="rounded-xl bg-emerald-500/10 p-3 text-xs text-emerald-700 dark:text-emerald-300">{ingestResult}</p>}
          </form>

          <form onSubmit={createManual} className="card space-y-4 p-5">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-bold"><Plus className="h-4 w-4 text-indigo-500" /> Add curated resource manually</h2>
              <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">No fetching is performed — use this for resources you have already reviewed and summarized yourself.</p>
            </div>
            <div>
              <label className="label" htmlFor="m-title">Title</label>
              <input id="m-title" required maxLength={300} className="input" value={mTitle} onChange={(e) => setMTitle(e.target.value)} />
            </div>
            <div>
              <label className="label" htmlFor="m-url">URL</label>
              <input id="m-url" type="url" required className="input" placeholder="https://…" value={mUrl} onChange={(e) => setMUrl(e.target.value)} />
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label className="label" htmlFor="m-pub">Publisher</label>
                <input id="m-pub" className="input" value={mPublisher} onChange={(e) => setMPublisher(e.target.value)} />
              </div>
              <div>
                <label className="label" htmlFor="m-subject">Subject</label>
                <select id="m-subject" className="input" value={mSubjectId} onChange={(e) => setMSubjectId(e.target.value)}>
                  <option value="">Unassigned</option>
                  {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
                </select>
              </div>
            </div>
            <div>
              <label className="label" htmlFor="m-summary">Summary</label>
              <textarea id="m-summary" required rows={3} className="input resize-none" value={mSummary} onChange={(e) => setMSummary(e.target.value)} />
            </div>
            <button type="submit" className="btn-secondary"><Plus className="h-4 w-4" /> Create resource</button>
          </form>
        </div>
      )}

      {tab === 'ai' && (
        aiLoading ? <Loading label="Loading AI configuration…" /> :
        !aiConfig ? <ErrorState message="Could not load AI configuration." onRetry={() => refetchAi()} /> : (
          <form onSubmit={saveAi} className="card max-w-2xl space-y-4 p-5">
            <div className="flex items-start justify-between gap-4">
              <div>
                <h2 className="flex items-center gap-2 text-sm font-bold"><Bot className="h-4 w-4 text-indigo-500" /> Optional AI provider</h2>
                <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">
                  Uses an OpenAI-compatible chat completions endpoint. The API key is read only from the server environment variable
                  <code className="mx-1 rounded bg-slate-100 px-1.5 py-0.5 text-[11px] dark:bg-white/10">{aiConfig.apiKeyEnvVar}</code>
                  and is never stored in the database or returned by the API.
                </p>
              </div>
              <span className={`badge shrink-0 ${aiConfig.available ? 'bg-emerald-500/10 text-emerald-600' : 'bg-amber-500/10 text-amber-600'}`}>
                {aiConfig.available ? <CheckCircle2 className="h-3 w-3" /> : <XCircle className="h-3 w-3" />} {aiConfig.available ? 'Available' : 'Unavailable'}
              </span>
            </div>
            <div className="flex flex-wrap gap-2 text-xs">
              <Tag>Provider: {aiConfig.providerName}</Tag>
              <Tag>Key configured: {aiConfig.keyConfigured ? 'yes' : 'no'}</Tag>
              <Tag>Env: {aiConfig.apiKeyEnvVar}</Tag>
            </div>
            <p className="rounded-xl bg-slate-50 p-3 text-xs text-slate-600 dark:bg-white/[0.03] dark:text-slate-300">{aiConfig.message}</p>
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="sm:col-span-2">
                <label className="label" htmlFor="ai-url">Base URL</label>
                <input id="ai-url" className="input font-mono text-xs" value={aiForm.baseUrl ?? ''} onChange={(e) => setAiForm((f) => ({ ...f, baseUrl: e.target.value }))} />
                <p className="mt-1 text-[11px] text-slate-400">Must be https:// (http://localhost allowed for local mock servers).</p>
              </div>
              <div>
                <label className="label" htmlFor="ai-model">Model</label>
                <input id="ai-model" className="input font-mono text-xs" value={aiForm.model ?? ''} onChange={(e) => setAiForm((f) => ({ ...f, model: e.target.value }))} />
              </div>
              <div>
                <label className="label" htmlFor="ai-tokens">Max output tokens (128–4096)</label>
                <input id="ai-tokens" type="number" min={128} max={4096} className="input" value={aiForm.maxOutputTokens ?? ''} onChange={(e) => setAiForm((f) => ({ ...f, maxOutputTokens: Number(e.target.value) }))} />
              </div>
              <div>
                <label className="label" htmlFor="ai-temp">Temperature (0–1.5)</label>
                <input id="ai-temp" type="number" step="0.05" min={0} max={1.5} className="input" value={aiForm.temperature ?? ''} onChange={(e) => setAiForm((f) => ({ ...f, temperature: Number(e.target.value) }))} />
              </div>
              <div>
                <label className="label" htmlFor="ai-limit">Daily requests per user (1–500)</label>
                <input id="ai-limit" type="number" min={1} max={500} className="input" value={aiForm.dailyRequestLimit ?? ''} onChange={(e) => setAiForm((f) => ({ ...f, dailyRequestLimit: Number(e.target.value) }))} />
              </div>
            </div>
            <label className="flex items-center gap-2 text-sm font-medium">
              <input type="checkbox" checked={!!aiForm.enabled} onChange={(e) => setAiForm((f) => ({ ...f, enabled: e.target.checked }))} className="h-4 w-4 accent-indigo-600" />
              Enable AI features (also requires AI_ENABLED=true on the server)
            </label>
            <button type="submit" disabled={savingAi} className="btn-primary"><Save className="h-4 w-4" /> {savingAi ? 'Saving…' : 'Save AI configuration'}</button>
          </form>
        )
      )}

      {tab === 'jobs' && (
        jobsLoading ? <Loading label="Loading jobs…" /> :
        jobsError ? <ErrorState message={(jobsError as Error).message} onRetry={() => refetchJobs()} /> :
        jobs.length === 0 ? <EmptyState icon={<Globe className="h-6 w-6" />} title="No ingestion jobs yet" description="Submit a public URL from the Resource Ingestion tab to see job history here." /> : (
          <div className="space-y-3">
            {jobs.map((j) => (
              <div key={j.id} className="card p-4">
                <div className="flex flex-wrap items-center gap-2">
                  <span className={`badge ${j.status === 'COMPLETED' ? 'bg-emerald-500/10 text-emerald-600' : j.status === 'FAILED' ? 'bg-rose-500/10 text-rose-600' : 'bg-amber-500/10 text-amber-600'}`}>{j.status}</span>
                  {j.httpStatus && <Tag>HTTP {j.httpStatus}</Tag>}
                  {j.contentType && <Tag>{j.contentType}</Tag>}
                  <span className="ml-auto text-[11px] text-slate-400">{new Date(j.createdAt).toLocaleString()}</span>
                </div>
                <p className="mt-2 break-all text-xs font-medium">{j.title || j.url}</p>
                {j.errorMessage && <p className="mt-1 text-xs text-rose-500">{j.errorMessage}</p>}
                {j.summary && <p className="mt-1 line-clamp-2 text-xs text-slate-500 dark:text-slate-400">{j.summary}</p>}
              </div>
            ))}
          </div>
        )
      )}
    </div>
  );
}
