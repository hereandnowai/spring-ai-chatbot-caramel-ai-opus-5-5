import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthApiError, AuthNetworkError, login, logout, me, register } from '../../src/auth/authClient';

const fetchMock = vi.fn();

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('authClient (contracts/auth-api.openapi.yaml)', () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    document.cookie = 'XSRF-TOKEN=tok-1';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  describe('register', () => {
    it('posts JSON with the XSRF header and same-origin credentials, and returns the user on 201', async () => {
      fetchMock.mockResolvedValue(json(201, { id: 'id-1', email: 'ana@example.com' }));

      const user = await register('ana@example.com', 'correct-horse-battery-staple-42');

      expect(user).toEqual({ id: 'id-1', email: 'ana@example.com' });
      const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
      expect(url).toBe('/api/auth/register');
      expect(init.method).toBe('POST');
      expect(init.credentials).toBe('same-origin');
      const headers = new Headers(init.headers);
      expect(headers.get('Content-Type')).toBe('application/json');
      expect(headers.get('X-XSRF-TOKEN')).toBe('tok-1');
      expect(JSON.parse(init.body as string)).toEqual({
        email: 'ana@example.com',
        password: 'correct-horse-battery-staple-42',
      });
    });

    it('throws AuthApiError with status, code, message and field errors on 400', async () => {
      fetchMock.mockResolvedValue(
        json(400, {
          code: 'WEAK_PASSWORD',
          message: 'Choose a different password.',
          fieldErrors: [{ field: 'password', message: 'Use at least 12 characters.' }],
        }),
      );

      const error = await register('ana@example.com', 'short').catch((e: unknown) => e);

      expect(error).toBeInstanceOf(AuthApiError);
      const apiError = error as AuthApiError;
      expect(apiError.status).toBe(400);
      expect(apiError.code).toBe('WEAK_PASSWORD');
      expect(apiError.message).toBe('Choose a different password.');
      expect(apiError.fieldErrors).toEqual([{ field: 'password', message: 'Use at least 12 characters.' }]);
    });

    it('throws AuthNetworkError when fetch rejects', async () => {
      fetchMock.mockRejectedValue(new TypeError('Failed to fetch'));
      await expect(register('ana@example.com', 'correct-horse-battery-staple-42')).rejects.toBeInstanceOf(
        AuthNetworkError,
      );
    });
  });

  describe('me', () => {
    it('returns the user on 200 with same-origin credentials', async () => {
      fetchMock.mockResolvedValue(json(200, { id: 'id-1', email: 'ana@example.com' }));

      await expect(me()).resolves.toEqual({ id: 'id-1', email: 'ana@example.com' });
      const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
      expect(url).toBe('/api/auth/me');
      expect(init.credentials).toBe('same-origin');
    });

    it('returns null on 401', async () => {
      fetchMock.mockResolvedValue(json(401, { code: 'UNAUTHENTICATED', message: 'x' }));
      await expect(me()).resolves.toBeNull();
    });

    it('throws AuthNetworkError when fetch rejects', async () => {
      fetchMock.mockRejectedValue(new TypeError('Failed to fetch'));
      await expect(me()).rejects.toBeInstanceOf(AuthNetworkError);
    });

    it.each([500, 502, 503])('throws AuthNetworkError on %i', async (status) => {
      fetchMock.mockResolvedValue(json(status, { code: 'SERVICE_UNAVAILABLE', message: 'x' }));
      await expect(me()).rejects.toBeInstanceOf(AuthNetworkError);
    });
  });
  describe('login', () => {
    it('posts JSON with the XSRF header and same-origin credentials, and returns the user on 200', async () => {
      fetchMock.mockResolvedValue(json(200, { id: 'id-1', email: 'ana@example.com' }));

      const user = await login('ana@example.com', 'correct-horse-battery-staple-42');

      expect(user).toEqual({ id: 'id-1', email: 'ana@example.com' });
      const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
      expect(url).toBe('/api/auth/login');
      expect(init.method).toBe('POST');
      expect(init.credentials).toBe('same-origin');
      const headers = new Headers(init.headers);
      expect(headers.get('Content-Type')).toBe('application/json');
      expect(headers.get('X-XSRF-TOKEN')).toBe('tok-1');
      expect(JSON.parse(init.body as string)).toEqual({
        email: 'ana@example.com',
        password: 'correct-horse-battery-staple-42',
      });
    });

    it('throws AuthApiError with INVALID_CREDENTIALS on 401', async () => {
      fetchMock.mockResolvedValue(
        json(401, { code: 'INVALID_CREDENTIALS', message: 'Email or password is incorrect' }),
      );

      const error = await login('ana@example.com', 'wrong-password-1').catch((e: unknown) => e);

      expect(error).toBeInstanceOf(AuthApiError);
      expect((error as AuthApiError).status).toBe(401);
      expect((error as AuthApiError).code).toBe('INVALID_CREDENTIALS');
      expect((error as AuthApiError).message).toBe('Email or password is incorrect');
    });
  });

  describe('logout', () => {
    it('posts to /api/auth/logout with the XSRF header and resolves on 204', async () => {
      fetchMock.mockResolvedValue(new Response(null, { status: 204 }));

      await expect(logout()).resolves.toBeUndefined();

      const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
      expect(url).toBe('/api/auth/logout');
      expect(init.method).toBe('POST');
      expect(init.credentials).toBe('same-origin');
      expect(new Headers(init.headers).get('X-XSRF-TOKEN')).toBe('tok-1');
    });
  });

  describe('CSRF refresh and retry (research A-5)', () => {
    const csrfInvalid = () =>
      json(403, { code: 'CSRF_INVALID', message: 'Something went wrong with your request. Please try again.' });

    it('on 403 CSRF_INVALID, refreshes the cookie with GET /api/auth/me once and retries once', async () => {
      fetchMock
        .mockImplementationOnce(async () => csrfInvalid())
        .mockImplementationOnce(async () => {
          document.cookie = 'XSRF-TOKEN=tok-2';
          return json(401, { code: 'UNAUTHENTICATED', message: 'x' });
        })
        .mockImplementationOnce(async () => json(200, { id: 'id-1', email: 'ana@example.com' }));

      await expect(login('ana@example.com', 'correct-horse-battery-staple-42')).resolves.toEqual({
        id: 'id-1',
        email: 'ana@example.com',
      });

      expect(fetchMock).toHaveBeenCalledTimes(3);
      const urls = fetchMock.mock.calls.map((call) => call[0]);
      expect(urls).toEqual(['/api/auth/login', '/api/auth/me', '/api/auth/login']);
      const meInit = fetchMock.mock.calls[1][1] as RequestInit;
      expect(meInit.method).toBe('GET');
      const retryInit = fetchMock.mock.calls[2][1] as RequestInit;
      expect(new Headers(retryInit.headers).get('X-XSRF-TOKEN')).toBe('tok-2');
    });

    it('applies to every POST, including logout', async () => {
      fetchMock
        .mockImplementationOnce(async () => csrfInvalid())
        .mockImplementationOnce(async () => json(401, { code: 'UNAUTHENTICATED', message: 'x' }))
        .mockImplementationOnce(async () => new Response(null, { status: 204 }));

      await expect(logout()).resolves.toBeUndefined();
      expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
        '/api/auth/logout',
        '/api/auth/me',
        '/api/auth/logout',
      ]);
    });

    it('a second 403 throws AuthApiError with CSRF_INVALID and does not retry again', async () => {
      fetchMock
        .mockImplementationOnce(async () => csrfInvalid())
        .mockImplementationOnce(async () => json(401, { code: 'UNAUTHENTICATED', message: 'x' }))
        .mockImplementationOnce(async () => csrfInvalid());

      const error = await register('ana@example.com', 'correct-horse-battery-staple-42').catch((e: unknown) => e);

      expect(error).toBeInstanceOf(AuthApiError);
      expect((error as AuthApiError).status).toBe(403);
      expect((error as AuthApiError).code).toBe('CSRF_INVALID');
      expect(fetchMock).toHaveBeenCalledTimes(3);
    });
  });
});
