import { useId, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { AuthApiError } from '../auth/authClient';

interface Props {
  /** The email is owned by the parent, so it survives a switch to the sign-up form. */
  email: string;
  onEmailChange: (email: string) => void;
  onSubmit: (email: string, password: string) => Promise<void>;
  onSwitch: () => void;
}

const UNREACHABLE = "We couldn't reach the service. Check your connection and try again.";

/**
 * Sign-in (FR-007, FR-008). A failure shows one form-level message in an alert, never which of
 * the two fields was wrong, and moves focus back to the email field (FR-039). Password reset is
 * out of scope, so the reset line is plain text, not a link or a control (FR-036). The password is
 * never kept outside this component's state.
 */
export function SignInForm({ email, onEmailChange, onSubmit, onSwitch }: Props) {
  const ids = useId();
  const emailRef = useRef<HTMLInputElement>(null);
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const emailId = `${ids}-email`;
  const passwordId = `${ids}-password`;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) {
      return;
    }
    setBusy(true);
    setFormError(null);
    try {
      await onSubmit(email, password);
    } catch (error) {
      setFormError(error instanceof AuthApiError && error.message ? error.message : UNREACHABLE);
      emailRef.current?.focus();
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="auth-form" onSubmit={submit} noValidate aria-labelledby={`${ids}-title`}>
      <h2 id={`${ids}-title`} className="auth-form__title">
        Sign in
      </h2>
      <p className="auth-form__lede">Sign in to ask Caramel AI support about the API, models, errors, and billing.</p>

      <div className="auth-form__field">
        <label className="composer__label" htmlFor={emailId}>
          Email
        </label>
        <input
          ref={emailRef}
          id={emailId}
          className="composer__input"
          type="email"
          name="email"
          autoComplete="email"
          value={email}
          onChange={(e) => onEmailChange(e.target.value)}
          required
        />
      </div>

      <div className="auth-form__field">
        <label className="composer__label" htmlFor={passwordId}>
          Password
        </label>
        <input
          id={passwordId}
          className="composer__input"
          type="password"
          name="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
        <p className="bubble__note auth-form__hint">Contact support to reset your password</p>
      </div>

      {formError && (
        <div className="error-banner" role="alert">
          <p>{formError}</p>
        </div>
      )}

      <div className="composer__actions auth-form__actions">
        <button type="button" className="new-chat" onClick={onSwitch}>
          Create an account
        </button>
        <button type="submit" disabled={busy}>
          Sign in
        </button>
      </div>
    </form>
  );
}
