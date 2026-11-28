import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { AuthApiError } from '../../src/auth/authClient';
import { SignUpForm } from '../../src/components/SignUpForm';

type Submit = (email: string, password: string) => Promise<void>;

function Harness({ onSubmit, onSwitch = () => {} }: { onSubmit: Submit; onSwitch?: () => void }) {
  const [email, setEmail] = useState('');
  return <SignUpForm email={email} onEmailChange={setEmail} onSubmit={onSubmit} onSwitch={onSwitch} />;
}

describe('SignUpForm (FR-029, FR-035, FR-039)', () => {
  it('has labeled email and password fields with the right autocomplete values', () => {
    render(<Harness onSubmit={vi.fn()} />);

    const email = screen.getByLabelText('Email');
    expect(email).toHaveAttribute('type', 'email');
    expect(email).toHaveAttribute('autocomplete', 'email');
    const password = screen.getByLabelText('Password');
    expect(password).toHaveAttribute('type', 'password');
    expect(password).toHaveAttribute('autocomplete', 'new-password');
    expect(screen.getByRole('button', { name: 'Create account' })).toHaveAttribute('type', 'submit');
  });

  it('submits the email and password', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn<Submit>().mockResolvedValue(undefined);
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42{Enter}');

    expect(onSubmit).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
  });

  it('disables the button while the request runs', async () => {
    const user = userEvent.setup();
    let finish: () => void = () => {};
    const onSubmit = vi.fn<Submit>().mockReturnValue(new Promise<void>((resolve) => (finish = resolve)));
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(screen.getByRole('button', { name: 'Create account' })).toBeDisabled();
    finish();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Create account' })).toBeEnabled());
  });

  it('shows a password field error next to the field, linked and focused', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn<Submit>().mockRejectedValue(
      new AuthApiError(400, {
        code: 'WEAK_PASSWORD',
        message: 'Choose a different password.',
        fieldErrors: [{ field: 'password', message: 'Use at least 12 characters.' }],
      }),
    );
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'short{Enter}');

    const password = screen.getByLabelText('Password');
    const message = await screen.findByText('Use at least 12 characters.');
    expect(password).toHaveAttribute('aria-invalid', 'true');
    expect(password.getAttribute('aria-describedby')?.split(' ')).toContain(message.id);
    expect(message.id).not.toBe('');
    expect(password).toHaveFocus();
    expect(screen.getByLabelText('Email')).not.toHaveAttribute('aria-invalid', 'true');
  });

  it('focuses the first invalid field when the email is wrong', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn<Submit>().mockRejectedValue(
      new AuthApiError(400, {
        code: 'INVALID_REQUEST',
        message: 'Check the highlighted fields and try again.',
        fieldErrors: [{ field: 'email', message: 'Enter a valid email address.' }],
      }),
    );
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42{Enter}');

    await screen.findByText('Enter a valid email address.');
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Email')).toHaveFocus();
  });

  it('announces a form-level error in an alert', async () => {
    const user = userEvent.setup();
    const neutral =
      "We couldn't create an account with this email. Try signing in instead, or contact support if you've forgotten your password.";
    const onSubmit = vi.fn<Submit>().mockRejectedValue(
      new AuthApiError(409, { code: 'EMAIL_UNAVAILABLE', message: neutral }),
    );
    render(<Harness onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42{Enter}');

    expect(await screen.findByRole('alert')).toHaveTextContent(neutral);
  });

  it('takes the email from its props', async () => {
    const user = userEvent.setup();
    const onEmailChange = vi.fn();
    render(<SignUpForm email="kept@example.com" onEmailChange={onEmailChange} onSubmit={vi.fn()} onSwitch={() => {}} />);

    expect(screen.getByLabelText('Email')).toHaveValue('kept@example.com');
    await user.type(screen.getByLabelText('Email'), 'x');
    expect(onEmailChange).toHaveBeenLastCalledWith('kept@example.comx');
  });

  it('"Sign in instead" calls onSwitch', async () => {
    const user = userEvent.setup();
    const onSwitch = vi.fn();
    render(<Harness onSubmit={vi.fn()} onSwitch={onSwitch} />);

    await user.click(screen.getByRole('button', { name: 'Sign in instead' }));

    expect(onSwitch).toHaveBeenCalledTimes(1);
  });
});
