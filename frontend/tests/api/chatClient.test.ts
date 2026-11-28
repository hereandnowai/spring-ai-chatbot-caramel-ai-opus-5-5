import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ChatApiError, SessionExpiredError, clearConversation, streamChat } from '../../src/api/chatClient';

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

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

describe('chatClient session expiry and CSRF refresh (FR-015, research A-5, A-18)', () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    document.cookie = 'XSRF-TOKEN=tok-1';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('a 401 on POST /api/chat throws SessionExpiredError, not ChatApiError, before any event', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(401, { code: 'UNAUTHENTICATED', message: 'Your session has expired. Please sign in again.' }),
    );
    const onEvent = vi.fn();

    const error = await streamChat({ conversationId: 'c-1', message: 'hi', onEvent }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(SessionExpiredError);
    expect(error).not.toBeInstanceOf(ChatApiError);
    expect(onEvent).not.toHaveBeenCalled();
  });

  it('a 401 on DELETE makes clearConversation resolve quietly', async () => {
    fetchMock.mockResolvedValue(jsonResponse(401, { code: 'UNAUTHENTICATED', message: 'expired' }));

    await expect(clearConversation('c-2')).resolves.toBeUndefined();
  });

  it('clearConversation also resolves quietly when the network fails', async () => {
    fetchMock.mockRejectedValue(new TypeError('Failed to fetch'));

    await expect(clearConversation('c-2')).resolves.toBeUndefined();
  });

  it('a 403 CSRF_INVALID on POST refreshes the token with GET /api/auth/me once and retries once', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(403, { code: 'CSRF_INVALID', message: 'bad token' }))
      .mockImplementationOnce(async () => {
        document.cookie = 'XSRF-TOKEN=tok-2';
        return jsonResponse(200, { id: 'u-1', email: 'a@example.com' });
      })
      .mockResolvedValueOnce(sseResponse('event: token\ndata: "hi"\n\nevent: done\ndata: {}\n\n'));
    const onEvent = vi.fn();

    await streamChat({ conversationId: 'c-1', message: 'hi', onEvent });

    const urls = fetchMock.mock.calls.map((call) => call[0]);
    expect(urls).toEqual(['/api/chat', '/api/auth/me', '/api/chat']);
    expect((fetchMock.mock.calls[1][1] as RequestInit).method ?? 'GET').toBe('GET');
    expect(headersOf(fetchMock.mock.calls[2]).get('X-XSRF-TOKEN')).toBe('tok-2');
    expect(onEvent).toHaveBeenCalledWith({ type: 'token', text: 'hi' });
  });

  it('a second 403 CSRF_INVALID is not retried again and throws ChatApiError', async () => {
    fetchMock
      .mockResolvedValueOnce(jsonResponse(403, { code: 'CSRF_INVALID', message: 'bad token' }))
      .mockResolvedValueOnce(jsonResponse(200, { id: 'u-1', email: 'a@example.com' }))
      .mockResolvedValueOnce(jsonResponse(403, { code: 'CSRF_INVALID', message: 'bad token' }));

    const error = await streamChat({ conversationId: 'c-1', message: 'hi', onEvent: () => {} }).catch(
      (e: unknown) => e,
    );

    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(error).toBeInstanceOf(ChatApiError);
    expect((error as ChatApiError).code).toBe('CSRF_INVALID');
  });
});

describe('chatClient conversation ownership (FR-019, chat-api-auth-changes.md)', () => {
  beforeEach(() => {
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
    document.cookie = 'XSRF-TOKEN=tok-1';
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });

  it('a 404 on POST /api/chat throws ChatApiError CONVERSATION_NOT_FOUND before any event', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(404, {
        code: 'CONVERSATION_NOT_FOUND',
        message: 'This conversation is no longer available. Please start a new chat.',
      }),
    );
    const onEvent = vi.fn();

    const error = await streamChat({ conversationId: 'c-1', message: 'hi', onEvent }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ChatApiError);
    expect((error as ChatApiError).code).toBe('CONVERSATION_NOT_FOUND');
    expect((error as ChatApiError).message).toBe(
      'This conversation is no longer available. Please start a new chat.',
    );
    expect(onEvent).not.toHaveBeenCalled();
  });

  it('a 404 on DELETE makes clearConversation resolve without throwing', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse(404, {
        code: 'CONVERSATION_NOT_FOUND',
        message: 'This conversation is no longer available. Please start a new chat.',
      }),
    );

    await expect(clearConversation('c-2')).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
