import { createContext } from 'react';

/**
 * React context object for toast notifications. Kept in its own module so the
 * provider component file only exports components (fast refresh friendly).
 */
export const ToastContext = createContext(null);
