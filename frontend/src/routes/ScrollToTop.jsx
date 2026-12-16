import { useEffect } from 'react';
import { useLocation } from 'react-router-dom';

/**
 * Resets the scroll position on route navigation so new pages start at the
 * top of the viewport.
 */
export function ScrollToTop() {
  const { pathname } = useLocation();

  useEffect(() => {
    try {
      window.scrollTo(0, 0);
    } catch {
      // Scrolling is unavailable in some test environments.
    }
  }, [pathname]);

  return null;
}
