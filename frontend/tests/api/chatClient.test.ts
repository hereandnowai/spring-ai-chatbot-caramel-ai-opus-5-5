import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatApiError, clearConversation, streamChat } from '../../src/api/chatClient';

const fetchMock = vi.fn();

function sseResponse(body: string): Response {
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

function headersOf(call: unknown[]): Headers {
  return new Headers((call[1] as RequestInit).headers);
}

describe('chatClient CSRF and credentials (research A-5)', () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    document.cookie = 'XSRF-TOKEN=tok%2B1';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('streamChat sends the current XSRF token and same-origin credentials', async () => {
    fetchMock.mockResolvedValue(sseResponse('event: done\ndata: {}\n\n'));

    await streamChat({ conversationId: 'c-1', message: 'hi', onEvent: () => {} });

    const call = fetchMock.mock.calls[0];
    expect(call[0]).toBe('/api/chat');
    expect(headersOf(call).get('X-XSRF-TOKEN')).toBe('tok+1');
    expect((call[1] as RequestInit).credentials).toBe('same-origin');
  });

  it('streamChat reads the token at call time', async () => {
    fetchMock.mockImplementation(async () => sseResponse('event: done\ndata: {}\n\n'));
    await streamChat({ conversationId: 'c-1', message: 'one', onEvent: () => {} });
    document.cookie = 'XSRF-TOKEN=rotated';
    await streamChat({ conversationId: 'c-1', message: 'two', onEvent: () => {} });

    expect(headersOf(fetchMock.mock.calls[1]).get('X-XSRF-TOKEN')).toBe('rotated');
  });

  it('clearConversation sends the XSRF token and same-origin credentials', async () => {
    fetchMock.mockResolvedValue(new Response(null, { status: 204 }));

    await clearConversation('c-2');

    const call = fetchMock.mock.calls[0];
    expect(call[0]).toBe('/api/chat/c-2');
    expect((call[1] as RequestInit).method).toBe('DELETE');
    expect(headersOf(call).get('X-XSRF-TOKEN')).toBe('tok+1');
    expect((call[1] as RequestInit).credentials).toBe('same-origin');
  });

  it('a non-OK POST still throws ChatApiError with the body code', async () => {
    fetchMock.mockResolvedValue(
      new Response(JSON.stringify({ code: 'CONVERSATION_BUSY', message: 'busy' }), {
        status: 409,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    const error = await streamChat({ conversationId: 'c-1', message: 'hi', onEvent: () => {} }).catch(
      (e: unknown) => e,
    );

    expect(error).toBeInstanceOf(ChatApiError);
    expect((error as ChatApiError).code).toBe('CONVERSATION_BUSY');
  });
});
