import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthApiError } from '../../src/auth/authClient';
import { useAuth } from '../../src/auth/AuthProvider';
import type { AuthState } from '../../src/auth/AuthProvider';
import { AuthScreen } from '../../src/components/AuthScreen';

vi.mock('../../src/auth/AuthProvider', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/AuthProvider')>();
  return { ...actual, useAuth: vi.fn() };
});

const signIn = vi.fn<AuthState['signIn']>();
const signUp = vi.fn<AuthState['signUp']>();

describe('AuthScreen (FR-032, US1 scenario 6)', () => {
  beforeEach(() => {
    signIn.mockReset();
    signUp.mockReset();
    vi.mocked(useAuth).mockReturnValue({
      status: 'signedOut',
      user: null,
      signIn,
      signUp,
      signOut: vi.fn(),
      registerBeforeSignOut: vi.fn(() => () => {}),
      sessionExpired: false,
      markSessionExpired: vi.fn(),
      checkError: null,
      retryCheck: vi.fn(),
    });
  });

  it('shows the sign-in form by default, wired to signIn', async () => {
    const user = userEvent.setup();
    signIn.mockResolvedValue(undefined);
    render(<AuthScreen />);

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(signIn).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(signUp).not.toHaveBeenCalled();
  });

  it('switches to sign-up and back without a reload, keeping the email and clearing password and errors', async () => {
    const user = userEvent.setup();
    signIn.mockRejectedValue(
      new AuthApiError(401, { code: 'INVALID_CREDENTIALS', message: 'Email or password is incorrect' }),
    );
    signUp.mockRejectedValue(new AuthApiError(409, { code: 'EMAIL_UNAVAILABLE', message: 'Try signing in instead.' }));
    render(<AuthScreen />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'wrong-password-1');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect');

    await user.click(screen.getByRole('button', { name: 'Create an account' }));

    expect(screen.getByRole('heading', { name: 'Create your account' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveValue('ana@example.com');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(screen.queryByRole('alert')).toBeNull();

    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    expect(signUp).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(await screen.findByRole('alert')).toHaveTextContent('Try signing in instead.');

    await user.click(screen.getByRole('button', { name: 'Sign in instead' }));

    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveValue('ana@example.com');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(screen.queryByRole('alert')).toBeNull();
  });
});
