/** The signed-in user (contracts/auth-api.openapi.yaml, `Me`). */
export interface AuthUser {
  id: string;
  email: string;
}

/** Codes the auth endpoints return (contracts/auth-api.openapi.yaml, `AuthErrorCode`). */
export type AuthErrorCode =
  | 'UNAUTHENTICATED'
  | 'INVALID_CREDENTIALS'
  | 'EMAIL_UNAVAILABLE'
  | 'WEAK_PASSWORD'
  | 'INVALID_REQUEST'
  | 'RATE_LIMITED'
  | 'CSRF_INVALID'
  | 'SERVICE_UNAVAILABLE'
  | 'INTERNAL_ERROR';

/** One invalid form field and its fixed message. */
export interface FieldError {
  field: 'email' | 'password';
  message: string;
}

/** JSON error body of the auth endpoints. */
export interface AuthErrorBody {
  code: AuthErrorCode;
  message: string;
  retryAfterSeconds?: number;
  fieldErrors?: FieldError[];
}
