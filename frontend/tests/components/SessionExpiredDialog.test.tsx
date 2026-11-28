import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { AuthState } from '../../src/auth/AuthProvider';
import { useAuth } from '../../src/auth/AuthProvider';
import { SessionExpiredDialog } from '../../src/components/SessionExpiredDialog';

vi.mock('../../src/auth/AuthProvider', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/auth/AuthProvider')>();
  return { ...actual, useAuth: vi.fn() };
});

const signIn = vi.fn<AuthState['signIn']>();

/** The chat's message box behind the dialog, with the id the real composer uses. */
function Harness({ initiallyOpen = true }: { initiallyOpen?: boolean }) {
  const [open, setOpen] = useState(initiallyOpen);
  return (
    <>
      <textarea id="composer-input" aria-label="Message" defaultValue="kept draft" />
      <button type="button" onClick={() => setOpen(false)}>
        close for test
      </button>
      {open && <SessionExpiredDialog email="ana@example.com" />}
    </>
  );
}

/** FR-015, research A-18: the sign-in dialog above the kept chat after a session expires. */
describe('SessionExpiredDialog', () => {
  beforeEach(() => {
    signIn.mockReset();
    vi.mocked(useAuth).mockReturnValue({
      status: 'signedIn',
      user: { id: 'id-1', email: 'ana@example.com' },
      sessionExpired: true,
      markSessionExpired: vi.fn(),
      checkError: null,
      retryCheck: vi.fn(),
      signIn,
      signUp: vi.fn(),
      signOut: vi.fn(),
      registerBeforeSignOut: vi.fn(() => () => {}),
    });
  });

  it('is a modal dialog titled "Your session has expired" with the email prefilled', () => {
    render(<Harness />);

    const dialog = screen.getByRole('dialog', { name: 'Your session has expired' });
    expect(dialog).toHaveAttribute('aria-modal', 'true');
    expect(screen.getByRole('heading', { name: 'Your session has expired' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveValue('ana@example.com');
    expect(screen.getByLabelText('Password')).toHaveValue('');
  });

  it('signs in through useAuth().signIn', async () => {
    signIn.mockResolvedValue(undefined);
    const user = userEvent.setup();
    render(<Harness />);

    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(signIn).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
  });

  it('moves focus into the dialog on open', () => {
    render(<Harness />);

    expect(screen.getByRole('dialog')).toContainElement(document.activeElement as HTMLElement);
  });

  it('keeps Tab and Shift+Tab inside the dialog', async () => {
    const user = userEvent.setup();
    render(<Harness />);
    const dialog = screen.getByRole('dialog');

    for (let i = 0; i < 8; i++) {
      await user.tab();
      expect(dialog).toContainElement(document.activeElement as HTMLElement);
    }
    for (let i = 0; i < 8; i++) {
      await user.tab({ shift: true });
      expect(dialog).toContainElement(document.activeElement as HTMLElement);
    }
  });

  it('returns focus to the message box when it closes', async () => {
    render(<Harness />);

    act(() => {
      screen.getByRole('button', { name: 'close for test' }).click();
    });

    expect(screen.queryByRole('dialog')).toBeNull();
    await waitFor(() => expect(document.activeElement).toBe(screen.getByLabelText('Message')));
  });
});
