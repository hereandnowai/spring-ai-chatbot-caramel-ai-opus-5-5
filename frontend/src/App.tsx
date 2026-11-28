import { AuthProvider, useAuth } from './auth/AuthProvider';
import { AuthScreen } from './components/AuthScreen';
import { ChatWindow } from './components/ChatWindow';
import { SessionCheck } from './components/SessionCheck';

export default function App() {
  return (
    <AuthProvider>
      <Screen />
    </AuthProvider>
  );
}

/**
 * Chooses the screen from the session state (research A-18): check, sign-in or sign-up, or chat.
 * The chat stays mounted while the session is expired; it shows its own sign-in dialog.
 */
function Screen() {
  const { status, checkError, retryCheck } = useAuth();

  if (status === 'signedIn') {
    return <ChatWindow />;
  }

  return (
    <main className="chat-window" aria-label="Caramel AI Tech Support">
      <header className="chat-window__header">
        <h1>Caramel AI Tech Support</h1>
      </header>
      {status === 'loading' ? (
        <SessionCheck error={checkError} onRetry={retryCheck} />
      ) : (
        <AuthScreen />
      )}
    </main>
  );
}
