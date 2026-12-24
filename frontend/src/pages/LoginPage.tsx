import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, BookOpen, CheckCircle2, Code2, Layers, ListChecks, MessageSquare } from 'lucide-react';
import { useAuth } from '../context/AuthContext';
import { ApiError } from '../services/api';

export function AuthShell({ children, title, subtitle }: { children: React.ReactNode; title: string; subtitle: string }) {
  return (
    <div className="grid min-h-screen bg-slate-50 dark:bg-[#080c18] lg:grid-cols-2">
      <div className="relative hidden overflow-hidden bg-gradient-to-br from-indigo-700 via-indigo-800 to-slate-950 p-12 text-white lg:flex lg:flex-col lg:justify-between">
        <div className="absolute -left-24 -top-24 h-96 w-96 rounded-full bg-violet-500/30 blur-3xl" />
        <div className="absolute -bottom-32 -right-16 h-[28rem] w-[28rem] rounded-full bg-sky-500/20 blur-3xl" />
        <div className="relative flex items-center gap-3">
          <span className="flex h-11 w-11 items-center justify-center rounded-2xl bg-white/15 backdrop-blur">
            <BookOpen className="h-6 w-6" />
          </span>
          <span className="text-xl font-bold tracking-tight">Backend Interview Academy</span>
        </div>
        <div className="relative">
          <h2 className="max-w-lg text-4xl font-bold leading-tight tracking-tight">
            Walk into your Java backend interview prepared, not hopeful.
          </h2>
          <p className="mt-4 max-w-md text-indigo-200">
            Structured curriculum, real production scenarios, spaced-repetition revision and mock interviews with
            honest evaluation.
          </p>
          <div className="mt-9 grid max-w-md grid-cols-2 gap-4">
            {[
              { icon: Code2, label: 'Coding & SQL labs' },
              { icon: Layers, label: 'HLD & LLD system design' },
              { icon: MessageSquare, label: 'Mock interviews' },
              { icon: ListChecks, label: 'Adaptive revision' },
            ].map((f) => (
              <div key={f.label} className="flex items-center gap-2.5 rounded-xl bg-white/10 px-3.5 py-3 text-sm font-medium backdrop-blur">
                <f.icon className="h-4 w-4 text-indigo-200" /> {f.label}
              </div>
            ))}
          </div>
        </div>
        <p className="relative text-xs text-indigo-300">Built for Java 21, Spring Boot 3 and modern backend interviews.</p>
      </div>

      <div className="flex items-center justify-center px-5 py-12">
        <div className="w-full max-w-md">
          <div className="mb-8 flex items-center gap-2.5 lg:hidden">
            <span className="flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-600 text-white">
              <BookOpen className="h-5 w-5" />
            </span>
            <span className="text-lg font-bold">Backend Interview Academy</span>
          </div>
          <h1 className="text-2xl font-bold tracking-tight sm:text-3xl">{title}</h1>
          <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">{subtitle}</p>
          <div className="mt-7">{children}</div>
        </div>
      </div>
    </div>
  );
}

export default function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setSubmitting(true);
    try {
      await login(email.trim(), password);
      navigate('/dashboard');
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to sign in. Is the backend running?');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <AuthShell title="Welcome back" subtitle="Sign in to continue your interview preparation.">
      <form onSubmit={submit} className="space-y-4">
        <div>
          <label className="label" htmlFor="email">Email or username</label>
          <input id="email" type="text" required autoComplete="username" className="input" placeholder="Username or you@example.com" value={email} onChange={(e) => setEmail(e.target.value)} />
        </div>
        <div>
          <label className="label" htmlFor="password">Password</label>
          <input id="password" type="password" required autoComplete="current-password" className="input" placeholder="••••••••" value={password} onChange={(e) => setPassword(e.target.value)} />
        </div>
        {error && <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 px-3.5 py-2.5 text-sm text-rose-600 dark:text-rose-300">{error}</div>}
        <button type="submit" disabled={submitting} className="btn-primary w-full">
          {submitting ? 'Signing in…' : 'Sign in'} <ArrowRight className="h-4 w-4" />
        </button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-500 dark:text-slate-400">
        New here? <Link to="/register" className="font-semibold text-indigo-600 hover:text-indigo-500 dark:text-indigo-400">Create an account</Link>
      </p>
      <div className="mt-8 rounded-xl border border-slate-200 bg-white p-4 text-xs leading-5 text-slate-500 dark:border-white/[0.06] dark:bg-white/[0.03] dark:text-slate-400">
        <p className="mb-1 flex items-center gap-1.5 font-semibold text-slate-700 dark:text-slate-200">
          <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500" /> Email or admin-created username accounts
        </p>
        Sign in with a username and password created by an administrator, or register with your own email. No credentials are bundled in the app; your progress is saved to PostgreSQL.
      </div>
    </AuthShell>
  );
}
