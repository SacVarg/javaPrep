import {
  Award, BarChart3, BookOpen, Bookmark, Bot, Boxes, Brain, Briefcase, Code2, Compass,
  Database, FileQuestion, FolderKanban, Gauge, Home, Layers, Library, ListChecks, Map,
  MessageSquare, Network, NotebookPen, Play, Search, Settings, Shield, Sparkles, Target, Terminal, User, Workflow, Zap,
} from 'lucide-react';
import type { LucideIcon } from 'lucide-react';

export const SUBJECT_ICONS: Record<string, LucideIcon> = {
  coffee: Boxes,
  cpu: Brain,
  gauge: Gauge,
  'git-merge': Network,
  shapes: Layers,
  leaf: Sparkles,
  rocket: Award,
  shield: Shield,
  database: Database,
  table: Database,
  network: Network,
  radio: Zap,
  zap: Zap,
  cloud: Compass,
  box: Boxes,
  workflow: Workflow,
  sparkles: Sparkles,
  bot: Bot,
  layers: Layers,
  siren: Shield,
};

export const NAV_GROUPS: { label: string; items: { to: string; label: string; icon: LucideIcon }[] }[] = [
  {
    label: 'Overview',
    items: [
      { to: '/dashboard', label: 'Dashboard', icon: Home },
      { to: '/analytics', label: 'Analytics', icon: BarChart3 },
    ],
  },
  {
    label: 'Practice',
    items: [
      { to: '/questions', label: 'Question Bank', icon: FileQuestion },
      { to: '/coding', label: 'Coding Practice', icon: Code2 },
      { to: '/playground', label: 'Coding Playground', icon: Play },
      { to: '/sql', label: 'SQL Exercises', icon: Terminal },
      { to: '/system-design', label: 'System Design', icon: Layers },
      { to: '/scenarios', label: 'Production Scenarios', icon: Briefcase },
      { to: '/mock-interviews', label: 'Mock Interviews', icon: MessageSquare },
    ],
  },
  {
    label: 'Study Plan',
    items: [
      { to: '/revision', label: 'Revision Queue', icon: ListChecks },
      { to: '/roadmaps', label: 'Study Roadmaps', icon: Map },
      { to: '/resources', label: 'Learning Resources', icon: Library },
      { to: '/bookmarks', label: 'Bookmarks', icon: Bookmark },
      { to: '/notes', label: 'Notes', icon: NotebookPen },
    ],
  },
  {
    label: 'Workspace',
    items: [
      { to: '/search', label: 'Search', icon: Search },
      { to: '/assistant', label: 'AI Assistant', icon: Bot },
      { to: '/profile', label: 'Profile & Goals', icon: Target },
      { to: '/settings', label: 'Settings', icon: Settings },
    ],
  },
];

export const SUBJECT_NAV_ICON = BookOpen;
export const ADMIN_ICON = FolderKanban;
export const USER_ICON = User;
