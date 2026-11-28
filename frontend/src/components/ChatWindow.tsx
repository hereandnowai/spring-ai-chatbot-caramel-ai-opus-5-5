import { useEffect } from 'react';
import { clearConversation } from '../api/chatClient';
import { useAuth } from '../auth/AuthProvider';
import { useChat } from '../hooks/useChat';
import { AccountHeader } from './AccountHeader';
import { Composer } from './Composer';
import { MessageList } from './MessageList';
import { NewChatButton } from './NewChatButton';
import { SessionExpiredDialog } from './SessionExpiredDialog';

/**
 * The signed-in chat. When the session expires it stays mounted, so the transcript and the draft
 * are kept, and the sign-in dialog opens above it (FR-015, research A-18). The chat behind the
 * dialog is inert until the user signs in again.
 */
export function ChatWindow() {
  const { user, sessionExpired, markSessionExpired, registerBeforeSignOut } = useAuth();
  const { conversationId, messages, phase, draft, setDraft, send, retry, reset } = useChat({
    userId: user?.id,
    onSessionExpired: markSessionExpired,
  });
  const idle = phase === 'idle';

  // Sign-out first sends a best-effort DELETE for the current conversation (research A-18).
  useEffect(
    () => registerBeforeSignOut(() => clearConversation(conversationId)),
    [conversationId, registerBeforeSignOut],
  );

  return (
    <>
      <section className="chat-window" aria-label="Caramel AI tech support chat" inert={sessionExpired}>
        <header className="chat-window__header">
          <h1>Caramel AI Tech Support</h1>
          <div className="chat-window__actions" style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <AccountHeader />
            <NewChatButton onClick={reset} />
          </div>
        </header>
        <MessageList messages={messages} onRetry={idle ? (id) => void retry(id) : undefined} />
        <Composer disabled={!idle} value={draft} onChange={setDraft} onSend={(text) => void send(text)} />
      </section>
      {sessionExpired && <SessionExpiredDialog email={user?.email ?? ''} />}
    </>
  );
}
