import { useQuery } from '@tanstack/react-query';
import { BookOpen, ChevronLeft, LogOut, Menu, Moon, Search, ShieldCheck, Sun, X } from 'lucide-react';
import { useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { api } from '../services/api';
import type { SubjectSummary } from '../types/api';
import { useAuth } from '../context/AuthContext';
import { useTheme } from '../context/ThemeContext';
import { NAV_GROUPS } from './nav';

export default function Layout() {
  const { user, logout } = useAuth();
  const { theme, toggle } = useTheme();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [collapsed, setCollapsed] = useState(false);
  const [search, setSearch] = useState('');
  const navigate = useNavigate();
  const location = useLocation();

  const { data: subjects = [] } = useQuery({
    queryKey: ['subjects'],
    queryFn: () => api<SubjectSummary[]>('/api/subjects'),
  });

  const grouped = subjects.reduce<Record<string, SubjectSummary[]>>((acc, s) => {
    (acc[s.category] ||= []).push(s);
    return acc;
  }, {});

  const closeMobile = () => setMobileOpen(false);

  const submitSearch = (e: React.FormEvent) => {
    e.preventDefault();
    if (search.trim()) navigate(`/search?q=${encodeURIComponent(search.trim())}`);
  };

  const sidebar = (
    <aside
      className={`flex h-full flex-col border-r border-slate-200 bg-white/80 backdrop-blur-xl transition-all dark:border-white/[0.06] dark:bg-[#0a0f1f]/90 ${
        collapsed ? 'w-[72px]' : 'w-[272px]'
      }`}
    >
      <div className="flex h-16 shrink-0 items-center gap-2.5 border-b border-slate-200 px-4 dark:border-white/[0.06]">
        <Link to="/dashboard" onClick={closeMobile} className="flex min-w-0 items-center gap-2.5">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-500 to-violet-600 text-white shadow-lg shadow-indigo-600/30">
            <BookOpen className="h-5 w-5" />
          </span>
          {!collapsed && (
            <span className="truncate text-[15px] font-bold tracking-tight">
              Backend<span className="text-indigo-500">Academy</span>
            </span>
          )}
        </Link>
        <button
          onClick={() => setCollapsed((c) => !c)}
          className="ml-auto hidden rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-white/[0.06] dark:hover:text-white lg:block"
          aria-label="Toggle sidebar width"
        >
          <ChevronLeft className={`h-4 w-4 transition-transform ${collapsed ? 'rotate-180' : ''}`} />
        </button>
        <button onClick={closeMobile} className="ml-auto rounded-lg p-1.5 text-slate-500 lg:hidden" aria-label="Close navigation">
          <X className="h-5 w-5" />
        </button>
      </div>

      <nav className="scrollbar-thin flex-1 space-y-5 overflow-y-auto px-3 py-4">
        {NAV_GROUPS.map((group) => (
          <div key={group.label}>
            {!collapsed && (
              <p className="mb-1.5 px-2.5 text-[10px] font-bold uppercase tracking-[0.16em] text-slate-400 dark:text-slate-500">{group.label}</p>
            )}
            <div className="space-y-0.5">
              {group.items.map((item) => {
                const Icon = item.icon;
                return (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    onClick={closeMobile}
                    title={collapsed ? item.label : undefined}
                    className={({ isActive }) =>
                      `flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-[13px] font-medium transition ${
                        isActive
                          ? 'bg-indigo-500/10 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-300'
                          : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-white/[0.05] dark:hover:text-white'
                      } ${collapsed ? 'justify-center' : ''}`
                    }
                  >
                    <Icon className="h-[17px] w-[17px] shrink-0" />
                    {!collapsed && <span className="truncate">{item.label}</span>}
                  </NavLink>
                );
              })}
            </div>
          </div>
        ))}

        <div>
          {!collapsed && (
            <p className="mb-1.5 px-2.5 text-[10px] font-bold uppercase tracking-[0.16em] text-slate-400 dark:text-slate-500">
              Curriculum
            </p>
          )}
          <div className="space-y-0.5">
            {Object.entries(grouped).map(([category, list]) => (
              <div key={category} className="mb-2">
                {!collapsed && <p className="px-2.5 pb-1 pt-1.5 text-[11px] font-medium text-slate-400 dark:text-slate-500">{category}</p>}
                {list.map((s) => (
                  <NavLink
                    key={s.slug}
                    to={`/subjects/${s.slug}`}
                    onClick={closeMobile}
                    title={collapsed ? s.title : undefined}
                    className={({ isActive }) =>
                      `flex items-center gap-2.5 rounded-xl px-2.5 py-1.5 text-[13px] font-medium transition ${
                        isActive
                          ? 'bg-indigo-500/10 text-indigo-600 dark:bg-indigo-500/15 dark:text-indigo-300'
                          : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-white/[0.05] dark:hover:text-white'
                      } ${collapsed ? 'justify-center' : ''}`
                    }
                  >
                    <span className="h-2 w-2 shrink-0 rounded-full" style={{ background: s.color }} />
                    {!collapsed && <span className="flex-1 truncate">{s.title}</span>}
                    {!collapsed && <span className="text-[10px] tabular-nums text-slate-400">{s.questionCount}</span>}
                  </NavLink>
                ))}
              </div>
            ))}
          </div>
        </div>

        {user?.role === 'ADMIN' && (
          <NavLink
            to="/admin"
            onClick={closeMobile}
            title={collapsed ? 'Admin Console' : undefined}
            className={({ isActive }) =>
              `flex items-center gap-2.5 rounded-xl px-2.5 py-2 text-[13px] font-medium transition ${
                isActive
                  ? 'bg-amber-500/10 text-amber-600 dark:text-amber-400'
                  : 'text-slate-600 hover:bg-slate-100 dark:text-slate-400 dark:hover:bg-white/[0.05]'
              } ${collapsed ? 'justify-center' : ''}`
            }
          >
            <ShieldCheck className="h-[17px] w-[17px] shrink-0" />
            {!collapsed && <span>Admin Console</span>}
          </NavLink>
        )}
      </nav>

      {!collapsed && (
        <div className="shrink-0 border-t border-slate-200 p-3 dark:border-white/[0.06]">
          <div className="flex items-center gap-2.5 rounded-xl bg-slate-50 p-2.5 dark:bg-white/[0.03]">
            <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-indigo-500 to-violet-500 text-xs font-bold text-white">
              {user?.displayName?.slice(0, 1).toUpperCase() || 'U'}
            </div>
            <div className="min-w-0 flex-1">
              <p className="truncate text-xs font-semibold">{user?.displayName}</p>
              <p className="truncate text-[10px] text-slate-500">{user?.email}</p>
            </div>
            <button onClick={logout} className="rounded-lg p-1.5 text-slate-400 hover:bg-white hover:text-rose-500 dark:hover:bg-white/10" title="Sign out">
              <LogOut className="h-4 w-4" />
            </button>
          </div>
        </div>
      )}
    </aside>
  );

  return (
    <div className="flex min-h-screen bg-gradient-to-br from-slate-50 via-white to-indigo-50/40 dark:from-[#080c18] dark:via-[#080c18] dark:to-[#0d1227]">
      <div className="sticky top-0 hidden h-screen shrink-0 lg:block">{sidebar}</div>

      {mobileOpen && (
        <div className="fixed inset-0 z-50 flex lg:hidden">
          <div className="fixed inset-0 bg-slate-950/60 backdrop-blur-sm" onClick={closeMobile} />
          <div className="relative z-10 h-full">{sidebar}</div>
        </div>
      )}

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-16 shrink-0 items-center gap-3 border-b border-slate-200/80 bg-white/70 px-4 backdrop-blur-xl dark:border-white/[0.06] dark:bg-[#080c18]/80 sm:px-6">
          <button onClick={() => setMobileOpen(true)} className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/[0.06] lg:hidden" aria-label="Open navigation">
            <Menu className="h-5 w-5" />
          </button>

          <form onSubmit={submitSearch} className="relative hidden w-full max-w-md sm:block">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search questions, coding, design, scenarios…"
              className="input pl-9"
              aria-label="Global search"
            />
          </form>

          <div className="ml-auto flex items-center gap-2">
            <Link to="/search" className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/[0.06] sm:hidden" aria-label="Search">
              <Search className="h-5 w-5" />
            </Link>
            <Link to="/revision" className="hidden items-center gap-1.5 rounded-xl border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-600 hover:border-indigo-300 hover:text-indigo-600 dark:border-white/10 dark:text-slate-300 dark:hover:border-indigo-500/40 md:flex">
              <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-emerald-500" /> Revision queue
            </Link>
            <button
              onClick={toggle}
              className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-white/[0.06] dark:hover:text-white"
              aria-label="Toggle theme"
            >
              {theme === 'dark' ? <Sun className="h-5 w-5" /> : <Moon className="h-5 w-5" />}
            </button>
            <Link to="/profile" className="flex h-9 w-9 items-center justify-center rounded-full bg-gradient-to-br from-indigo-500 to-violet-500 text-xs font-bold text-white" aria-label="Profile">
              {user?.displayName?.slice(0, 1).toUpperCase() || 'U'}
            </Link>
          </div>
        </header>

        <main key={location.pathname} className="mx-auto w-full max-w-[1400px] flex-1 animate-fadeIn px-4 py-6 sm:px-6 lg:px-8 lg:py-8">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
