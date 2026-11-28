import { withCsrfRetry } from '../auth/authClient';
import type { ApiError, ChatErrorCode, ChatEvent } from '../types/chat';
import { xsrfHeaders } from './csrf';
import { FALLBACK_MESSAGES } from './errorMessages';
import { SseParser } from './sseParser';

/**
 * A failure reported before the stream started, as an HTTP error with an {@link ApiError} body
 * (for example 400, 409, 429, or 503).
 */
export class ChatApiError extends Error {
  readonly code: ChatErrorCode;
  readonly retryAfterSeconds?: number;

  constructor(apiError: ApiError) {
    super(apiError.message);
    this.name = 'ChatApiError';
    this.code = apiError.code;
    this.retryAfterSeconds = apiError.retryAfterSeconds;
  }
}

/**
 * The server answered `401`: the session expired or was ended (FR-015). Raised before any event is
 * parsed, so the turn was never accepted. It is never shown as a failed reply: `useChat` puts the
 * text back in the message box and asks for a new sign-in.
 */
export class SessionExpiredError extends Error {
  constructor() {
    super('Your session has expired. Please sign in again.');
    this.name = 'SessionExpiredError';
  }
}

export interface StreamChatArgs {
  conversationId: string;
  message: string;
  signal?: AbortSignal;
  onEvent: (event: ChatEvent) => void;
}

/**
 * Sends one message and streams the reply (contracts/chat-api.openapi.yaml).
 *
 * Uses fetch rather than EventSource, because EventSource can only send GET requests
 * (research R-13). Resolves when the body ends. It does not retry: retry is a user action
 * (spec FR-017). The session cookie goes with the request, and the CSRF token is read from its
 * cookie at call time (research A-5). A stale CSRF token is refreshed and the request sent once
 * more; a `401` throws {@link SessionExpiredError}.
 */
export async function streamChat({ conversationId, message, signal, onEvent }: StreamChatArgs): Promise<void> {
  const response = await withCsrfRetry(() =>
    fetch('/api/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...xsrfHeaders(),
      },
      credentials: 'same-origin',
      body: JSON.stringify({ conversationId, message }),
      signal,
    }),
  );

  if (response.status === 401) {
    throw new SessionExpiredError();
  }
  if (!response.ok) {
    throw new ChatApiError(await readApiError(response));
  }
  if (!response.body) {
    throw new ChatApiError(fallback('PROVIDER_UNAVAILABLE'));
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  const parser = new SseParser();

  for (;;) {
    const { value, done } = await reader.read();
    if (done) {
      break;
    }
    for (const event of parser.push(decoder.decode(value, { stream: true }))) {
      onEvent(event);
    }
  }
  const tail = decoder.decode();
  if (tail) {
    for (const event of parser.push(tail)) {
      onEvent(event);
    }
  }
}

/**
 * Removes the conversation's memory on the server (New chat, FR-013). Best effort: it never
 * rejects, whether the session expired (`401`), the conversation is unknown (`404`), or the
 * network failed. The server also expires idle conversations.
 */
export async function clearConversation(conversationId: string): Promise<void> {
  try {
    await withCsrfRetry(() =>
      fetch(`/api/chat/${encodeURIComponent(conversationId)}`, {
        method: 'DELETE',
        headers: xsrfHeaders(),
        credentials: 'same-origin',
      }),
    );
  } catch {
    // Ignored on purpose: see above.
  }
}

async function readApiError(response: Response): Promise<ApiError> {
  try {
    const body = (await response.json()) as Partial<ApiError>;
    if (typeof body.code === 'string' && typeof body.message === 'string') {
      return {
        code: body.code as ChatErrorCode,
        message: body.message,
        retryAfterSeconds: body.retryAfterSeconds,
      };
    }
  } catch {
    // Not JSON: fall through to the fixed message for the status.
  }
  return fallback(response.status === 429 ? 'RATE_LIMITED' : 'INTERNAL_ERROR');
}

function fallback(code: ChatErrorCode): ApiError {
  return { code, message: FALLBACK_MESSAGES[code] };
}
