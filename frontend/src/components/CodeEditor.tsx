import { lazy, Suspense } from 'react';
import type { EditorProps } from '@monaco-editor/react';

// Monaco is ~1 MB gzipped. Keep it out of the initial app bundle and load it
// only when a coding or SQL editor is actually rendered.
const LazyMonacoEditor = lazy(async () => {
  await import('../monaco');
  return import('@monaco-editor/react');
});

export default function CodeEditor(props: EditorProps) {
  return (
    <Suspense
      fallback={
        <div className="flex h-full min-h-[220px] items-center justify-center text-xs text-slate-400">
          Loading code editor…
        </div>
      }
    >
      <LazyMonacoEditor {...props} />
    </Suspense>
  );
}
