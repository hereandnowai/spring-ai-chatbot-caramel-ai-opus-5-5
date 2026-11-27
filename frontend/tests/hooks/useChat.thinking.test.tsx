import { act, renderHook, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { streamChat } from '../../src/api/chatClient';
import { useChat } from '../../src/hooks/useChat';

vi.mock('../../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn() };
});

describe('useChat thinking', () => {
  let now = 0;

  beforeEach(() => {
    vi.mocked(streamChat).mockReset();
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
});
