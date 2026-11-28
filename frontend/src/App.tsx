import { useState } from 'react';
import { AuthProvider, useAuth } from './auth/AuthProvider';
import { ChatWindow } from './components/ChatWindow';
import { SignUpForm } from './components/SignUpForm';

export default function App() {
  return (
    <AuthProvider>
      <Screen />
    </AuthProvider>
  );
}

/** Chooses the screen from the session state (research A-18): check, sign-up, or chat. */
function Screen() {
  const { status, signUp } = useAuth();
  const [email, setEmail] = useState('');

  if (status === 'signedIn') {
    return <ChatWindow />;
  }

  return (
    <main className="chat-window" aria-label="Caramel AI Tech Support">
      <header className="chat-window__header">
        <h1>Caramel AI Tech Support</h1>
      </header>
      {status === 'loading' ? (
        <p className="bubble__note">Checking your session…</p>
      ) : (
        // Sign-in arrives with the auth screen (US2); until then the switch has nowhere to go.
        <SignUpForm email={email} onEmailChange={setEmail} onSubmit={signUp} onSwitch={() => {}} />
      )}
    </main>
  );
}
