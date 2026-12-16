import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { PageLoader } from '../components/ui/Spinner';
import { useAuth } from '../hooks/useAuth';
import { ROUTES } from '../utils/constants';

/**
 * Guards authenticated routes. While a stored token is being validated a
 * loader is shown; guests are redirected to the sign-in page and sent back to
 * the page they wanted after signing in.
 */
export function ProtectedRoute() {
  const { isAuthenticated, initializing, sessionExpired } = useAuth();
  const location = useLocation();

  if (initializing) {
    return <PageLoader label="Checking your session…" />;
  }

  if (!isAuthenticated) {
    return (
      <Navigate
        to={ROUTES.login}
        replace
        state={{
          from: location,
          reason: sessionExpired ? 'expired' : undefined,
        }}
      />
    );
  }

  return <Outlet />;
}
