import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import type { AuthUser } from '../types/auth';
import { login, logout, me, register } from './authClient';

export type AuthStatus = 'loading' | 'signedOut' | 'signedIn';

/** Work to finish before sign-out, such as the chat's best-effort `DELETE` (research A-18). */
export type BeforeSignOut = () => Promise<unknown> | void;

export interface AuthState {
  status: AuthStatus;
  user: AuthUser | null;
  /**
   * The server answered `401` while signed in. `status` stays `signedIn`, so the chat stays mounted
   * under the sign-in dialog (FR-015, research A-18). A sign-in or sign-up clears it.
   */
  sessionExpired: boolean;
  /** Marks the session as expired. Called by the chat on a `401`. */
  markSessionExpired: () => void;
  /**
   * Set when the session check on load could not be made (FR-034). `status` stays `loading`, so no
   * sign-in form and no chat are shown until `retryCheck` succeeds.
   */
  checkError: string | null;
  /** Runs the session check again after `checkError`. */
  retryCheck: () => void;
  /** Creates an account and signs in. Re-throws the client error so the form can show it. */
  signUp: (email: string, password: string) => Promise<void>;
  /** Signs in. Re-throws the client error so the form can show it. */
  signIn: (email: string, password: string) => Promise<void>;
  /**
   * Runs the registered before-sign-out callback (its errors are ignored), ends the session on the
   * server, and is `signedOut` afterwards even when the server call fails.
   */
  signOut: () => Promise<void>;
  /** Registers the callback `signOut` awaits first. Returns a function that unregisters it. */
  registerBeforeSignOut: (fn: BeforeSignOut) => () => void;
}

const AuthContext = createContext<AuthState | null>(null);

/**
 * Holds who is signed in (data-model.md, Frontend state). It asks the server once on mount, so a
 * reload restores the session from the cookie. The user lives only in React state, never in
 * browser storage (Constitution VI).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [user, setUser] = useState<AuthUser | null>(null);
  const [sessionExpired, setSessionExpired] = useState(false);
  const [checkError, setCheckError] = useState<string | null>(null);
  // Each change runs the session check once more (FR-034 "Try again").
  const [checkAttempt, setCheckAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    me().then(
      (current) => {
        if (!active) {
          return;
        }
        setCheckError(null);
        setUser(current);
        setStatus(current ? 'signedIn' : 'signedOut');
      },
      () => {
        // The check could not be made. Stay in `loading` and offer a retry (FR-034).
        if (active) {
          setCheckError('We could not check your session. Check your connection and try again.');
        }
      },
    );
    return () => {
      active = false;
    };
  }, [checkAttempt]);

  const retryCheck = useCallback(() => {
    setCheckError(null);
    setCheckAttempt((n) => n + 1);
  }, []);

  const markSessionExpired = useCallback(() => setSessionExpired(true), []);

  const signUp = useCallback(async (email: string, password: string) => {
    const created = await register(email, password);
    setUser(created);
    setSessionExpired(false);
    setStatus('signedIn');
  }, []);

  const signIn = useCallback(async (email: string, password: string) => {
    const signedIn = await login(email, password);
    setUser(signedIn);
    setSessionExpired(false);
    setStatus('signedIn');
  }, []);

  const beforeSignOut = useRef<BeforeSignOut | null>(null);

  const registerBeforeSignOut = useCallback((fn: BeforeSignOut) => {
    beforeSignOut.current = fn;
    return () => {
      if (beforeSignOut.current === fn) {
        beforeSignOut.current = null;
      }
    };
  }, []);

  const signOut = useCallback(async () => {
    try {
      await beforeSignOut.current?.();
    } catch {
      // Best effort: sign-out must not depend on the chat clean-up.
    }
    try {
      await logout();
    } catch {
      // The user asked to leave; the screen signs out even if the server could not be told.
    }
    setUser(null);
    setSessionExpired(false);
    setStatus('signedOut');
  }, []);

  const value = useMemo<AuthState>(
    () => ({
      status,
      user,
      sessionExpired,
      markSessionExpired,
      checkError,
      retryCheck,
      signUp,
      signIn,
      signOut,
      registerBeforeSignOut,
    }),
    [status, user, sessionExpired, markSessionExpired, checkError, retryCheck, signUp, signIn, signOut, registerBeforeSignOut],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const state = useContext(AuthContext);
  if (!state) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return state;
}
