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

  useEffect(() => {
    let active = true;
    me().then(
      (current) => {
        if (!active) {
          return;
        }
        setUser(current);
        setStatus(current ? 'signedIn' : 'signedOut');
      },
      () => {
        // The check could not be made. Stay in `loading`; the retry path comes with the session
        // check screen (FR-034).
      },
    );
    return () => {
      active = false;
    };
  }, []);

  const signUp = useCallback(async (email: string, password: string) => {
    const created = await register(email, password);
    setUser(created);
    setStatus('signedIn');
  }, []);

  const signIn = useCallback(async (email: string, password: string) => {
    const signedIn = await login(email, password);
    setUser(signedIn);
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
    setStatus('signedOut');
  }, []);

  const value = useMemo<AuthState>(
    () => ({ status, user, signUp, signIn, signOut, registerBeforeSignOut }),
    [status, user, signUp, signIn, signOut, registerBeforeSignOut],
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
