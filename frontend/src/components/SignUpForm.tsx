import { useId, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { AuthApiError } from '../auth/authClient';
import type { FieldError } from '../types/auth';

interface Props {
  /** The email is owned by the parent, so it survives a switch to the sign-in form. */
  email: string;
  onEmailChange: (email: string) => void;
  onSubmit: (email: string, password: string) => Promise<void>;
  onSwitch: () => void;
}

type Field = FieldError['field'];

const UNREACHABLE = "We couldn't reach the service. Check your connection and try again.";

/**
 * Sign-up (FR-001 to FR-006). Labeled fields with `autocomplete` hints (FR-035), field errors
 * linked to their field with focus moved to the first one, and form-level errors announced in an
 * alert (FR-029, FR-039). The password is never kept outside this component's state.
 */
export function SignUpForm({ email, onEmailChange, onSubmit, onSwitch }: Props) {
  const ids = useId();
  const emailRef = useRef<HTMLInputElement>(null);
  const passwordRef = useRef<HTMLInputElement>(null);
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<Field, string>>>({});
  const [formError, setFormError] = useState<string | null>(null);

  const emailId = `${ids}-email`;
  const passwordId = `${ids}-password`;
  const errorId = (field: Field) => `${ids}-${field}-error`;
  const hintId = `${ids}-password-hint`;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy) {
      return;
    }
    setBusy(true);
    setFieldErrors({});
    setFormError(null);
    try {
      await onSubmit(email, password);
    } catch (error) {
      showError(error);
    } finally {
      setBusy(false);
    }
  }

  function showError(error: unknown) {
    if (error instanceof AuthApiError && error.fieldErrors.length > 0) {
      const next: Partial<Record<Field, string>> = {};
      for (const fieldError of error.fieldErrors) {
        next[fieldError.field] ??= fieldError.message;
      }
      setFieldErrors(next);
      (next.email !== undefined ? emailRef : passwordRef).current?.focus();
      return;
    }
    setFormError(error instanceof AuthApiError && error.message ? error.message : UNREACHABLE);
  }

  function describedBy(field: Field, ...extra: string[]): string | undefined {
    const parts = [...extra, ...(fieldErrors[field] ? [errorId(field)] : [])];
    return parts.length > 0 ? parts.join(' ') : undefined;
  }

  return (
    <form className="auth-form" onSubmit={submit} noValidate aria-labelledby={`${ids}-title`}>
      <h2 id={`${ids}-title`} className="auth-form__title">
        Create your account
      </h2>
      <p className="auth-form__lede">Sign up to ask Caramel AI support about the API, models, errors, and billing.</p>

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
          aria-invalid={fieldErrors.email ? true : undefined}
          aria-describedby={describedBy('email')}
          required
        />
        {fieldErrors.email && (
          <p id={errorId('email')} className="composer__notice auth-form__error">
            {fieldErrors.email}
          </p>
        )}
      </div>

      <div className="auth-form__field">
        <label className="composer__label" htmlFor={passwordId}>
          Password
        </label>
        <input
          ref={passwordRef}
          id={passwordId}
          className="composer__input"
          type="password"
          name="password"
          autoComplete="new-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          aria-invalid={fieldErrors.password ? true : undefined}
          aria-describedby={describedBy('password', hintId)}
          required
        />
        <p id={hintId} className="bubble__note auth-form__hint">
          Use 12 to 128 characters. A short phrase is easier to remember than symbols.
        </p>
        {fieldErrors.password && (
          <p id={errorId('password')} className="composer__notice auth-form__error">
            {fieldErrors.password}
          </p>
        )}
      </div>

      {formError && (
        <div className="error-banner" role="alert">
          <p>{formError}</p>
        </div>
      )}

      <div className="composer__actions auth-form__actions">
        <button type="button" className="new-chat" onClick={onSwitch}>
          Sign in instead
        </button>
        <button type="submit" disabled={busy}>
          Create account
        </button>
      </div>
    </form>
  );
}
