import { useEffect } from 'react';
import { clearConversation } from '../api/chatClient';
import { useAuth } from '../auth/AuthProvider';
import { useChat } from '../hooks/useChat';
import { AccountHeader } from './AccountHeader';
import { Composer } from './Composer';
import { MessageList } from './MessageList';
import { NewChatButton } from './NewChatButton';

export function ChatWindow() {
  const { conversationId, messages, phase, send, retry, reset } = useChat();
  const { registerBeforeSignOut } = useAuth();
  const idle = phase === 'idle';

  // Sign-out first sends a best-effort DELETE for the current conversation (research A-18).
  useEffect(
    () => registerBeforeSignOut(() => clearConversation(conversationId)),
    [conversationId, registerBeforeSignOut],
  );

  return (
    <section className="chat-window" aria-label="Caramel AI tech support chat">
      <header className="chat-window__header">
        <h1>Caramel AI Tech Support</h1>
        <div className="chat-window__actions" style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
          <AccountHeader />
          <NewChatButton onClick={reset} />
        </div>
      </header>
      <MessageList messages={messages} onRetry={idle ? (id) => void retry(id) : undefined} />
      <Composer disabled={!idle} onSend={send} />
    </section>
  );
}
