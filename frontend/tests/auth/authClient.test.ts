import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthApiError, AuthNetworkError, me, register } from '../../src/auth/authClient';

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
});
