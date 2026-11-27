import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearConversation, streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn(), clearConversation: vi.fn() };
});

describe('useChat thinking', () => {
  let now = 0;

  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockResolvedValue(undefined);
    now = 0;
    vi.spyOn(Date, 'now').mockImplementation(() => now);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('appends thinking chunks into thinking, never into content', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'A' });
      onEvent({ type: 'thinking', text: 'B' });
      onEvent({ type: 'token', text: 'x' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinking).toBe('AB');
    expect(reply?.content).toBe('x');
    expect(reply?.status).toBe('complete');
  });

  it('starts thinking on the first thinking event', async () => {
    let release!: () => void;
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    now = 1234;
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'Checking' });
      await gate;
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('why 429?');
    });

    await waitFor(() => {
      expect(result.current.messages[1]?.thinkingStatus).toBe('streaming');
    });
    expect(result.current.messages[1]?.thinkingStartedAt).toBe(1234);
    expect(result.current.messages[1]?.content).toBe('');
    expect(result.current.phase).toBe('streaming');

    await act(async () => {
      release();
    });
  });

  it('first token finishes thinking', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 1000;
      onEvent({ type: 'thinking', text: 'reason' });
      now = 4000;
      onEvent({ type: 'token', text: 'answer' });
      now = 5000;
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingStartedAt).toBe(1000);
    expect(reply?.thinkingEndedAt).toBe(4000);
  });

  it('late thinking appends without changing status or end time', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 1000;
      onEvent({ type: 'thinking', text: 'A' });
      now = 2000;
      onEvent({ type: 'token', text: 'x' });
      now = 3000;
      onEvent({ type: 'thinking', text: 'Z' });
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinking).toBe('AZ');
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingEndedAt).toBe(2000);
    expect(reply?.content).toBe('x');
  });
  // Failures, done, retry, and reset (research R-10, R-13; spec FR-025, FR-026).

  it('an error while thinking stops the thinking and fails the reply', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'reason' });
      onEvent({ type: 'error', code: 'TIMEOUT', message: 'The reply took too long. Please try again.' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinkingStatus).toBe('stopped');
    // Thinking is not answer content, so the reply failed rather than being interrupted.
    expect(reply?.status).toBe('failed');
    expect(reply?.error).toMatchObject({ code: 'TIMEOUT' });
  });

  it('a stream that ends without a terminal event while thinking stops the thinking', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      onEvent({ type: 'thinking', text: 'reason' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    expect(result.current.messages[1]?.thinkingStatus).toBe('stopped');
  });

  it('an error after a token keeps the finished thinking label', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 1000;
      onEvent({ type: 'thinking', text: 'reason' });
      now = 2000;
      onEvent({ type: 'token', text: 'partial' });
      now = 3000;
      onEvent({ type: 'error', code: 'PROVIDER_UNAVAILABLE', message: 'Unavailable.' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingEndedAt).toBe(2000);
    expect(reply?.status).toBe('interrupted');
  });

  it('done with only thinking is interrupted, with no error and a finished thinking label', async () => {
    vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
      now = 1000;
      onEvent({ type: 'thinking', text: 'reason' });
      now = 7000;
      onEvent({ type: 'done' });
    });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });

    const reply = result.current.messages[1];
    expect(reply?.status).toBe('interrupted');
    expect(reply?.error).toBeUndefined();
    expect(reply?.thinkingStatus).toBe('done');
    expect(reply?.thinkingEndedAt).toBe(7000);
  });

  it('retry after a failure starts with empty content and no thinking', async () => {
    let release!: () => void;
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    vi.mocked(streamChat)
      .mockImplementationOnce(async ({ onEvent }) => {
        now = 1000;
        onEvent({ type: 'thinking', text: 'old reasoning' });
        onEvent({ type: 'error', code: 'TIMEOUT', message: 'The reply took too long. Please try again.' });
      })
      .mockImplementationOnce(async ({ onEvent }) => {
        await gate;
        onEvent({ type: 'token', text: 'fresh' });
        onEvent({ type: 'done' });
      });

    const { result } = renderHook(() => useChat());
    await act(async () => {
      await result.current.send('why 429?');
    });
    const replyId = result.current.messages[1]!.id;
    expect(result.current.messages[1]?.thinkingStatus).toBe('stopped');

    act(() => {
      void result.current.retry(replyId);
    });

    // Before the retry's first event arrives, the reply holds nothing from the failed attempt.
    await waitFor(() => expect(result.current.messages[1]?.status).toBe('streaming'));
    const retrying = result.current.messages[1];
    expect(retrying?.content).toBe('');
    expect(retrying?.thinking).toBeUndefined();
    expect(retrying?.thinkingStatus).toBeUndefined();
    expect(retrying?.thinkingStartedAt).toBeUndefined();
    expect(retrying?.thinkingEndedAt).toBeUndefined();
    expect(result.current.messages).toHaveLength(2);
    expect(result.current.messages.filter((m) => m.role === 'user')).toHaveLength(1);

    await act(async () => {
      release();
    });
    await waitFor(() => expect(result.current.messages[1]?.status).toBe('complete'));
    expect(result.current.messages[1]?.content).toBe('fresh');
    expect(result.current.messages[1]?.thinking).toBeUndefined();
  });

  it('reset while thinking streams clears the transcript', async () => {
    vi.mocked(streamChat).mockImplementation(({ signal, onEvent }) => {
      onEvent({ type: 'thinking', text: 'reason' });
      return new Promise<void>((_resolve, reject) => {
        signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')));
      });
    });

    const { result } = renderHook(() => useChat());
    act(() => {
      void result.current.send('why 429?');
    });
    await waitFor(() => expect(result.current.messages[1]?.thinkingStatus).toBe('streaming'));

    act(() => {
      result.current.reset();
    });

    await waitFor(() => expect(result.current.phase).toBe('idle'));
    expect(result.current.messages).toHaveLength(0);
  });
});
