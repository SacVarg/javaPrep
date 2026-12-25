import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Bot, CheckCircle2, Eye, FileText, Globe, Link2, Pencil, PlayCircle, Plus, RefreshCw, Save,
  Search, ShieldCheck, Trash2, UserPlus, Users, XCircle,
} from 'lucide-react';
import { api } from '../services/api';
import type {
  AdminAiConfig, AdminQuestionDetail, AdminQuestionSummary, AdminResourceView, AdminUserView,
  IngestResult, IngestionJobDetail, IngestionJobView, PublishResult, QuestionSimilarityCheck,
  SubjectDetail, SubjectSummary,
} from '../types/api';
import CleanupTab from './admin/CleanupTab';
import { useAuth } from '../context/AuthContext';
import { EmptyState, ErrorState, Loading, PageHeader, Tabs, Tag, Toast } from '../components/ui';

const DIFFICULTIES = ['EASY', 'MEDIUM', 'HARD', 'EXPERT'];
const LEVELS = ['JUNIOR', 'MID', 'SENIOR', 'LEAD', 'ARCHITECT'];
const TYPES = ['CONCEPTUAL', 'SCENARIO', 'CODING', 'ARCHITECTURE', 'TROUBLESHOOTING'];
const JOB_STATUS_STYLE: Record<string, string> = {
  PUBLISHED: 'bg-emerald-500/10 text-emerald-600',
  REVIEW: 'bg-indigo-500/10 text-indigo-600',
  COMPLETED: 'bg-emerald-500/10 text-emerald-600',
  FAILED: 'bg-rose-500/10 text-rose-600',
  DUPLICATE: 'bg-amber-500/10 text-amber-600',
  RUNNING: 'bg-amber-500/10 text-amber-600',
  PENDING: 'bg-slate-500/10 text-slate-500',
};

type ToastState = { message: string; tone: 'success' | 'error' } | null;

export default function AdminPage() {
  const { user } = useAuth();
  const [tab, setTab] = useState('ingestion');
  const [toast, setToast] = useState<ToastState>(null);
  const [reviewJobId, setReviewJobId] = useState<number | null>(null);
  const [editQuestionId, setEditQuestionId] = useState<number | null>(null);

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 5000);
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

  const openReviewForJob = (jobId: number) => {
    setReviewJobId(jobId);
    setTab('review');
  };

  return (
    <div>
      <PageHeader
        eyebrow="Admin"
        title="Admin Console"
        subtitle="Manage username accounts, review URL ingestion, edit and publish extracted questions, run deterministic question-bank cleanup, and configure the optional AI provider. Every endpoint here is role-protected on the server."
      />
      {toast && <div className="mb-4"><Toast message={toast.message} tone={toast.tone} /></div>}
      <div className="mb-5">
        <Tabs
          tabs={[
            { key: 'users', label: 'Users' },
            { key: 'ingestion', label: 'URL Ingestion' },
            { key: 'review', label: 'Question Review' },
            { key: 'cleanup', label: 'Bank Cleanup' },
            { key: 'ai', label: 'AI Provider' },
          ]}
          active={tab}
          onChange={setTab}
        />
      </div>

      {tab === 'users' && <UsersTab setToast={setToast} />}
      {tab === 'ingestion' && <IngestionTab setToast={setToast} onEditQuestion={(qid, jobId) => { if (qid < 0) { setEditQuestionId(null); openReviewForJob(jobId); } else { setEditQuestionId(qid); openReviewForJob(jobId); } }} />}
      {tab === 'review' && (
        <ReviewTab
          setToast={setToast}
          jobId={reviewJobId}
          clearJobFilter={() => setReviewJobId(null)}
          editQuestionId={editQuestionId}
          setEditQuestionId={setEditQuestionId}
        />
      )}
      {tab === 'cleanup' && <CleanupTab setToast={setToast} />}
      {tab === 'ai' && <AiTab setToast={setToast} />}
    </div>
  );
}

// ---------------------------------------------------------------------------
// Users
// ---------------------------------------------------------------------------

