/**
 * Error codes from contracts/chat-api.openapi.yaml and specs/002-user-auth/contracts/
 * chat-api-auth-changes.md. Keep in sync with the backend enums. `UNAUTHENTICATED` and
 * `CSRF_INVALID` come from the security filter chain.
 */
export type ChatErrorCode =
  | 'INVALID_REQUEST'
  | 'RATE_LIMITED'
  | 'CONVERSATION_BUSY'
  | 'PROVIDER_UNAVAILABLE'
  | 'PROVIDER_RATE_LIMITED'
  | 'TIMEOUT'
  | 'INTERNAL_ERROR'
  | 'UNAUTHENTICATED'
  | 'CSRF_INVALID'
  | 'CONVERSATION_NOT_FOUND';

/** JSON body for failures that happen before a stream starts. */
export interface ApiError {
  code: ChatErrorCode;
  message: string;
  retryAfterSeconds?: number;
}

/**
 * Events decoded from the SSE stream (contracts/sse-events.md). `thinking` carries the model's
 * reasoning; it is kept apart from the answer text carried by `token`.
 */
export type ChatEvent =
  | { type: 'thinking'; text: string }
  | { type: 'token'; text: string }
  | { type: 'done' }
  | { type: 'error'; code: ChatErrorCode; message: string };

export type MessageRole = 'user' | 'assistant';

/**
 * Assistant replies move between these states (data-model.md). `failed` and `interrupted`
 * replies can be retried.
 */
export type MessageStatus = 'complete' | 'streaming' | 'interrupted' | 'failed';

/** State of an assistant reply's thinking (data-model.md "ChatMessage"). */
export type ThinkingStatus = 'streaming' | 'done' | 'stopped';

export interface ChatFailure {
  code: ChatErrorCode;
  message: string;
  retryAfterSeconds?: number;
}

export interface ChatMessage {
  id: string;
  role: MessageRole;
  content: string;
  status: MessageStatus;
  error?: ChatFailure;
  thinking?: string;
  thinkingStatus?: ThinkingStatus;
  thinkingStartedAt?: number;
  thinkingEndedAt?: number;
}
