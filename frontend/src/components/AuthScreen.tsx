import { useState } from 'react';
import { useAuth } from '../auth/AuthProvider';
import { SignInForm } from './SignInForm';
import { SignUpForm } from './SignUpForm';

type Mode = 'signIn' | 'signUp';

/**
 * The visitor's screen (FR-032): sign-in by default, with a switch to sign-up and back, without a
 * reload. The typed email is shared by both forms. Each switch remounts the form (`key={mode}`),
 * so the password and any error shown are cleared.
 */
export function AuthScreen() {
  const { signIn, signUp } = useAuth();
  const [mode, setMode] = useState<Mode>('signIn');
  const [email, setEmail] = useState('');

  return mode === 'signIn' ? (
    <SignInForm
      key={mode}
      email={email}
      onEmailChange={setEmail}
      onSubmit={signIn}
      onSwitch={() => setMode('signUp')}
    />
  ) : (
    <SignUpForm
      key={mode}
      email={email}
      onEmailChange={setEmail}
      onSubmit={signUp}
      onSwitch={() => setMode('signIn')}
    />
  );
}
