import { Compass, Home } from 'lucide-react';
import { ButtonLink } from '../components/ui/Button';
import { useAuth } from '../hooks/useAuth';
import { ROUTES } from '../utils/constants';

/**
 * 404 page shown for unknown routes.
 */
export default function NotFoundPage() {
  const { isAuthenticated } = useAuth();
  return (
    <div className="mx-auto flex w-full max-w-xl flex-col items-center px-4 py-20 text-center sm:px-6 sm:py-28">
      <span className="flex h-12 w-12 items-center justify-center rounded-xl bg-blue-50 text-blue-600">
        <Compass aria-hidden="true" className="h-6 w-6" />
      </span>
      <p className="mt-6 text-sm font-semibold uppercase tracking-wider text-blue-600">Error 404</p>
      <h1 className="mt-2 text-3xl font-semibold tracking-tight text-zeno-ink">
        We couldn&apos;t find that page
      </h1>
      <p className="mt-3 text-sm leading-6 text-zeno-muted">
        The page you are looking for may have been moved, deleted, or never existed. Check the
        address or head back to familiar ground.
      </p>
      <div className="mt-8 flex flex-col gap-3 sm:flex-row">
        <ButtonLink to={ROUTES.home} icon={Home}>
          Back to home
        </ButtonLink>
        {isAuthenticated ? (
          <ButtonLink to={ROUTES.dashboard} variant="secondary">
            Open dashboard
          </ButtonLink>
        ) : (
          <ButtonLink to={ROUTES.login} variant="secondary">
            Sign in
          </ButtonLink>
        )}
      </div>
    </div>
  );
}
