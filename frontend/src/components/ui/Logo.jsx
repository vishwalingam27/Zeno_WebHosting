import { Link } from 'react-router-dom';
import { ROUTES } from '../../utils/constants';

export function Logo({ to = ROUTES.home, className = '' }) {
  return (
    <Link
      to={to}
      aria-label="Project Zeno home"
      className={`inline-flex items-center gap-2.5 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 ${className}`}
    >
      <span
        aria-hidden="true"
        className="flex h-8 w-8 items-center justify-center rounded-lg bg-zeno-accent text-sm font-bold text-black"
      >
        Z
      </span>
      <span className="text-base font-semibold tracking-tight text-zeno-ink">Project Zeno</span>
    </Link>
  );
}
