import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthApiError, AuthNetworkError, login, logout, me, register } from '../../src/auth/authClient';
import { AuthProvider, useAuth } from '../../src/auth/AuthProvider';

vi.mock('../../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn(), login: vi.fn(), logout: vi.fn() };
});

const wrapper = ({ children }: { children: ReactNode }) => <AuthProvider>{children}</AuthProvider>;
const ana = { id: 'id-1', email: 'ana@example.com' };

describe('AuthProvider', () => {
  beforeEach(() => {
    vi.mocked(me).mockReset();
    vi.mocked(register).mockReset();
    vi.mocked(login).mockReset();
    vi.mocked(logout).mockReset();
  });

  it('is loading until me() answers, then signedOut for a visitor', async () => {
    let answer: (user: null) => void = () => {};
    vi.mocked(me).mockReturnValue(new Promise((resolve) => (answer = resolve)));

    const { result } = renderHook(() => useAuth(), { wrapper });
    expect(result.current.status).toBe('loading');
    expect(result.current.user).toBeNull();

    await act(async () => answer(null));
    expect(result.current.status).toBe('signedOut');
    expect(me).toHaveBeenCalledTimes(1);
  });

  it('is signedIn with the user when me() returns one', async () => {
    vi.mocked(me).mockResolvedValue(ana);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedIn'));
    expect(result.current.user).toEqual(ana);
  });

  it('signUp registers, then signs in', async () => {
    vi.mocked(me).mockResolvedValue(null);
    vi.mocked(register).mockResolvedValue(ana);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedOut'));

    await act(async () => {
      await result.current.signUp('ana@example.com', 'correct-horse-battery-staple-42');
    });

    expect(register).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(result.current.status).toBe('signedIn');
    expect(result.current.user).toEqual(ana);
  });

  it('a failed signUp re-throws the AuthApiError and stays signedOut', async () => {
    vi.mocked(me).mockResolvedValue(null);
    const failure = new AuthApiError(409, { code: 'EMAIL_UNAVAILABLE', message: 'neutral' });
    vi.mocked(register).mockRejectedValue(failure);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedOut'));

    let caught: unknown;
    await act(async () => {
      caught = await result.current.signUp('ana@example.com', 'whatever-password-1').catch((e: unknown) => e);
    });

    expect(caught).toBe(failure);
    expect(result.current.status).toBe('signedOut');
    expect(result.current.user).toBeNull();
  });
  it('signIn logs in, then sets signedIn and the user', async () => {
    vi.mocked(me).mockResolvedValue(null);
    vi.mocked(login).mockResolvedValue(ana);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedOut'));

    await act(async () => {
      await result.current.signIn('ana@example.com', 'correct-horse-battery-staple-42');
    });

    expect(login).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(result.current.status).toBe('signedIn');
    expect(result.current.user).toEqual(ana);
  });

  it('a failed signIn re-throws and stays signedOut', async () => {
    vi.mocked(me).mockResolvedValue(null);
    const failure = new AuthApiError(401, { code: 'INVALID_CREDENTIALS', message: 'Email or password is incorrect' });
    vi.mocked(login).mockRejectedValue(failure);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedOut'));

    let caught: unknown;
    await act(async () => {
      caught = await result.current.signIn('ana@example.com', 'wrong-password-1').catch((e: unknown) => e);
    });

    expect(caught).toBe(failure);
    expect(result.current.status).toBe('signedOut');
    expect(result.current.user).toBeNull();
  });

  it('signOut awaits the before-sign-out callback, then logs out, then is signedOut', async () => {
    vi.mocked(me).mockResolvedValue(ana);
    vi.mocked(logout).mockResolvedValue(undefined);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedIn'));

    let finishCleanup: () => void = () => {};
    const cleanup = vi.fn(() => new Promise<void>((resolve) => (finishCleanup = resolve)));
    act(() => {
      result.current.registerBeforeSignOut(cleanup);
    });

    let done: Promise<void> = Promise.resolve();
    act(() => {
      done = result.current.signOut();
    });
    await waitFor(() => expect(cleanup).toHaveBeenCalledTimes(1));
    expect(logout).not.toHaveBeenCalled();
    expect(result.current.status).toBe('signedIn');

    await act(async () => {
      finishCleanup();
      await done;
    });

    expect(logout).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('signedOut');
    expect(result.current.user).toBeNull();
  });

  it('signOut ignores a failing before-sign-out callback and still logs out', async () => {
    vi.mocked(me).mockResolvedValue(ana);
    vi.mocked(logout).mockResolvedValue(undefined);
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedIn'));
    act(() => {
      result.current.registerBeforeSignOut(() => Promise.reject(new Error('delete failed')));
    });

    await act(async () => {
      await result.current.signOut();
    });

    expect(logout).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('signedOut');
    expect(result.current.user).toBeNull();
  });

  it('signOut is signedOut and clears the user even when logout fails', async () => {
    vi.mocked(me).mockResolvedValue(ana);
    vi.mocked(logout).mockRejectedValue(new AuthNetworkError());
    const { result } = renderHook(() => useAuth(), { wrapper });
    await waitFor(() => expect(result.current.status).toBe('signedIn'));

    await act(async () => {
      await result.current.signOut();
    });

    expect(logout).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('signedOut');
    expect(result.current.user).toBeNull();
  });

  describe('session expiry and the session check (FR-015, FR-034)', () => {
    const ben = { id: 'id-2', email: 'ben@example.com' };

    it('markSessionExpired sets sessionExpired and keeps status signedIn', async () => {
      vi.mocked(me).mockResolvedValue(ana);
      const { result } = renderHook(() => useAuth(), { wrapper });
      await waitFor(() => expect(result.current.status).toBe('signedIn'));
      expect(result.current.sessionExpired).toBe(false);

      act(() => result.current.markSessionExpired());

      expect(result.current.sessionExpired).toBe(true);
      expect(result.current.status).toBe('signedIn');
      expect(result.current.user).toEqual(ana);
    });

    it('a later signIn clears sessionExpired and replaces the user', async () => {
      vi.mocked(me).mockResolvedValue(ana);
      vi.mocked(login).mockResolvedValue(ben);
      const { result } = renderHook(() => useAuth(), { wrapper });
      await waitFor(() => expect(result.current.status).toBe('signedIn'));
      act(() => result.current.markSessionExpired());

      await act(async () => {
        await result.current.signIn('ben@example.com', 'correct-horse-battery-staple-42');
      });

      expect(result.current.sessionExpired).toBe(false);
      expect(result.current.status).toBe('signedIn');
      expect(result.current.user).toEqual(ben);
    });

    it('when me() throws AuthNetworkError, stays loading with checkError, and retryCheck asks again', async () => {
      vi.mocked(me).mockRejectedValueOnce(new AuthNetworkError());
      const { result } = renderHook(() => useAuth(), { wrapper });
      await waitFor(() => expect(result.current.checkError).toBeTruthy());
      expect(result.current.status).toBe('loading');
      expect(me).toHaveBeenCalledTimes(1);

      vi.mocked(me).mockResolvedValueOnce(ana);
      await act(async () => {
        result.current.retryCheck();
      });

      await waitFor(() => expect(result.current.status).toBe('signedIn'));
      expect(me).toHaveBeenCalledTimes(2);
      expect(result.current.checkError).toBeNull();
      expect(result.current.user).toEqual(ana);
    });
  });
});
