import { Outlet } from 'react-router-dom';
import { CheckCircle2, Globe, ShieldCheck, UploadCloud } from 'lucide-react';
import { Logo } from '../components/ui/Logo';

const HIGHLIGHTS = [
  {
    icon: UploadCloud,
    title: 'Drop in a ZIP archive',
    description: 'Your site is validated, extracted and published as an immutable release.',
  },
  {
    icon: ShieldCheck,
    title: 'Security checks built in',
    description: 'Archive traversal, bombs, symlinks and executables are rejected before anything is served.',
  },
  {
    icon: Globe,
    title: 'A clean URL for every project',
    description: 'Each website is hosted at its own path with strict content and framing headers.',
  },
];

/**
 * Split-screen shell for the sign-in and registration pages.
 */
export function AuthLayout() {
  return (
    <div className="flex min-h-screen flex-col bg-zeno-bg">
      <header className="mx-auto flex h-16 w-full max-w-6xl items-center px-4 sm:px-6 lg:px-8">
        <Logo />
      </header>

      <main className="mx-auto flex w-full max-w-6xl flex-1 items-center px-4 pb-12 pt-4 sm:px-6 lg:px-8">
        <div className="grid w-full items-center gap-12 lg:grid-cols-[minmax(0,1fr)_minmax(0,26rem)] xl:gap-20">
          <section aria-label="Account" className="mx-auto w-full max-w-md lg:order-2">
            <Outlet />
          </section>

          <aside className="hidden lg:order-1 lg:block" aria-label="Platform highlights">
            <p className="text-xs font-semibold uppercase tracking-wider text-blue-600">
              Static website hosting
            </p>
            <h2 className="mt-3 max-w-lg text-3xl font-semibold tracking-tight text-zeno-ink">
              Everything you need to publish a static site, nothing you don&apos;t.
            </h2>
            <p className="mt-4 max-w-lg text-sm leading-6 text-zeno-muted">
              Project Zeno turns a ZIP archive into a live website with independent releases,
              deployment history and clear error reporting.
            </p>
            <ul className="mt-8 space-y-5">
              {HIGHLIGHTS.map((item) => (
                <li key={item.title} className="flex gap-3.5">
                  <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-zeno-border bg-zeno-surface text-blue-600 shadow-sm">
                    <item.icon aria-hidden="true" className="h-4 w-4" />
                  </span>
                  <div>
                    <p className="text-sm font-semibold text-zeno-ink">{item.title}</p>
                    <p className="mt-0.5 max-w-md text-sm leading-6 text-zeno-muted">
                      {item.description}
                    </p>
                  </div>
                </li>
              ))}
            </ul>
            <div className="mt-8 inline-flex items-center gap-2 rounded-full border border-zeno-border bg-zeno-surface px-3 py-1.5 text-xs font-medium text-slate-600">
              <CheckCircle2 aria-hidden="true" className="h-3.5 w-3.5 text-emerald-600" />
              ZIP up to 10 MB · 500 files · 50 MB extracted
            </div>
          </aside>
        </div>
      </main>
    </div>
  );
}
