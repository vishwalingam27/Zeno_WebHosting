import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { PageLoader } from '../components/ui/Spinner';
import { useAuth } from '../hooks/useAuth';
import { ROUTES } from '../utils/constants';

/**
 * Guards the sign-in and registration pages: authenticated users are sent to
 * the dashboard (or to the protected page they originally requested).
 */
export function GuestRoute() {
  const { isAuthenticated, initializing } = useAuth();
  const location = useLocation();

  if (initializing) {
    return <PageLoader label="Checking your session…" />;
  }

  if (isAuthenticated) {
    const from = location.state?.from;
    const target = from?.pathname
      ? `${from.pathname}${from.search || ''}${from.hash || ''}`
      : ROUTES.dashboard;
    return <Navigate to={target} replace />;
  }

  return <Outlet />;
}
