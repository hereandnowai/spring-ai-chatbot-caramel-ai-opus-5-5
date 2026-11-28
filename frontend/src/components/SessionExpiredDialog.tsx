import { useEffect, useId, useRef, useState } from 'react';
import type { CSSProperties, KeyboardEvent } from 'react';
import { useAuth } from '../auth/AuthProvider';
import { SignInForm } from './SignInForm';
import { SignUpForm } from './SignUpForm';

interface Props {
  /** The email of the user whose session expired, prefilled so only the password is needed. */
  email: string;
}

/** The composer's textarea (Composer.tsx). Focus goes back there when the dialog closes. */
const MESSAGE_BOX_ID = 'composer-input';

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), textarea:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"])';

// Kept inline so the dialog carries its own layout; colors come from the app's tokens.
const backdrop: CSSProperties = {
  position: 'fixed',
  inset: 0,
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  padding: '16px',
  background: 'rgb(0 0 0 / 45%)',
  zIndex: 10,
};

const panel: CSSProperties = {
  width: '100%',
  maxWidth: '420px',
  maxHeight: 'calc(100vh - 32px)',
  overflowY: 'auto',
  padding: '20px 24px',
  background: 'var(--surface)',
  color: 'var(--text)',
  border: '1px solid var(--border)',
  borderRadius: '12px',
};

/**
 * The sign-in dialog shown above the kept chat when the session expires (FR-015, research A-18).
 * The transcript and the draft stay behind it. It is modal: focus moves in on open, Tab and
 * Shift+Tab stay inside, and focus returns to the message box when it closes, which happens when
 * the parent unmounts it after a successful sign-in. It cannot be dismissed without signing in.
 *
 * A different user may sign in, or sign up, from here; `useChat` then starts a new conversation
 * but keeps the draft (spec Edge Cases).
 */
export function SessionExpiredDialog({ email: lastEmail }: Props) {
  const { signIn, signUp } = useAuth();
  const titleId = useId();
  const dialogRef = useRef<HTMLDivElement>(null);
  const [email, setEmail] = useState(lastEmail);
  const [mode, setMode] = useState<'signIn' | 'signUp'>('signIn');

  // Focus the first empty field (the password, when the email is prefilled) on open and on a mode
  // switch; give focus back to the message box on close.
  useEffect(() => {
    const dialog = dialogRef.current;
    const fields = Array.from(dialog?.querySelectorAll<HTMLInputElement>('input') ?? []);
    (fields.find((field) => field.value === '') ?? fields[0])?.focus();
  }, [mode]);

  useEffect(
    () => () => {
      document.getElementById(MESSAGE_BOX_ID)?.focus();
    },
    [],
  );

  function trapTab(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key !== 'Tab' || !dialogRef.current) {
      return;
    }
    const focusable = Array.from(dialogRef.current.querySelectorAll<HTMLElement>(FOCUSABLE));
    if (focusable.length === 0) {
      event.preventDefault();
      return;
    }
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    const active = document.activeElement;
    const inside = active instanceof HTMLElement && dialogRef.current.contains(active);
    if (event.shiftKey && (active === first || !inside)) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && (active === last || !inside)) {
      event.preventDefault();
      first.focus();
    }
  }

  return (
    <div style={backdrop}>
      <div
        ref={dialogRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        style={panel}
        onKeyDown={trapTab}
      >
        <h2 id={titleId} style={{ margin: '0 0 4px', fontSize: '1.25rem' }}>
          Your session has expired
        </h2>
        <p className="bubble__note" style={{ margin: '0 0 12px' }}>
          Sign in again to keep chatting. Your conversation and unsent message are still here.
        </p>
        {mode === 'signIn' ? (
          <SignInForm
            key="signIn"
            email={email}
            onEmailChange={setEmail}
            onSubmit={signIn}
            onSwitch={() => setMode('signUp')}
          />
        ) : (
          <SignUpForm
            key="signUp"
            email={email}
            onEmailChange={setEmail}
            onSubmit={signUp}
            onSwitch={() => setMode('signIn')}
          />
        )}
      </div>
    </div>
  );
}
