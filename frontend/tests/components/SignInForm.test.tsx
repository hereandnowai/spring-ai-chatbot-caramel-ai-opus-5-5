import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { AuthApiError } from '../../src/auth/authClient';
import { SignInForm } from '../../src/components/SignInForm';

type Submit = (email: string, password: string) => Promise<void>;

function Harness({
  onSubmit,
  onSwitch = () => {},
  initialEmail = '',
}: {
  onSubmit: Submit;
  onSwitch?: () => void;
  initialEmail?: string;
}) {
  const [email, setEmail] = useState(initialEmail);
  return (
    <>
      <SignInForm email={email} onEmailChange={setEmail} onSubmit={onSubmit} onSwitch={onSwitch} />
      <output data-testid="parent-email">{email}</output>
    </>
  );
}

const RESET_TEXT = 'Contact support to reset your password';

describe('SignInForm (FR-007, FR-008, FR-035, FR-036, FR-039)', () => {
  it('has labeled email and password fields with the right autocomplete values', () => {
    render(<Harness onSubmit={vi.fn()} />);

    const email = screen.getByLabelText('Email');
    expect(email).toHaveAttribute('type', 'email');
    expect(email).toHaveAttribute('autocomplete', 'email');
    const password = screen.getByLabelText('Password');
    expect(password).toHaveAttribute('type', 'password');
    expect(password).toHaveAttribute('autocomplete', 'current-password');
    expect(screen.getByRole('button', { name: 'Sign in' })).toHaveAttribute('type', 'submit');
  });

  it('submits the email and password', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn<Submit>().mockResolvedValue(undefined);
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42{Enter}');

    expect(onSubmit).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
  });

  it('the email is controlled through the email and onEmailChange props', async () => {
    const user = userEvent.setup();
    render(<Harness onSubmit={vi.fn()} initialEmail="kept@example.com" />);

    expect(screen.getByLabelText('Email')).toHaveValue('kept@example.com');
    await user.clear(screen.getByLabelText('Email'));
    await user.type(screen.getByLabelText('Email'), 'ana@example.com');

    expect(screen.getByTestId('parent-email')).toHaveTextContent('ana@example.com');
  });

  it('INVALID_CREDENTIALS shows the one generic message in an alert and focuses the email field', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn<Submit>().mockRejectedValue(
      new AuthApiError(401, { code: 'INVALID_CREDENTIALS', message: 'Email or password is incorrect' }),
    );
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'wrong-password-1');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect');
    await waitFor(() => expect(screen.getByLabelText('Email')).toHaveFocus());
  });

  it('shows the reset text as plain, unfocusable text (FR-036)', async () => {
    const user = userEvent.setup();
    render(<Harness onSubmit={vi.fn()} />);

    const text = screen.getByText(RESET_TEXT);
    expect(text.tagName).toBe('P');
    expect(text).not.toHaveAttribute('tabindex');
    expect(screen.queryByRole('link')).toBeNull();
    expect(screen.queryByRole('button', { name: /reset/i })).toBeNull();

    // Tab through every stop in the form: none of them is the reset text.
    const stops = screen.getAllByRole('textbox').length + 1 + screen.getAllByRole('button').length;
    for (let i = 0; i < stops + 1; i += 1) {
      await user.tab();
      expect(document.activeElement).not.toBe(text);
      expect(text.contains(document.activeElement)).toBe(false);
    }
  });

  it('"Create an account" calls onSwitch', async () => {
    const user = userEvent.setup();
    const onSwitch = vi.fn();
    render(<Harness onSubmit={vi.fn()} onSwitch={onSwitch} />);

    await user.click(screen.getByRole('button', { name: 'Create an account' }));

    expect(onSwitch).toHaveBeenCalledTimes(1);
  });
});
