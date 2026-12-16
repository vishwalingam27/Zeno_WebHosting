import { createContext } from 'react';

/**
 * React context object for authentication state. Kept in its own module so
 * the provider component file only exports components (fast refresh friendly).
 */
export const AuthContext = createContext(null);
