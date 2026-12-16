import axios from 'axios';
import { STORAGE_KEYS } from '../utils/constants';

/**
 * Shared Axios instance.
 *
 * - `baseURL` comes from `VITE_API_BASE_URL` (defaults to the local backend).
 * - The request interceptor attaches the stored JWT as a Bearer token.
 * - The response interceptor clears the session and notifies the AuthContext
 *   when an authenticated request receives 401 (expired/revoked token, changed
 *   password, deleted account).
 */
export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');

export const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 30000,
  headers: { Accept: 'application/json' },
});

let unauthorizedHandler = null;

export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = handler;
}

export function readStoredToken() {
  try {
    return localStorage.getItem(STORAGE_KEYS.token);
  } catch {
    return null;
  }
}

export function clearStoredSession() {
  try {
    localStorage.removeItem(STORAGE_KEYS.token);
    localStorage.removeItem(STORAGE_KEYS.user);
  } catch {
    // Storage unavailable (private mode); there is nothing to clear.
  }
}

api.interceptors.request.use((config) => {
  const token = readStoredToken();
  if (token) {
    config.headers = config.headers || {};
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

const PUBLIC_AUTH_PATHS = ['/api/auth/login', '/api/auth/register'];

api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error?.response?.status;
    const url = error?.config?.url || '';
    const isPublicAuthCall = PUBLIC_AUTH_PATHS.some((path) => url.includes(path));
    if (status === 401 && !isPublicAuthCall) {
      clearStoredSession();
      if (typeof unauthorizedHandler === 'function') {
        unauthorizedHandler();
      }
    }
    return Promise.reject(error);
  },
);

const STATUS_MESSAGES = {
  400: 'The request could not be processed. Please check your input and try again.',
  401: 'Your session has expired. Please sign in again.',
  403: "You don't have permission to do that.",
  404: 'The requested resource was not found.',
  405: 'That action is not supported.',
  409: 'The request conflicts with existing data.',
  413: 'The uploaded file is too large.',
  415: 'The request format is not supported.',
  429: 'Too many requests. Please wait a moment and try again.',
  500: 'Something went wrong on the server. Please try again.',
};

function parseRetryAfter(value) {
  if (value == null) return null;
  const seconds = Number.parseInt(Array.isArray(value) ? value[0] : value, 10);
  return Number.isFinite(seconds) && seconds >= 0 ? seconds : null;
}

/**
 * Converts any Axios/unknown error into a predictable object for the UI.
 */
export function getApiError(error) {
  const response = error?.response;
  if (response) {
    const data = response.data && typeof response.data === 'object' ? response.data : {};
    const status = response.status;
    return {
      status,
      code: data.code || 'REQUEST_FAILED',
      message: data.message || STATUS_MESSAGES[status] || 'The request failed. Please try again.',
      fieldErrors: data.fieldErrors && typeof data.fieldErrors === 'object' ? data.fieldErrors : null,
      retryAfter: parseRetryAfter(response.headers?.['retry-after'] ?? response.headers?.['Retry-After']),
    };
  }
  if (error?.code === 'ECONNABORTED') {
    return {
      status: 0,
      code: 'TIMEOUT',
      message: 'The request took too long. Please try again.',
      fieldErrors: null,
      retryAfter: null,
    };
  }
  return {
    status: 0,
    code: 'NETWORK_ERROR',
    message: 'Unable to reach the server. Check your connection and try again.',
    fieldErrors: null,
    retryAfter: null,
  };
}

/** Extracts the `data` payload from a successful ApiResponse envelope. */
export function unwrapData(promise) {
  return promise.then((response) => response?.data?.data);
}
