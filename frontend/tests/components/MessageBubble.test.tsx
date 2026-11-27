import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { MessageBubble } from '../../src/components/MessageBubble';
import type { ChatMessage } from '../../src/types/chat';

function assistant(fields: Partial<ChatMessage>): ChatMessage {
  return { id: 'a1', role: 'assistant', content: '', status: 'complete', ...fields };
}

describe('MessageBubble thinking composition', () => {
  it('renders the thinking bubble above the answer, inside the same article', () => {
    const { container } = render(
      <MessageBubble
        message={assistant({
          thinking: 'reasoning',
          thinkingStatus: 'done',
          thinkingStartedAt: 1000,
          thinkingEndedAt: 3000,
          content: 'answer',
          status: 'complete',
        })}
      />,
    );

    const article = container.querySelector('article');
    const thinking = container.querySelector('.thinking');
    const answer = container.querySelector('.bubble__text');
    expect(article).not.toBeNull();
    expect(thinking).not.toBeNull();
    expect(answer).not.toBeNull();
    expect(article!.contains(thinking)).toBe(true);
    expect(article!.contains(answer)).toBe(true);
    expect(thinking!.compareDocumentPosition(answer!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('hides the empty answer body while only thinking streams', () => {
    const { container } = render(
      <MessageBubble
        message={assistant({
          status: 'streaming',
          content: '',
          thinking: 'reasoning',
          thinkingStatus: 'streaming',
          thinkingStartedAt: 1000,
        })}
      />,
    );

    expect(container.querySelector('.thinking')).not.toBeNull();
    expect(container.querySelector('.bubble__text')).toBeNull();
  });

  it('shows the answer body once the first answer text arrives', () => {
    const { container } = render(
      <MessageBubble
        message={assistant({
          status: 'streaming',
          content: 'A',
          thinking: 'reasoning',
          thinkingStatus: 'done',
          thinkingStartedAt: 1000,
          thinkingEndedAt: 2000,
        })}
      />,
    );

    expect(container.querySelector('.bubble__text')).not.toBeNull();
  });

  it('renders no thinking bubble when there is no thinking', () => {
    const { container } = render(<MessageBubble message={assistant({ content: 'answer' })} />);

    expect(container.querySelector('.thinking')).toBeNull();
  });
});

describe('MessageBubble blank thinking', () => {
  it('shows no thinking bubble and keeps the pending indicator while only blank thinking streams', () => {
    const { container } = render(
      <MessageBubble
        message={assistant({
          status: 'streaming',
          content: '',
          thinking: '  \n ',
          thinkingStatus: 'streaming',
          thinkingStartedAt: 1000,
        })}
      />,
    );

    expect(container.querySelector('.thinking')).toBeNull();
    expect(container.querySelector('.bubble__text')).not.toBeNull();
  });

  it('shows no thinking bubble for blank thinking on a completed answer', () => {
    const { container } = render(
      <MessageBubble
        message={assistant({
          status: 'complete',
          content: 'answer',
          thinking: '  \n ',
          thinkingStatus: 'streaming',
          thinkingStartedAt: 1000,
        })}
      />,
    );

    expect(container.querySelector('.thinking')).toBeNull();
  });
});
