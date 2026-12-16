import { Link, Outlet } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';
import { Logo } from '../components/ui/Logo';
import { ButtonLink } from '../components/ui/Button';
import { useAuth } from '../hooks/useAuth';
import { ROUTES } from '../utils/constants';

/**
 * Public shell used by the landing page and the 404 page: a slim top bar with
 * the brand and session-aware actions plus a quiet footer.
 */
export function PublicLayout() {
  const { isAuthenticated } = useAuth();
  const year = new Date().getFullYear();

  return (
    <div className="flex min-h-screen flex-col bg-zeno-bg">
      <header className="sticky top-0 z-20 border-b border-zeno-border bg-zeno-surface/85 backdrop-blur">
        <div className="mx-auto flex h-16 w-full max-w-6xl items-center justify-between gap-4 px-4 sm:px-6 lg:px-8">
          <Logo />
          <nav aria-label="Account" className="flex items-center gap-2">
            {isAuthenticated ? (
              <ButtonLink to={ROUTES.dashboard} size="sm" iconRight={ArrowRight}>
                Open dashboard
              </ButtonLink>
            ) : (
              <>
                <Link
                  to={ROUTES.login}
                  className="inline-flex h-9 items-center rounded-lg px-3 text-sm font-medium text-slate-600 transition-colors hover:bg-slate-100 hover:text-zeno-ink focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500/40"
                >
                  Sign in
                </Link>
                <ButtonLink to={ROUTES.register} size="sm">
                  Get started
                </ButtonLink>
              </>
            )}
          </nav>
        </div>
      </header>

      <main className="flex-1">
        <Outlet />
      </main>

      <footer className="border-t border-zeno-border bg-zeno-surface">
        <div className="mx-auto flex w-full max-w-6xl flex-col gap-3 px-4 py-6 text-xs text-zeno-muted sm:flex-row sm:items-center sm:justify-between sm:px-6 lg:px-8">
          <div className="flex items-center gap-2">
            <span
              aria-hidden="true"
              className="flex h-5 w-5 items-center justify-center rounded bg-zeno-accent text-[10px] font-bold text-black"
            >
              Z
            </span>
            <span>Project Zeno · Static website hosting platform</span>
          </div>
          <p>&copy; {year} Project Zeno. All rights reserved.</p>
        </div>
      </footer>
    </div>
  );
}
