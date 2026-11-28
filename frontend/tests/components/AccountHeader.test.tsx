import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { useAuth } from '../../src/auth/AuthProvider';
import type { AuthState } from '../../src/auth/AuthProvider';
import { AccountHeader } from '../../src/components/AccountHeader';

vi.mock('../../src/auth/AuthProvider', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/AuthProvider')>();
  return { ...actual, useAuth: vi.fn() };
});

const signOut = vi.fn<AuthState['signOut']>();

describe('AccountHeader (FR-033)', () => {
  beforeEach(() => {
    signOut.mockReset();
    signOut.mockResolvedValue(undefined);
    vi.mocked(useAuth).mockReturnValue({
      status: 'signedIn',
      user: { id: 'id-1', email: 'ana@example.com' },
      signIn: vi.fn(),
      signUp: vi.fn(),
      signOut,
      registerBeforeSignOut: vi.fn(() => () => {}),
      sessionExpired: false,
      markSessionExpired: vi.fn(),
      checkError: null,
      retryCheck: vi.fn(),
    });
  });

  it('shows the signed-in email and a "Sign out" button', () => {
    render(<AccountHeader />);

    expect(screen.getByText('ana@example.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
  });

  it('"Sign out" calls signOut', async () => {
    const user = userEvent.setup();
    render(<AccountHeader />);

    await user.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(signOut).toHaveBeenCalledTimes(1);
  });
});
