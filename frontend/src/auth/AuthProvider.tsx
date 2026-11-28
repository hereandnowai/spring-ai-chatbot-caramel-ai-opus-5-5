import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import type { AuthUser } from '../types/auth';
import { me, register } from './authClient';

export type AuthStatus = 'loading' | 'signedOut' | 'signedIn';

export interface AuthState {
  status: AuthStatus;
  user: AuthUser | null;
  /** Creates an account and signs in. Re-throws the client error so the form can show it. */
  signUp: (email: string, password: string) => Promise<void>;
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

  const value = useMemo<AuthState>(() => ({ status, user, signUp }), [status, user, signUp]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const state = useContext(AuthContext);
  if (!state) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return state;
}
