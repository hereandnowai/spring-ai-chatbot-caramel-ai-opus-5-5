import { memo } from 'react';
import type { ChatMessage } from '../types/chat';
import { ErrorBanner } from './ErrorBanner';
import { MarkdownContent } from './MarkdownContent';
import { ThinkingBubble } from './ThinkingBubble';

interface Props {
  message: ChatMessage;
  /** Present only when a retry is allowed now (no reply is in progress). */
  onRetry?: (messageId: string) => void;
}

const LABELS: Record<ChatMessage['role'], string> = {
  user: 'You',
  assistant: 'Caramel AI support',
};

// Memoized so a streaming update re-renders (and re-parses Markdown for) only the message that
// changed. Messages are patched immutably, so earlier bubbles keep their props (research R-11).
export const MessageBubble = memo(function MessageBubble({ message, onRetry }: Props) {
  const isStopped = message.status === 'failed' || message.status === 'interrupted';
  // Blank thinking (only whitespace) shows no bubble and no placeholder (FR-015).
  const hasThinking = message.role === 'assistant' && (message.thinking?.trim() ?? '') !== '';
  // While only thinking streams, the thinking bubble is the one streaming indicator
  // (spec clarification 1), so the empty answer body is not shown yet.
  const hideAnswerBody = message.status === 'streaming' && message.content === '' && hasThinking;

  return (
    <article className={`bubble bubble--${message.role}`} data-status={message.status}>
      <header className="bubble__label">{LABELS[message.role]}</header>
      {hasThinking && (
        <ThinkingBubble
          text={message.thinking!}
          status={message.thinkingStatus ?? 'streaming'}
          startedAt={message.thinkingStartedAt}
          endedAt={message.thinkingEndedAt}
        />
      )}
      {!hideAnswerBody && (message.content !== '' || message.status === 'streaming') && (
        // A div, not a p: Markdown produces block elements. Only assistant answers are Markdown;
        // user text stays plain (FR-016).
        <div className="bubble__text">
          {message.role === 'assistant' ? (
            <MarkdownContent source={message.content} />
          ) : (
            message.content
          )}
          {message.status === 'streaming' && (
            <span className="bubble__cursor" aria-hidden="true"> ▍</span>
          )}
        </div>
      )}
      {message.status === 'interrupted' && !message.error && (
        <p className="bubble__note">This reply was interrupted.</p>
      )}
      {message.error && (
        <ErrorBanner
          failure={message.error}
          onRetry={isStopped && onRetry ? () => onRetry(message.id) : undefined}
        />
      )}
      {!message.error && isStopped && onRetry && (
        <button type="button" onClick={() => onRetry(message.id)}>
          Retry
        </button>
      )}
    </article>
  );
});
