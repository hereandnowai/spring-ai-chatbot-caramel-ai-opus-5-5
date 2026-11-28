import { xsrfHeaders } from '../api/csrf';
import type { AuthErrorBody, AuthErrorCode, AuthUser, FieldError } from '../types/auth';

/** The auth API answered with an error body (for example 400, 409, 429, or 503). */
export class AuthApiError extends Error {
  readonly status: number;
  readonly code: AuthErrorCode;
  readonly retryAfterSeconds?: number;
  readonly fieldErrors: FieldError[];

  constructor(status: number, body: AuthErrorBody) {
    super(body.message);
    this.name = 'AuthApiError';
    this.status = status;
    this.code = body.code;
    this.retryAfterSeconds = body.retryAfterSeconds;
    this.fieldErrors = body.fieldErrors ?? [];
  }
}

/** The auth API could not be reached, or failed on the server side. Retrying may help. */
export class AuthNetworkError extends Error {
  constructor() {
    super('The service could not be reached.');
    this.name = 'AuthNetworkError';
  }
}

const FALLBACK_TEXT: Partial<Record<AuthErrorCode, string>> = {
  RATE_LIMITED: 'Too many attempts. Please wait and try again.',
  SERVICE_UNAVAILABLE: 'The service is temporarily unavailable. Please try again shortly.',
  INTERNAL_ERROR: 'Something went wrong. Please try again.',
};

/** Creates an account and signs it in. Resolves with the new user on `201`. */
export async function register(email: string, password: string): Promise<AuthUser> {
  const response = await send('/api/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...xsrfHeaders() },
    body: JSON.stringify({ email, password }),
  });
  if (!response.ok) {
    throw new AuthApiError(response.status, await readError(response));
  }
  return readUser(response);
}

/**
 * The current user, or `null` for a visitor (`401`). The first call also gives the browser its
 * `XSRF-TOKEN` cookie. Throws {@link AuthNetworkError} when the check itself cannot be made.
 */
export async function me(): Promise<AuthUser | null> {
  const response = await send('/api/auth/me', { method: 'GET' });
  if (response.status === 401) {
    return null;
  }
  if (!response.ok) {
    throw new AuthNetworkError();
  }
  return readUser(response);
}

async function send(url: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(url, { ...init, credentials: 'same-origin' });
  } catch {
    throw new AuthNetworkError();
  }
}

async function readUser(response: Response): Promise<AuthUser> {
  const body = (await response.json()) as Partial<AuthUser>;
  if (typeof body.id !== 'string' || typeof body.email !== 'string') {
    throw new AuthNetworkError();
  }
  return { id: body.id, email: body.email };
}

async function readError(response: Response): Promise<AuthErrorBody> {
  try {
    const body = (await response.json()) as Partial<AuthErrorBody>;
    if (typeof body.code === 'string' && typeof body.message === 'string') {
      return {
        code: body.code,
        message: body.message,
        retryAfterSeconds: body.retryAfterSeconds,
        fieldErrors: Array.isArray(body.fieldErrors) ? body.fieldErrors : undefined,
      };
    }
  } catch {
    // Not JSON: fall through to the fixed text for the status.
  }
  const code: AuthErrorCode =
    response.status === 429 ? 'RATE_LIMITED' : response.status === 503 ? 'SERVICE_UNAVAILABLE' : 'INTERNAL_ERROR';
  return { code, message: FALLBACK_TEXT[code] ?? '' };
}
