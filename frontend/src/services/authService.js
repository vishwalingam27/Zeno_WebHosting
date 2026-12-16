import { api, unwrapData } from './api';

/**
 * Authentication API calls. Each method resolves with the unwrapped `data`
 * payload of the backend envelope (or `undefined` for empty responses).
 */
export const authService = {
  register: (payload) => unwrapData(api.post('/api/auth/register', payload)),

  login: (payload) => unwrapData(api.post('/api/auth/login', payload)),

  logout: () => api.post('/api/auth/logout').then(() => undefined),

  me: () => unwrapData(api.get('/api/auth/me')),

  changePassword: (payload) => api.put('/api/auth/change-password', payload).then(() => undefined),
};
