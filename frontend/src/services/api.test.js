import { describe, expect, it, vi } from 'vitest';
import { apiError } from '../test/utils';
import { getApiError, unwrapData } from './api';

describe('getApiError', () => {
  it('uses the backend error envelope when present', () => {
    const result = getApiError(
      apiError(409, 'SLUG_TAKEN', 'That slug is already in use.', {
        data: { fieldErrors: { projectSlug: 'That slug is already in use.' } },
        headers: { 'retry-after': '30' },
      }),
    );
    expect(result).toEqual({
      status: 409,
      code: 'SLUG_TAKEN',
      message: 'That slug is already in use.',
      fieldErrors: { projectSlug: 'That slug is already in use.' },
      retryAfter: 30,
    });
  });

  it('falls back to a status-based message when the body is empty', () => {
    expect(getApiError({ response: { status: 500, data: '' } }).message).toMatch(/server/i);
    expect(getApiError({ response: { status: 429, data: null, headers: { 'Retry-After': '12' } } })).toMatchObject({
      status: 429,
      code: 'REQUEST_FAILED',
      retryAfter: 12,
    });
    expect(getApiError({ response: { status: 404, data: {} } }).message).toMatch(/not found/i);
  });

  it('maps timeouts and network failures', () => {
    expect(getApiError({ code: 'ECONNABORTED' })).toMatchObject({ status: 0, code: 'TIMEOUT' });
    expect(getApiError(new Error('Network Error'))).toMatchObject({
      status: 0,
      code: 'NETWORK_ERROR',
    });
    expect(getApiError(undefined).code).toBe('NETWORK_ERROR');
  });
});

describe('unwrapData', () => {
  it('resolves with the envelope data payload', async () => {
    await expect(unwrapData(Promise.resolve({ data: { success: true, data: { id: 3 } } }))).resolves.toEqual({
      id: 3,
    });
    await expect(unwrapData(Promise.resolve({ data: {} }))).resolves.toBeUndefined();
  });
});

describe('api interceptors', () => {
  it('attaches the stored token and reports unauthorized responses', async () => {
    localStorage.setItem('zeno.token', 'abc123');
    localStorage.setItem('zeno.user', '{"id":1}');
    const { api, setUnauthorizedHandler } = await import('./api');
    const handler = vi.fn();
    setUnauthorizedHandler(handler);

    let captured;
    const adapter = vi.fn(async (config) => {
      captured = config;
      if (config.url.includes('unauthorized')) {
        const error = new Error('Unauthorized');
        error.config = config;
        error.response = { status: 401, data: {} };
        throw error;
      }
      return { data: { success: true, data: { ok: true } }, status: 200, statusText: 'OK', headers: {}, config };
    });

    const response = await api.get('/api/websites', { adapter });
    expect(response.data.data.ok).toBe(true);
    expect(captured.headers.Authorization).toBe('Bearer abc123');

    await expect(api.get('/api/websites/unauthorized', { adapter })).rejects.toBeTruthy();
    expect(handler).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem('zeno.token')).toBeNull();
    expect(localStorage.getItem('zeno.user')).toBeNull();

    // Failed logins must not trigger the global unauthorized handler.
    await expect(api.post('/api/auth/login', {}, { adapter: vi.fn(async (config) => {
      const error = new Error('Unauthorized');
      error.config = config;
      error.response = { status: 401, data: {} };
      throw error;
    }) })).rejects.toBeTruthy();
    expect(handler).toHaveBeenCalledTimes(1);

    setUnauthorizedHandler(null);
  });
});
