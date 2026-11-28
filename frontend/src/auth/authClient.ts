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
  return postCredentials('/api/auth/register', email, password);
}

/**
 * Signs a returning user in. Resolves with the user on `200`. A wrong password and an unknown
 * email both throw {@link AuthApiError} with `INVALID_CREDENTIALS`.
 */
export async function login(email: string, password: string): Promise<AuthUser> {
  return postCredentials('/api/auth/login', email, password);
}

/** Ends the session on the server. Resolves on `204`; the call is idempotent. */
export async function logout(): Promise<void> {
  const response = await postWithCsrfRetry('/api/auth/logout', () => ({
    method: 'POST',
    headers: { ...xsrfHeaders() },
  }));
  if (!response.ok) {
    throw new AuthApiError(response.status, await readError(response));
  }
}

async function postCredentials(url: string, email: string, password: string): Promise<AuthUser> {
  const response = await postWithCsrfRetry(url, () => ({
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...xsrfHeaders() },
    body: JSON.stringify({ email, password }),
  }));
  if (!response.ok) {
    throw new AuthApiError(response.status, await readError(response));
  }
  return readUser(response);
}

/**
 * Sends a `POST`. On `403 CSRF_INVALID`, it calls `GET /api/auth/me` once so the server sets a
 * fresh `XSRF-TOKEN` cookie, then retries once with the new header (research A-5). The request is
 * rebuilt for the retry, so the header is read from the cookie again. A second `403` is returned
 * as it is.
 */
async function postWithCsrfRetry(url: string, buildInit: () => RequestInit): Promise<Response> {
  return withCsrfRetry(() => send(url, buildInit()));
}

/**
 * Runs `request`. If it answers `403 CSRF_INVALID`, it refreshes the `XSRF-TOKEN` cookie with one
 * `GET /api/auth/me` and runs `request` once more, so the caller must read the header from the
 * cookie inside `request`. A second `403` is returned as it is. Shared with `chatClient.ts`.
 */
export async function withCsrfRetry(request: () => Promise<Response>): Promise<Response> {
  const response = await request();
  if (response.status !== 403 || !(await isCsrfInvalid(response))) {
    return response;
  }
  try {
    await send('/api/auth/me', { method: 'GET' });
  } catch {
    // The refresh is best effort; the retry below reports the real outcome.
  }
  return request();
}

async function isCsrfInvalid(response: Response): Promise<boolean> {
  try {
    const body = (await response.clone().json()) as Partial<AuthErrorBody>;
    return body.code === 'CSRF_INVALID';
  } catch {
    return false;
  }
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
