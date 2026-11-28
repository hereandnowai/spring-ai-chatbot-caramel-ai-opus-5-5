import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthApiError, me, register } from '../../src/auth/authClient';
import { AuthProvider, useAuth } from '../../src/auth/AuthProvider';

vi.mock('../../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn() };
});

const wrapper = ({ children }: { children: ReactNode }) => <AuthProvider>{children}</AuthProvider>;
const ana = { id: 'id-1', email: 'ana@example.com' };

describe('AuthProvider', () => {
  beforeEach(() => {
    vi.mocked(me).mockReset();
    vi.mocked(register).mockReset();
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
});
