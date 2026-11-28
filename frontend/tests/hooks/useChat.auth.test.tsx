import { act, renderHook } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatApiError, SessionExpiredError, streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn(), clearConversation: vi.fn(async () => undefined) };
});

function answers(text: string) {
  return async ({ onEvent }: Parameters<typeof streamChat>[0]) => {
    onEvent({ type: 'token', text });
    onEvent({ type: 'done' });
  };
}

/** FR-015, spec Edge Cases, research A-18: the draft and the transcript across session changes. */
describe('useChat with sign-in', () => {
  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    vi.mocked(streamChat).mockImplementation(answers('ok'));
  });

  it('still works with no arguments', async () => {
    const { result } = renderHook(() => useChat());

    await act(async () => {
      await result.current.send('hello');
    });

    expect(result.current.messages.map((m) => [m.role, m.content, m.status])).toEqual([
      ['user', 'hello', 'complete'],
      ['assistant', 'ok', 'complete'],
    ]);
  });

  it('send clears the draft', async () => {
    const { result } = renderHook(() => useChat());
    act(() => result.current.setDraft('why a 429?'));
    expect(result.current.draft).toBe('why a 429?');

    await act(async () => {
      await result.current.send('why a 429?');
    });

    expect(result.current.draft).toBe('');
  });

  it('on SessionExpiredError keeps earlier turns, drops the refused turn, restores the draft, and reports once', async () => {
    const onSessionExpired = vi.fn();
    const { result } = renderHook(() => useChat({ userId: 'u-1', onSessionExpired }));
    await act(async () => {
      await result.current.send('first question');
    });

    vi.mocked(streamChat).mockRejectedValueOnce(new SessionExpiredError());
    act(() => result.current.setDraft('second question'));
    await act(async () => {
      await result.current.send('second question');
    });

    expect(result.current.messages.map((m) => [m.role, m.content])).toEqual([
      ['user', 'first question'],
      ['assistant', 'ok'],
    ]);
    expect(result.current.draft).toBe('second question');
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
    expect(result.current.phase).toBe('idle');
  });

  it('a retry that gets SessionExpiredError leaves the reply failed and reports the expiry', async () => {
    const onSessionExpired = vi.fn();
    const { result } = renderHook(() => useChat({ userId: 'u-1', onSessionExpired }));
    vi.mocked(streamChat).mockRejectedValueOnce(
      new ChatApiError({ code: 'PROVIDER_UNAVAILABLE', message: 'unavailable' }),
    );
    await act(async () => {
      await result.current.send('question');
    });
    const replyId = result.current.messages[1].id;
    expect(result.current.messages[1].status).toBe('failed');

    vi.mocked(streamChat).mockRejectedValueOnce(new SessionExpiredError());
    await act(async () => {
      await result.current.retry(replyId);
    });

    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages[0].content).toBe('question');
    expect(result.current.messages[1].status).toBe('failed');
    // The expiry is never shown as the reply's error; the reply stays retryable.
    expect(result.current.messages[1].error?.code).not.toBe('UNAUTHENTICATED');
    expect(onSessionExpired).toHaveBeenCalledTimes(1);
  });

  it('a change of userId clears the transcript, starts a new conversation, and keeps the draft', async () => {
    const { result, rerender } = renderHook(({ userId }) => useChat({ userId }), {
      initialProps: { userId: 'u-1' },
    });
    await act(async () => {
      await result.current.send('my private question');
    });
    const firstConversation = result.current.conversationId;
    act(() => result.current.setDraft('unsent text'));

    rerender({ userId: 'u-2' });

    expect(result.current.messages).toEqual([]);
    expect(result.current.conversationId).not.toBe(firstConversation);
    expect(result.current.draft).toBe('unsent text');
  });

  it('the same userId again keeps the transcript and the conversation', async () => {
    const { result, rerender } = renderHook(({ userId }) => useChat({ userId }), {
      initialProps: { userId: 'u-1' },
    });
    await act(async () => {
      await result.current.send('question');
    });
    const conversation = result.current.conversationId;

    rerender({ userId: 'u-1' });

    expect(result.current.messages).toHaveLength(2);
    expect(result.current.conversationId).toBe(conversation);
  });
});