function UsersTab({ setToast }: { setToast: (t: ToastState) => void }) {
  const queryClient = useQueryClient();
  const [form, setForm] = useState({ username: '', password: '', displayName: '', email: '' });
  const [creating, setCreating] = useState(false);
  const [resetFor, setResetFor] = useState<number | null>(null);
  const [resetPassword, setResetPassword] = useState('');

  const { data: users = [], isLoading, error, refetch } = useQuery({
    queryKey: ['admin-users'],
    queryFn: () => api<AdminUserView[]>('/api/admin/users'),
  });

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['admin-users'] });

  const createUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setCreating(true);
    try {
      const created = await api<AdminUserView>('/api/admin/users', {
        method: 'POST',
        body: {
          username: form.username.trim(),
          password: form.password,
          displayName: form.displayName.trim() || undefined,
          email: form.email.trim() || undefined,
        },
      });
      setToast({ message: `Created user "${created.username}". They can sign in with their username and password.`, tone: 'success' });
      setForm({ username: '', password: '', displayName: '', email: '' });
      refresh();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setCreating(false);
    }
  };

  const setActive = async (u: AdminUserView, active: boolean) => {
    try {
      await api(`/api/admin/users/${u.id}/active`, { method: 'PATCH', body: { active } });
      setToast({ message: `${u.username || u.email} ${active ? 'activated' : 'deactivated'}.`, tone: 'success' });
      refresh();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  const resetUserPassword = async (u: AdminUserView) => {
    try {
      await api(`/api/admin/users/${u.id}/reset-password`, { method: 'POST', body: { newPassword: resetPassword } });
      setToast({ message: `Password reset for ${u.username || u.email}.`, tone: 'success' });
      setResetFor(null);
      setResetPassword('');
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  const deleteUser = async (u: AdminUserView) => {
    if (!window.confirm(`Delete ${u.username || u.email}? Their personal bookmarks, notes, progress and history will be removed.`)) return;
    try {
      await api(`/api/admin/users/${u.id}`, { method: 'DELETE' });
      setToast({ message: `Deleted ${u.username || u.email}.`, tone: 'success' });
      refresh();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  return (
    <div className="grid gap-5 lg:grid-cols-[360px_1fr]">
      <form onSubmit={createUser} className="card h-fit space-y-4 p-5">
        <div>
          <h2 className="flex items-center gap-2 text-sm font-bold"><UserPlus className="h-4 w-4 text-indigo-500" /> Create user account</h2>
          <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">New accounts always receive the USER role. Users sign in with their username; email is optional.</p>
        </div>
        <div>
          <label className="label" htmlFor="u-username">Username</label>
          <input id="u-username" required minLength={3} maxLength={50} className="input" placeholder="e.g. priya.dev" value={form.username} onChange={(e) => setForm((f) => ({ ...f, username: e.target.value }))} />
        </div>
        <div>
          <label className="label" htmlFor="u-password">Temporary password</label>
          <input id="u-password" type="password" required minLength={8} className="input" placeholder="At least 8 chars, letter + number" value={form.password} onChange={(e) => setForm((f) => ({ ...f, password: e.target.value }))} />
        </div>
        <div>
          <label className="label" htmlFor="u-name">Display name (optional)</label>
          <input id="u-name" maxLength={120} className="input" value={form.displayName} onChange={(e) => setForm((f) => ({ ...f, displayName: e.target.value }))} />
        </div>
        <div>
          <label className="label" htmlFor="u-email">Email (optional)</label>
          <input id="u-email" type="email" maxLength={255} className="input" value={form.email} onChange={(e) => setForm((f) => ({ ...f, email: e.target.value }))} />
        </div>
        <button type="submit" disabled={creating} className="btn-primary w-full"><Plus className="h-4 w-4" /> {creating ? 'Creating…' : 'Create user'}</button>
      </form>

      <div>
        {isLoading ? <Loading label="Loading users…" /> : error ? <ErrorState message={(error as Error).message} onRetry={() => refetch()} /> : (
          <div className="card overflow-hidden">
            <div className="flex items-center justify-between border-b border-slate-100 px-5 py-3 dark:border-white/[0.06]">
              <h2 className="flex items-center gap-2 text-sm font-bold"><Users className="h-4 w-4 text-indigo-500" /> Accounts ({users.length})</h2>
              <button onClick={() => refetch()} className="btn-ghost px-2 py-1 text-xs"><RefreshCw className="h-3.5 w-3.5" /> Refresh</button>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 text-[11px] uppercase tracking-wide text-slate-400 dark:bg-white/[0.03]">
                  <tr><th className="px-4 py-2.5">User</th><th className="px-4 py-2.5">Role</th><th className="px-4 py-2.5">Status</th><th className="px-4 py-2.5">Actions</th></tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-white/[0.05]">
                  {users.map((u) => (
                    <tr key={u.id} className="align-top">
                      <td className="px-4 py-3">
                        <p className="font-semibold">{u.username || u.displayName}</p>
                        <p className="text-[11px] text-slate-500">{u.displayName}{u.email ? ` · ${u.email}` : ''}</p>
                        <p className="text-[10px] text-slate-400">ID {u.id}{u.createdAt ? ` · joined ${new Date(u.createdAt).toLocaleDateString()}` : ''}</p>
                        {resetFor === u.id && (
                          <div className="mt-2 flex flex-wrap items-center gap-2">
                            <input type="password" className="input w-44 py-1.5 text-xs" placeholder="New password" value={resetPassword} onChange={(e) => setResetPassword(e.target.value)} />
                            <button type="button" onClick={() => resetUserPassword(u)} className="btn-primary px-2.5 py-1.5 text-[11px]">Save password</button>
                            <button type="button" onClick={() => { setResetFor(null); setResetPassword(''); }} className="btn-ghost px-2 py-1.5 text-[11px]">Cancel</button>
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3"><Tag>{u.role}</Tag></td>
                      <td className="px-4 py-3">
                        <span className={`badge ${u.active ? 'bg-emerald-500/10 text-emerald-600' : 'bg-rose-500/10 text-rose-600'}`}>{u.active ? 'Active' : 'Inactive'}</span>
                      </td>
                      <td className="px-4 py-3">
                        <div className="flex flex-wrap gap-1.5">
                          <button onClick={() => { setResetFor(u.id); setResetPassword(''); }} className="btn-secondary px-2.5 py-1.5 text-[11px]">Reset password</button>
                          {u.active
                            ? <button onClick={() => setActive(u, false)} className="btn-secondary px-2.5 py-1.5 text-[11px]">Deactivate</button>
                            : <button onClick={() => setActive(u, true)} className="btn-secondary px-2.5 py-1.5 text-[11px]">Activate</button>}
                          <button onClick={() => deleteUser(u)} className="btn-secondary px-2.5 py-1.5 text-[11px] text-rose-600"><Trash2 className="h-3 w-3" /> Delete</button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

// ---------------------------------------------------------------------------
// URL ingestion
// ---------------------------------------------------------------------------

function IngestionTab({ setToast, onEditQuestion }: { setToast: (t: ToastState) => void; onEditQuestion: (questionId: number, jobId: number) => void }) {
  const queryClient = useQueryClient();
  const [url, setUrl] = useState('');
  const [subjectId, setSubjectId] = useState('');
  const [topicLabel, setTopicLabel] = useState('');
  const [sourceType, setSourceType] = useState('INGESTED');
  const [publisher, setPublisher] = useState('');
  const [ingesting, setIngesting] = useState(false);
  const [lastResult, setLastResult] = useState<IngestResult | null>(null);
  const [selectedJobId, setSelectedJobId] = useState<number | null>(null);
  const [busyJobId, setBusyJobId] = useState<number | null>(null);

  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  const { data: jobs = [], isLoading: jobsLoading, error: jobsError, refetch: refetchJobs } = useQuery({
    queryKey: ['admin-jobs'],
    queryFn: () => api<IngestionJobView[]>('/api/admin/resources/jobs'),
  });

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
    queryClient.invalidateQueries({ queryKey: ['admin-job-detail'] });
    queryClient.invalidateQueries({ queryKey: ['admin-questions'] });
    queryClient.invalidateQueries({ queryKey: ['resources'] });
    queryClient.invalidateQueries({ queryKey: ['subjects'] });
  };

  const ingest = async (e: React.FormEvent) => {
    e.preventDefault();
    setIngesting(true);
    setLastResult(null);
    try {
      const res = await api<IngestResult>('/api/admin/resources/ingest', {
        method: 'POST',
        body: {
          url: url.trim(),
          subjectId: subjectId ? Number(subjectId) : undefined,
          topicLabel: topicLabel.trim() || undefined,
          sourceType,
          publisher: publisher.trim() || undefined,
        },
      });
      setLastResult(res);
      setToast({ message: res.message, tone: 'success' });
      setUrl('');
      setTopicLabel('');
      setPublisher('');
      invalidate();
      if (res.jobId) setSelectedJobId(res.jobId);
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setIngesting(false);
    }
  };

  const retryJob = async (jobId: number) => {
    setBusyJobId(jobId);
    try {
      const res = await api<IngestResult>(`/api/admin/resources/jobs/${jobId}/retry`, { method: 'POST' });
      setToast({ message: res.message, tone: 'success' });
      setSelectedJobId(jobId);
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
      invalidate();
    } finally {
      setBusyJobId(null);
    }
  };

  const publishJob = async (jobId: number) => {
    if (!window.confirm('Approve this imported resource and publish its extracted draft questions to the matching subject/topic?')) return;
    setBusyJobId(jobId);
    try {
      const res = await api<PublishResult>(`/api/admin/resources/jobs/${jobId}/publish`, { method: 'POST' });
      setToast({ message: res.message, tone: 'success' });
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setBusyJobId(null);
    }
  };

  const deleteJob = async (job: IngestionJobView) => {
    if (!window.confirm('Delete this imported resource, its extracted questions and the ingestion record? This cannot be undone.')) return;
    setBusyJobId(job.id);
    try {
      await api(`/api/admin/resources/jobs/${job.id}`, { method: 'DELETE' });
      setToast({ message: 'Deleted the ingestion job, imported resource and extracted questions.', tone: 'success' });
      if (selectedJobId === job.id) setSelectedJobId(null);
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setBusyJobId(null);
    }
  };

  return (
    <div className="space-y-5">
      <form onSubmit={ingest} className="card space-y-4 p-5">
        <div>
          <h2 className="flex items-center gap-2 text-sm font-bold"><Globe className="h-4 w-4 text-indigo-500" /> Extract existing Q&amp;A from a public URL</h2>
          <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">
            Fetches an allowed public HTML/text page and extracts existing interview question-and-answer pairs from common layouts (FAQ structured data, accordions, question headings, tables, definition lists and Q/A text), plus the resource title, metadata and summary.
            Extracted Q&amp;A is classified into a subject/topic, deduplicated against the question bank, and saved as draft questions with the original source URL preserved. No AI provider is required; review, edit and publish the drafts to show them in the matching learning sections.
            It respects robots.txt, blocks private/internal addresses and non-HTTP schemes, revalidates every redirect, and applies size/time limits. If no Q&amp;A can be extracted, the job fails with a clear error instead of reporting success.
          </p>
        </div>
        <div>
          <label className="label" htmlFor="i-url">URL</label>
          <input id="i-url" type="url" required className="input" placeholder="https://example.com/article" value={url} onChange={(e) => setUrl(e.target.value)} />
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div>
            <label className="label" htmlFor="i-subject">Subject (optional override)</label>
            <select id="i-subject" className="input" value={subjectId} onChange={(e) => setSubjectId(e.target.value)}>
              <option value="">Auto-detect</option>
              {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
            </select>
          </div>
          <div>
            <label className="label" htmlFor="i-topic">Topic (optional override)</label>
            <input id="i-topic" className="input" placeholder="Auto-detect or new topic" value={topicLabel} onChange={(e) => setTopicLabel(e.target.value)} />
          </div>
          <div>
            <label className="label" htmlFor="i-source">Source type</label>
            <select id="i-source" className="input" value={sourceType} onChange={(e) => setSourceType(e.target.value)}>
              {['INGESTED', 'OFFICIAL', 'EDUCATIONAL', 'COMMUNITY'].map((s) => <option key={s} value={s}>{s}</option>)}
            </select>
          </div>
          <div>
            <label className="label" htmlFor="i-pub">Publisher override (optional)</label>
            <input id="i-pub" className="input" placeholder="Detected from page" value={publisher} onChange={(e) => setPublisher(e.target.value)} />
          </div>
        </div>
        <button type="submit" disabled={ingesting} className="btn-primary"><Link2 className="h-4 w-4" /> {ingesting ? 'Fetching & extracting Q&A…' : 'Extract & save Q&A'}</button>
        {lastResult && (
          <div className={`rounded-xl p-3 text-xs leading-5 ${lastResult.status === 'DUPLICATE' ? 'bg-amber-500/10 text-amber-700 dark:text-amber-300' : 'bg-indigo-500/10 text-indigo-700 dark:text-indigo-300'}`}>
            <p className="font-semibold">{lastResult.status} · {lastResult.generationStatus} · {lastResult.questionCount} draft question{lastResult.questionCount === 1 ? '' : 's'}</p>
            <p className="mt-1">{lastResult.message}</p>
          </div>
        )}
      </form>

      <div className="card overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 px-5 py-3 dark:border-white/[0.06]">
          <h2 className="flex items-center gap-2 text-sm font-bold"><FileText className="h-4 w-4 text-indigo-500" /> Ingestion jobs ({jobs.length})</h2>
          <button onClick={() => refetchJobs()} className="btn-ghost px-2 py-1 text-xs"><RefreshCw className="h-3.5 w-3.5" /> Refresh</button>
        </div>
        {jobsLoading ? <Loading label="Loading jobs…" /> : jobsError ? <ErrorState message={(jobsError as Error).message} onRetry={() => refetchJobs()} /> : jobs.length === 0 ? (
          <EmptyState icon={<Globe className="h-6 w-6" />} title="No ingestion jobs yet" description="Submit a public URL above to fetch and extract existing interview Q&A." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[1000px] text-left text-xs">
              <thead className="bg-slate-50 text-[11px] uppercase tracking-wide text-slate-400 dark:bg-white/[0.03]">
                <tr>
                  <th className="px-4 py-2.5">Submitted URL / resource</th>
                  <th className="px-4 py-2.5">Subject / topic</th>
                  <th className="px-4 py-2.5">Status</th>
                  <th className="px-4 py-2.5">Questions</th>
                  <th className="px-4 py-2.5">Processing date</th>
                  <th className="px-4 py-2.5">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-white/[0.05]">
                {jobs.map((j) => (
                  <tr key={j.id} className="align-top">
                    <td className="max-w-[280px] px-4 py-3">
                      <p className="font-semibold">{j.resourceTitle || j.title || 'Untitled / not saved'}</p>
                      <p className="mt-0.5 break-all text-[11px] text-slate-500">{j.url}</p>
                      {j.errorMessage && <p className="mt-1 text-[11px] text-rose-600">Error: {j.errorMessage}</p>}
                      {j.summary && <p className="mt-1 line-clamp-2 text-[11px] text-slate-400">{j.summary}</p>}
                    </td>
                    <td className="px-4 py-3">
                      <p className="font-medium">{j.subjectTitle || <span className="text-slate-400">Not detected</span>}</p>
                      <p className="text-[11px] text-slate-500">{j.topicLabel || '—'}</p>
                      {j.httpStatus && <Tag className="mt-1">HTTP {j.httpStatus}</Tag>}
                    </td>
                    <td className="px-4 py-3">
                      <span className={`badge ${JOB_STATUS_STYLE[j.status] ?? 'bg-slate-500/10 text-slate-500'}`}>{j.status}</span>
                      <p className="mt-1 text-[11px] text-slate-500">
                        Extraction: {j.generationStatus}
                        {j.resourcePublicationStatus ? ` · resource ${j.resourcePublicationStatus}` : ''}
                      </p>
                      {j.generationMessage && <p className="mt-1 max-w-[260px] text-[11px] leading-4 text-slate-500 dark:text-slate-400">{j.generationMessage}</p>}
                    </td>
                    <td className="px-4 py-3 font-bold tabular-nums">{j.questionCount}</td>
                    <td className="whitespace-nowrap px-4 py-3 text-[11px] text-slate-500">
                      {new Date(j.createdAt).toLocaleString()}
                      {j.completedAt && <p className="text-slate-400">done {new Date(j.completedAt).toLocaleString()}</p>}
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap gap-1.5">
                        <button onClick={() => setSelectedJobId(selectedJobId === j.id ? null : j.id)} className="btn-secondary px-2.5 py-1.5 text-[11px]"><Eye className="h-3 w-3" /> View content</button>
                        {j.questionCount > 0 && <button onClick={() => onEditQuestion(-1, j.id)} className="btn-secondary px-2.5 py-1.5 text-[11px]"><Pencil className="h-3 w-3" /> View / edit questions</button>}
                        {j.resourceId && j.status !== 'PUBLISHED' && (
                          <button disabled={busyJobId === j.id} onClick={() => publishJob(j.id)} className="btn-primary px-2.5 py-1.5 text-[11px]"><CheckCircle2 className="h-3 w-3" /> Approve & publish</button>
                        )}
                        {(j.status === 'FAILED' || (j.resourceId && j.generationStatus !== 'EXTRACTED' && j.status !== 'PUBLISHED')) && (
                          <button disabled={busyJobId === j.id} onClick={() => retryJob(j.id)} className="btn-secondary px-2.5 py-1.5 text-[11px]"><PlayCircle className="h-3 w-3" /> {j.resourceId ? 'Retry extraction' : 'Retry fetch'}</button>
                        )}
                        <button disabled={busyJobId === j.id} onClick={() => deleteJob(j)} className="btn-secondary px-2.5 py-1.5 text-[11px] text-rose-600"><Trash2 className="h-3 w-3" /> Delete</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {selectedJobId && (
        <JobDetailPanel
          jobId={selectedJobId}
          subjects={subjects}
          setToast={setToast}
          onClose={() => setSelectedJobId(null)}
          onEditQuestion={(qid) => { setSelectedJobId(null); onEditQuestion(qid, selectedJobId); }}
          invalidate={invalidate}
        />
      )}
    </div>
  );
}

function JobDetailPanel({ jobId, subjects, setToast, onClose, onEditQuestion, invalidate }: {
  jobId: number; subjects: SubjectSummary[]; setToast: (t: ToastState) => void; onClose: () => void;
  onEditQuestion: (qid: number) => void; invalidate: () => void;
}) {
  const { data, isLoading, error, refetch } = useQuery({
    queryKey: ['admin-job-detail', jobId],
    queryFn: () => api<IngestionJobDetail>(`/api/admin/resources/jobs/${jobId}`),
  });
  const [resourceForm, setResourceForm] = useState<Partial<AdminResourceView>>({});
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (data?.resource) setResourceForm(data.resource);
  }, [data?.resource?.id, data?.resource?.publicationStatus]);

  const saveResource = async () => {
    if (!data?.resource) return;
    setSaving(true);
    try {
      await api(`/api/admin/resources/${data.resource.id}`, {
        method: 'PUT',
        body: {
          title: resourceForm.title,
          publisher: resourceForm.publisher,
          author: resourceForm.author,
          publicationDate: resourceForm.publicationDate,
          subjectId: resourceForm.subjectId || undefined,
          topicLabel: resourceForm.topicLabel,
          summary: resourceForm.summary,
          extractedContent: resourceForm.extractedContent,
          attribution: resourceForm.attribution,
          sourceType: resourceForm.sourceType,
        },
      });
      setToast({ message: 'Imported resource content and metadata saved.', tone: 'success' });
      invalidate();
      refetch();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="card border-indigo-200 p-5 dark:border-indigo-500/30">
      <div className="mb-4 flex items-center justify-between gap-3">
        <h2 className="text-sm font-bold">Imported content & extracted questions · Job #{jobId}</h2>
        <button onClick={onClose} className="btn-ghost px-2 py-1 text-xs">Close</button>
      </div>
      {isLoading ? <Loading label="Loading import details…" /> : error ? <ErrorState message={(error as Error).message} onRetry={() => refetch()} /> : !data ? null : (
        <div className="space-y-5">
          <div className="grid gap-3 text-xs sm:grid-cols-3">
            <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]"><p className="text-[10px] uppercase text-slate-400">Submitted URL</p><p className="mt-1 break-all font-medium">{data.job.url}</p></div>
            <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]"><p className="text-[10px] uppercase text-slate-400">Status / extraction</p><p className="mt-1 font-medium">{data.job.status} · {data.job.generationStatus}</p><p className="mt-1 text-slate-500">{data.job.generationMessage || data.job.errorMessage || '—'}</p></div>
            <div className="rounded-xl bg-slate-50 p-3 dark:bg-white/[0.03]"><p className="text-[10px] uppercase text-slate-400">Detected assignment</p><p className="mt-1 font-medium">{data.job.subjectTitle || '—'} · {data.job.topicLabel || '—'}</p><p className="mt-1 text-slate-500">{data.job.questionCount} extracted draft question{data.job.questionCount === 1 ? '' : 's'}</p></div>
          </div>

          {data.resource ? (
            <div className="space-y-3">
              <h3 className="text-xs font-bold uppercase tracking-wide text-slate-400">Extracted resource (editable before publishing)</h3>
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="sm:col-span-2">
                  <label className="label">Title</label>
                  <input className="input" value={resourceForm.title ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, title: e.target.value }))} />
                </div>
                <div>
                  <label className="label">Subject</label>
                  <select className="input" value={resourceForm.subjectId ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, subjectId: e.target.value ? Number(e.target.value) : null }))}>
                    <option value="">Unassigned</option>
                    {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
                  </select>
                </div>
                <div>
                  <label className="label">Topic label</label>
                  <input className="input" value={resourceForm.topicLabel ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, topicLabel: e.target.value }))} />
                </div>
                <div>
                  <label className="label">Publisher</label>
                  <input className="input" value={resourceForm.publisher ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, publisher: e.target.value }))} />
                </div>
                <div>
                  <label className="label">Author</label>
                  <input className="input" value={resourceForm.author ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, author: e.target.value }))} />
                </div>
                <div className="sm:col-span-2">
                  <label className="label">Summary shown in the learning library</label>
                  <textarea rows={3} className="input resize-none" value={resourceForm.summary ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, summary: e.target.value }))} />
                </div>
                <div className="sm:col-span-2">
                  <label className="label">Extracted readable content (stored for admin review only; public library shows metadata and summary)</label>
                  <textarea rows={10} className="input font-mono text-[11px] leading-5" value={resourceForm.extractedContent ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, extractedContent: e.target.value }))} />
                </div>
                <div className="sm:col-span-2">
                  <label className="label">Attribution</label>
                  <input className="input" value={resourceForm.attribution ?? ''} onChange={(e) => setResourceForm((f) => ({ ...f, attribution: e.target.value }))} />
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <button onClick={saveResource} disabled={saving} className="btn-secondary"><Save className="h-4 w-4" /> {saving ? 'Saving…' : 'Save resource edits'}</button>
                <a href={data.resource.url} target="_blank" rel="noreferrer noopener" className="btn-ghost text-xs">Open source URL</a>
                <Tag>Resource status: {data.resource.publicationStatus}</Tag>
              </div>
            </div>
          ) : <p className="rounded-xl bg-amber-500/10 p-3 text-xs text-amber-700">No extracted resource was saved for this job. {data.job.errorMessage || 'Retry the fetch or check the URL.'}</p>}

          <div>
            <h3 className="mb-2 text-xs font-bold uppercase tracking-wide text-slate-400">Extracted draft questions ({data.questions.length})</h3>
            {data.questions.length === 0 ? (
              <p className="rounded-xl bg-slate-50 p-3 text-xs text-slate-500 dark:bg-white/[0.03]">
                No questions were extracted for this import. {data.job.generationMessage || data.job.errorMessage || 'Retry extraction or ingest a URL that contains interview Q&A.'}
              </p>
            ) : (
              <div className="space-y-2">
                {data.questions.map((q) => (
                  <div key={q.id} className="flex flex-wrap items-start justify-between gap-2 rounded-xl border border-slate-200 p-3 text-xs dark:border-white/10">
                    <div className="min-w-0 flex-1">
                      <p className="font-semibold">{q.title}</p>
                      <p className="mt-1 text-[11px] text-slate-500">{q.subjectTitle} · {q.topicTitle} · {q.difficulty} · {q.publicationStatus}{q.frequentlyAsked ? ' · frequently asked' : ''}</p>
                      {q.similarityWarning && <p className="mt-1 rounded-lg bg-amber-500/10 px-2 py-1 text-[10px] leading-4 text-amber-700 dark:text-amber-300">Similarity warning: {q.similarityWarning}</p>}
                    </div>
                    <button onClick={() => onEditQuestion(q.id)} className="btn-secondary px-2.5 py-1.5 text-[11px]"><Pencil className="h-3 w-3" /> Edit in review</button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}

// ---------------------------------------------------------------------------
// Question review
// ---------------------------------------------------------------------------

function ReviewTab({ setToast, jobId, clearJobFilter, editQuestionId, setEditQuestionId }: {
  setToast: (t: ToastState) => void; jobId: number | null; clearJobFilter: () => void;
  editQuestionId: number | null; setEditQuestionId: (id: number | null) => void;
}) {
  const queryClient = useQueryClient();
  const [statusFilter, setStatusFilter] = useState('DRAFT');
  const [search, setSearch] = useState('');
  const [searchInput, setSearchInput] = useState('');
  const [creatingNew, setCreatingNew] = useState(false);

  const { data: questions = [], isLoading, error, refetch } = useQuery({
    queryKey: ['admin-questions', statusFilter, jobId, search],
    queryFn: () => api<AdminQuestionSummary[]>('/api/admin/questions', {
      params: { status: statusFilter || undefined, jobId: jobId ?? undefined, search: search || undefined },
    }),
  });

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['admin-questions'] });
    queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
    queryClient.invalidateQueries({ queryKey: ['questions'] });
    queryClient.invalidateQueries({ queryKey: ['subjects'] });
  };

  const publish = async (q: AdminQuestionSummary, publishIt: boolean) => {
    try {
      await api(`/api/admin/questions/${q.id}/${publishIt ? 'publish' : 'unpublish'}`, { method: 'POST' });
      setToast({ message: `"${q.title}" ${publishIt ? 'published to the question bank' : 'moved back to draft'}.`, tone: 'success' });
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  const remove = async (q: AdminQuestionSummary) => {
    if (!window.confirm(`Delete question "${q.title}"? This cannot be undone.`)) return;
    try {
      await api(`/api/admin/questions/${q.id}`, { method: 'DELETE' });
      setToast({ message: 'Question deleted.', tone: 'success' });
      if (editQuestionId === q.id) setEditQuestionId(null);
      invalidate();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2">
        <form onSubmit={(e) => { e.preventDefault(); setSearch(searchInput.trim()); }} className="relative min-w-[240px] flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
          <input value={searchInput} onChange={(e) => setSearchInput(e.target.value)} placeholder="Search drafts and published questions…" className="input py-2 pl-9 text-xs" />
        </form>
        <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} className="input w-auto py-2 text-xs">
          <option value="DRAFT">Drafts</option>
          <option value="PUBLISHED">Published</option>
          <option value="">All statuses</option>
        </select>
        {jobId !== null && <button onClick={clearJobFilter} className="btn-secondary px-3 py-2 text-xs">Clear job filter (job #{jobId})</button>}
        <button onClick={() => { setCreatingNew(true); setEditQuestionId(null); }} className="btn-primary px-3 py-2 text-xs"><Plus className="h-3.5 w-3.5" /> New question</button>
        <button onClick={() => refetch()} className="btn-ghost px-2 py-2 text-xs"><RefreshCw className="h-3.5 w-3.5" /> Refresh</button>
      </div>

      {creatingNew && (
        <QuestionEditor
          questionId={null}
          setToast={setToast}
          onClose={() => setCreatingNew(false)}
          onSaved={() => { invalidate(); refetch(); }}
        />
      )}

      {editQuestionId !== null && (
        <QuestionEditor
          questionId={editQuestionId}
          setToast={setToast}
          onClose={() => setEditQuestionId(null)}
          onSaved={() => { invalidate(); refetch(); }}
        />
      )}

      {isLoading ? <Loading label="Loading review queue…" /> : error ? <ErrorState message={(error as Error).message} onRetry={() => refetch()} /> : questions.length === 0 ? (
        <EmptyState icon={<FileText className="h-6 w-6" />} title="No questions in this view" description="Extracted drafts from URL ingestion appear here for editing and approval before publication." />
      ) : (
        <div className="card overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[900px] text-left text-xs">
              <thead className="bg-slate-50 text-[11px] uppercase tracking-wide text-slate-400 dark:bg-white/[0.03]">
                <tr><th className="px-4 py-2.5">Question</th><th className="px-4 py-2.5">Subject / topic</th><th className="px-4 py-2.5">Classification</th><th className="px-4 py-2.5">Status</th><th className="px-4 py-2.5">Actions</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-white/[0.05]">
                {questions.map((q) => (
                  <tr key={q.id} className={editQuestionId === q.id ? 'bg-indigo-50/60 align-top dark:bg-indigo-500/5' : 'align-top'}>
                    <td className="max-w-[340px] px-4 py-3">
                      <p className="font-semibold">{q.title}</p>
                      <p className="mt-1 text-[11px] text-slate-500">{q.slug}</p>
                      <div className="mt-1 flex flex-wrap gap-1">{q.tags.slice(0, 4).map((t) => <Tag key={t}>{t}</Tag>)}</div>
                      {(q.sourceResourceId || q.ingestionJobId) && <p className="mt-1 text-[10px] text-slate-400">source resource #{q.sourceResourceId ?? '—'} · job #{q.ingestionJobId ?? '—'}</p>}
                      {q.similarityWarning && <p className="mt-1 rounded-lg bg-amber-500/10 px-2 py-1 text-[10px] leading-4 text-amber-700 dark:text-amber-300">Similarity warning: {q.similarityWarning}</p>}
                    </td>
                    <td className="px-4 py-3"><p className="font-medium">{q.subjectTitle}</p><p className="text-[11px] text-slate-500">{q.topicTitle}{q.subtopicTitle ? ` · ${q.subtopicTitle}` : ''}</p></td>
                    <td className="px-4 py-3"><p>{q.difficulty} · {q.experienceLevel}</p><p className="text-[11px] text-slate-500">{q.questionType}{q.frequentlyAsked ? ' · frequently asked' : ''}</p></td>
                    <td className="px-4 py-3"><span className={`badge ${q.publicationStatus === 'PUBLISHED' ? 'bg-emerald-500/10 text-emerald-600' : 'bg-amber-500/10 text-amber-600'}`}>{q.publicationStatus}</span></td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap gap-1.5">
                        <button onClick={() => { setCreatingNew(false); setEditQuestionId(editQuestionId === q.id ? null : q.id); }} className="btn-secondary px-2.5 py-1.5 text-[11px]"><Pencil className="h-3 w-3" /> {editQuestionId === q.id ? 'Close editor' : 'Edit'}</button>
                        {q.publicationStatus === 'DRAFT'
                          ? <button onClick={() => publish(q, true)} className="btn-primary px-2.5 py-1.5 text-[11px]"><CheckCircle2 className="h-3 w-3" /> Publish</button>
                          : <button onClick={() => publish(q, false)} className="btn-secondary px-2.5 py-1.5 text-[11px]">Unpublish</button>}
                        <button onClick={() => remove(q)} className="btn-secondary px-2.5 py-1.5 text-[11px] text-rose-600"><Trash2 className="h-3 w-3" /> Delete</button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}

type QuestionEditorForm = {
  title: string;
  subjectId: number | null;
  topicId: number | null;
  subtopicId?: number | null;
  difficulty: string;
  experienceLevel: string;
  questionType: string;
  javaVersion?: string | null;
  springVersion?: string | null;
  publicationStatus: 'DRAFT' | 'PUBLISHED';
  frequentlyAsked: boolean;
  answers: { quick: string; detailed: string; realWorld: string };
  practicalExample?: string | null;
  codeExample?: string | null;
  commonMistakes?: string | null;
  interviewerExpectations?: string | null;
  followUps: { prompt: string; answer: string }[];
  references: { title: string; url: string }[];
};

function emptyQuestionForm(): QuestionEditorForm {
  return {
    title: '', subjectId: null, topicId: null, subtopicId: null,
    difficulty: 'MEDIUM', experienceLevel: 'MID', questionType: 'CONCEPTUAL',
    javaVersion: '', springVersion: '', publicationStatus: 'DRAFT', frequentlyAsked: false,
    answers: { quick: '', detailed: '', realWorld: '' },
    practicalExample: '', codeExample: '', commonMistakes: '', interviewerExpectations: '',
    followUps: [], references: [],
  };
}

function QuestionEditor({ questionId, setToast, onClose, onSaved }: {
  questionId: number | null; setToast: (t: ToastState) => void; onClose: () => void; onSaved: () => void;
}) {
  const isCreate = questionId === null;
  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });
  const { data: q, isLoading, error, refetch } = useQuery({
    queryKey: ['admin-question', questionId],
    queryFn: () => api<AdminQuestionDetail>(`/api/admin/questions/${questionId}`),
    enabled: questionId !== null,
  });
  const [form, setForm] = useState<QuestionEditorForm | null>(isCreate ? emptyQuestionForm() : null);
  const [tagsText, setTagsText] = useState('');
  const [referencesText, setReferencesText] = useState('');
  const [saving, setSaving] = useState(false);
  const [checking, setChecking] = useState(false);
  const [pendingCheck, setPendingCheck] = useState<QuestionSimilarityCheck | null>(null);

  useEffect(() => {
    if (q && questionId !== null) {
      setForm({
        title: q.title, subjectId: q.subjectId ?? null, topicId: q.topicId ?? null, subtopicId: q.subtopicId ?? null,
        difficulty: q.difficulty, experienceLevel: q.experienceLevel, questionType: q.questionType,
        javaVersion: q.javaVersion ?? '', springVersion: q.springVersion ?? '',
        publicationStatus: q.publicationStatus, frequentlyAsked: q.frequentlyAsked,
        answers: { ...q.answers },
        practicalExample: q.practicalExample ?? '', codeExample: q.codeExample ?? '',
        commonMistakes: q.commonMistakes ?? '', interviewerExpectations: q.interviewerExpectations ?? '',
        followUps: q.followUps ?? [], references: q.references ?? [],
      });
      setTagsText((q.tags ?? []).join(', '));
      setReferencesText((q.references ?? []).map((r) => `${r.title} | ${r.url}`).join('\n'));
      setPendingCheck(null);
    }
  }, [q?.id, q?.updatedAt]);

  useEffect(() => {
    if (isCreate && subjects.length > 0) {
      setForm((f) => (f && f.subjectId === null ? { ...f, subjectId: subjects[0].id } : f));
    }
  }, [isCreate, subjects]);

  const selectedSubject = subjects.find((s) => s.id === form?.subjectId);
  const { data: subjectDetail } = useQuery({
    queryKey: ['subject', selectedSubject?.slug],
    queryFn: () => api<SubjectDetail>(`/api/subjects/${selectedSubject?.slug}`),
    enabled: !!selectedSubject?.slug,
  });
  const topics = subjectDetail?.topics ?? [];
  const selectedTopic = topics.find((t) => t.id === form?.topicId);

  if (!isCreate && isLoading) return <Loading label="Loading question editor…" />;
  if (!isCreate && error) return <ErrorState message={(error as Error).message} onRetry={() => refetch()} />;
  if (!form) return null;

  const update = <K extends keyof QuestionEditorForm>(key: K, value: QuestionEditorForm[K]) =>
    setForm((f) => (f ? { ...f, [key]: value } : f));

  const updateAnswer = (key: 'quick' | 'detailed' | 'realWorld', value: string) => {
    setForm((f) => (f ? { ...f, answers: { ...f.answers, [key]: value } } : f));
  };

  const buildPayload = (acknowledgeSimilar: boolean) => ({
    title: form.title,
    subjectId: form.subjectId,
    topicId: form.topicId,
    subtopicId: form.subtopicId || null,
    difficulty: form.difficulty,
    experienceLevel: form.experienceLevel,
    questionType: form.questionType,
    javaVersion: form.javaVersion || null,
    springVersion: form.springVersion || null,
    tags: tagsText.split(',').map((t) => t.trim().toLowerCase()).filter(Boolean),
    quick: form.answers.quick,
    detailed: form.answers.detailed,
    realWorld: form.answers.realWorld,
    practicalExample: form.practicalExample || null,
    codeExample: form.codeExample || null,
    commonMistakes: form.commonMistakes || null,
    interviewerExpectations: form.interviewerExpectations || null,
    followUps: form.followUps,
    references: form.references,
    frequentlyAsked: form.frequentlyAsked,
    publicationStatus: form.publicationStatus,
    acknowledgeSimilar,
  });

  const persist = async (acknowledgeSimilar: boolean) => {
    setSaving(true);
    try {
      if (isCreate) {
        const created = await api<AdminQuestionDetail>('/api/admin/questions', {
          method: 'POST',
          body: buildPayload(acknowledgeSimilar),
        });
        setToast({
          message: `Created question "${created.title}"${acknowledgeSimilar ? ' as a distinct question after similarity review' : ''}.`,
          tone: 'success',
        });
        onSaved();
        onClose();
      } else {
        await api(`/api/admin/questions/${questionId}`, {
          method: 'PUT',
          body: buildPayload(acknowledgeSimilar),
        });
        setToast({ message: 'Question saved.', tone: 'success' });
        setPendingCheck(null);
        refetch();
        onSaved();
      }
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSaving(false);
    }
  };

  const preflightAndSave = async () => {
    if (!form) return;
    if (!form.title.trim() || !form.subjectId || !form.topicId) {
      setToast({ message: 'Title, subject and topic are required before saving.', tone: 'error' });
      return;
    }
    setChecking(true);
    try {
      const check = await api<QuestionSimilarityCheck>('/api/admin/questions/check-similarity', {
        method: 'POST',
        params: questionId !== null ? { excludeId: questionId } : undefined,
        body: buildPayload(false),
      });
      if (check.hasWarnings) {
        setPendingCheck(check);
        return;
      }
      await persist(false);
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setChecking(false);
    }
  };

  const applySuggestedCategory = () => {
    const suggestion = pendingCheck?.suggestedCategory;
    if (!suggestion || suggestion.subjectId == null) return;
    setForm((f) => f ? {
      ...f,
      subjectId: suggestion.subjectId ?? f.subjectId,
      topicId: suggestion.topicId ?? f.topicId,
      subtopicId: null,
    } : f);
    setPendingCheck(null);
    setToast({ message: 'Suggested category applied. Run the check again before saving.', tone: 'success' });
  };

  return (
    <div className="card border-indigo-200 p-5 dark:border-indigo-500/30">
      {!isCreate && q?.similarityWarning && (
        <div className="mb-4 rounded-xl bg-amber-500/10 p-3 text-xs leading-5 text-amber-800 dark:text-amber-200">
          <span className="font-bold">Similarity warning from import:</span> {q.similarityWarning}
        </div>
      )}
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-bold">{isCreate ? 'Create a new question' : `Edit question · ${q?.slug}`}</h2>
        <div className="flex gap-2">
          <button onClick={preflightAndSave} disabled={saving || checking} className="btn-primary px-3 py-2 text-xs">
            <Save className="h-3.5 w-3.5" /> {checking ? 'Checking similarity…' : saving ? 'Saving…' : isCreate ? 'Check & create question' : 'Check & save changes'}
          </button>
          <button onClick={onClose} className="btn-ghost px-2 py-1 text-xs">Close</button>
        </div>
      </div>

      {pendingCheck && (
        <div className="mb-4 rounded-xl border border-amber-400/40 bg-amber-50 p-4 text-xs dark:bg-amber-500/10">
          <p className="font-bold text-amber-800 dark:text-amber-200">Similarity check: review before saving</p>
          <p className="mt-1 leading-5 text-amber-800 dark:text-amber-200">{pendingCheck.message}</p>
          {pendingCheck.matches.length > 0 && (
            <div className="mt-3 space-y-2">
              {pendingCheck.matches.map((m) => (
                <div key={m.id} className="rounded-lg border border-amber-400/30 bg-white/70 p-2.5 dark:bg-black/20">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-semibold">#{m.id} · {m.title}</span>
                    <span className={`badge ${m.exact ? 'bg-rose-500/10 text-rose-600' : 'bg-amber-500/10 text-amber-700'}`}>
                      {m.exact ? 'Exact duplicate' : 'Similar'}
                    </span>
                    <span className="text-[10px] text-slate-500">{m.subjectTitle}{m.topicTitle ? ` · ${m.topicTitle}` : ''} · score {m.score}</span>
                  </div>
                  <p className="mt-1 text-[11px] text-slate-500 dark:text-slate-400">{m.reasons.join('; ')}</p>
                </div>
              ))}
            </div>
          )}
          {pendingCheck.suggestedCategory && (
            <div className="mt-3 rounded-lg border border-indigo-400/30 bg-indigo-50/70 p-2.5 dark:bg-indigo-500/10">
              <p className="font-semibold text-indigo-700 dark:text-indigo-300">
                Suggested category: {pendingCheck.suggestedCategory.subjectTitle ?? 'Unknown subject'}
                {pendingCheck.suggestedCategory.topicTitle ? ` · ${pendingCheck.suggestedCategory.topicTitle}` : ''}
                <span className="ml-2 font-normal">({pendingCheck.suggestedCategory.status}, confidence {pendingCheck.suggestedCategory.confidence})</span>
              </p>
              <p className="mt-1 text-[11px] text-slate-600 dark:text-slate-300">{pendingCheck.suggestedCategory.reason}</p>
              {pendingCheck.suggestedCategory.subjectId != null && pendingCheck.suggestedCategory.subjectId !== form.subjectId && (
                <button type="button" onClick={applySuggestedCategory} className="btn-secondary mt-2 px-2.5 py-1.5 text-[11px]">
                  Use suggested category
                </button>
              )}
            </div>
          )}
          <div className="mt-3 flex flex-wrap gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={() => persist(true)}
              className="btn-primary px-3 py-2 text-xs"
            >
              {saving ? 'Saving…' : pendingCheck.exactMatch ? 'Save anyway as a distinct question' : 'Keep as a distinct question and save'}
            </button>
            <button type="button" disabled={saving} onClick={() => setPendingCheck(null)} className="btn-secondary px-3 py-2 text-xs">
              Cancel and edit existing instead
            </button>
          </div>
          <p className="mt-2 text-[11px] leading-4 text-slate-500 dark:text-slate-400">
            Similar questions are never rejected automatically. Choose to edit/delete the existing question, or explicitly save this one as distinct.
          </p>
        </div>
      )}

      <div className="space-y-4 text-xs">
        <div>
          <label className="label">Title / interview question</label>
          <textarea rows={2} className="input resize-none" value={form.title} onChange={(e) => update('title', e.target.value)} />
        </div>
        <div className="grid gap-3 sm:grid-cols-3">
          <div>
            <label className="label">Subject</label>
            <select className="input" value={form.subjectId ?? ''} onChange={(e) => {
              const sid = Number(e.target.value);
              setForm((f) => f ? { ...f, subjectId: sid || null, topicId: null, subtopicId: null } : f);
              setPendingCheck(null);
            }}>
              <option value="">Select subject…</option>
              {subjects.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
            </select>
          </div>
          <div>
            <label className="label">Topic</label>
            <select className="input" value={form.topicId ?? ''} onChange={(e) => setForm((f) => f ? { ...f, topicId: e.target.value ? Number(e.target.value) : null, subtopicId: null } : f)}>
              <option value="">Select topic…</option>
              {topics.map((t) => <option key={t.id} value={t.id}>{t.title}</option>)}
            </select>
          </div>
          <div>
            <label className="label">Subtopic (optional)</label>
            <select className="input" value={form.subtopicId ?? ''} onChange={(e) => update('subtopicId', e.target.value ? Number(e.target.value) : null)}>
              <option value="">None</option>
              {(selectedTopic?.subtopics ?? []).map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
            </select>
          </div>
        </div>
        <div className="grid gap-3 sm:grid-cols-3 lg:grid-cols-6">
          <div><label className="label">Difficulty</label><select className="input" value={form.difficulty} onChange={(e) => update('difficulty', e.target.value)}>{DIFFICULTIES.map((d) => <option key={d}>{d}</option>)}</select></div>
          <div><label className="label">Experience</label><select className="input" value={form.experienceLevel} onChange={(e) => update('experienceLevel', e.target.value)}>{LEVELS.map((l) => <option key={l}>{l}</option>)}</select></div>
          <div><label className="label">Type</label><select className="input" value={form.questionType} onChange={(e) => update('questionType', e.target.value)}>{TYPES.map((t) => <option key={t}>{t}</option>)}</select></div>
          <div><label className="label">Java version</label><input className="input" value={form.javaVersion ?? ''} onChange={(e) => update('javaVersion', e.target.value)} /></div>
          <div><label className="label">Spring version</label><input className="input" value={form.springVersion ?? ''} onChange={(e) => update('springVersion', e.target.value)} /></div>
          <div><label className="label">Publication</label><select className="input" value={form.publicationStatus} onChange={(e) => update('publicationStatus', e.target.value as 'DRAFT' | 'PUBLISHED')}><option value="DRAFT">DRAFT</option><option value="PUBLISHED">PUBLISHED</option></select></div>
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <div><label className="label">Tags (comma separated)</label><input className="input" value={tagsText} onChange={(e) => setTagsText(e.target.value)} /></div>
          <label className="mt-6 flex items-center gap-2 font-medium"><input type="checkbox" checked={form.frequentlyAsked} onChange={(e) => update('frequentlyAsked', e.target.checked)} className="h-4 w-4 accent-indigo-600" /> Frequently asked interview question</label>
        </div>
        <div className="grid gap-3 lg:grid-cols-3">
          <div><label className="label">Quick answer (required)</label><textarea rows={5} className="input" value={form.answers.quick} onChange={(e) => updateAnswer('quick', e.target.value)} /></div>
          <div><label className="label">Detailed technical explanation (required)</label><textarea rows={8} className="input" value={form.answers.detailed} onChange={(e) => updateAnswer('detailed', e.target.value)} /></div>
          <div><label className="label">Real-world answer/example (required)</label><textarea rows={5} className="input" value={form.answers.realWorld} onChange={(e) => updateAnswer('realWorld', e.target.value)} /></div>
        </div>
        <div className="grid gap-3 lg:grid-cols-2">
          <div><label className="label">Practical example</label><textarea rows={3} className="input" value={form.practicalExample ?? ''} onChange={(e) => update('practicalExample', e.target.value)} /></div>
          <div><label className="label">Java code example (where applicable)</label><textarea rows={3} className="input font-mono text-[11px]" value={form.codeExample ?? ''} onChange={(e) => update('codeExample', e.target.value)} /></div>
          <div><label className="label">Common mistakes / misconceptions</label><textarea rows={3} className="input" value={form.commonMistakes ?? ''} onChange={(e) => update('commonMistakes', e.target.value)} /></div>
          <div><label className="label">Interviewer expectations</label><textarea rows={3} className="input" value={form.interviewerExpectations ?? ''} onChange={(e) => update('interviewerExpectations', e.target.value)} /></div>
        </div>
        <div>
          <div className="mb-2 flex items-center justify-between">
            <label className="label mb-0">Follow-up questions</label>
            <button type="button" onClick={() => update('followUps', [...form.followUps, { prompt: '', answer: '' }])} className="btn-secondary px-2.5 py-1.5 text-[11px]"><Plus className="h-3 w-3" /> Add follow-up</button>
          </div>
          <div className="space-y-2">
            {form.followUps.map((f, i) => (
              <div key={i} className="grid gap-2 rounded-xl border border-slate-200 p-3 sm:grid-cols-[1fr_1.5fr_auto] dark:border-white/10">
                <input className="input" placeholder="Follow-up prompt" value={f.prompt} onChange={(e) => update('followUps', form.followUps.map((x, j) => j === i ? { ...x, prompt: e.target.value } : x))} />
                <textarea rows={2} className="input" placeholder="Expected answer" value={f.answer} onChange={(e) => update('followUps', form.followUps.map((x, j) => j === i ? { ...x, answer: e.target.value } : x))} />
                <button type="button" onClick={() => update('followUps', form.followUps.filter((_, j) => j !== i))} className="btn-ghost px-2 py-1 text-rose-500"><Trash2 className="h-3.5 w-3.5" /></button>
              </div>
            ))}
          </div>
        </div>
        <div>
          <label className="label">References (one per line as "Title | https://url")</label>
          <textarea
            rows={2}
            className="input font-mono text-[11px]"
            value={referencesText}
            onChange={(e) => {
              setReferencesText(e.target.value);
              update('references', e.target.value.split('\n').map((line) => {
                const [title, ...rest] = line.split('|');
                return { title: (title ?? '').trim(), url: rest.join('|').trim() };
              }).filter((r) => r.title && r.url));
            }}
          />
        </div>
        <div className="flex justify-end gap-2">
          <button onClick={preflightAndSave} disabled={saving || checking} className="btn-primary">
            <Save className="h-4 w-4" /> {checking ? 'Checking similarity…' : saving ? 'Saving…' : isCreate ? 'Check & create question' : 'Check & save changes'}
          </button>
        </div>
      </div>
    </div>
  );
}

// ---------------------------------------------------------------------------
// AI configuration (optional provider)
// ---------------------------------------------------------------------------

function AiTab({ setToast }: { setToast: (t: ToastState) => void }) {
  const queryClient = useQueryClient();
  const [aiForm, setAiForm] = useState<Partial<AdminAiConfig>>({});
  const [savingAi, setSavingAi] = useState(false);

  const { data: aiConfig, isLoading: aiLoading, refetch: refetchAi } = useQuery({
    queryKey: ['admin-ai-config'],
    queryFn: () => api<AdminAiConfig>('/api/admin/ai/config'),
  });

  useEffect(() => {
    if (aiConfig) setAiForm({ baseUrl: aiConfig.baseUrl, model: aiConfig.model, enabled: aiConfig.enabled, maxOutputTokens: aiConfig.maxOutputTokens, temperature: aiConfig.temperature, dailyRequestLimit: aiConfig.dailyRequestLimit });
  }, [aiConfig]);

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
      queryClient.invalidateQueries({ queryKey: ['admin-jobs'] });
      refetchAi();
    } catch (err) {
      setToast({ message: (err as Error).message, tone: 'error' });
    } finally {
      setSavingAi(false);
    }
  };

  if (aiLoading) return <Loading label="Loading AI configuration…" />;
  if (!aiConfig) return <ErrorState message="Could not load AI configuration." onRetry={() => refetchAi()} />;

  return (
    <form onSubmit={saveAi} className="card max-w-2xl space-y-4 p-5">
      <div className="flex items-start justify-between gap-4">
        <div>
          <h2 className="flex items-center gap-2 text-sm font-bold"><Bot className="h-4 w-4 text-indigo-500" /> Optional AI provider</h2>
          <p className="mt-1 text-xs leading-5 text-slate-500 dark:text-slate-400">
            Uses an OpenAI-compatible chat completions endpoint. The API key is read only from the server environment variable
            <code className="mx-1 rounded bg-slate-100 px-1.5 py-0.5 text-[11px] dark:bg-white/10">{aiConfig.apiKeyEnvVar}</code>
            and is never stored in the database or returned by the API. URL ingestion still extracts and saves content when AI is unavailable.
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
  );
}
