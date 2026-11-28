const COOKIE_NAME = 'XSRF-TOKEN';
const HEADER_NAME = 'X-XSRF-TOKEN';

/**
 * The CSRF token from the `XSRF-TOKEN` cookie (research A-5). It is read at call time, never
 * cached and never put in browser storage, because the server rotates it at sign-in.
 */
export function readXsrfToken(): string | null {
  for (const part of document.cookie.split(';')) {
    const pair = part.trim();
    const eq = pair.indexOf('=');
    if (eq === -1 || pair.slice(0, eq) !== COOKIE_NAME) {
      continue;
    }
    const raw = pair.slice(eq + 1);
    if (raw === '') {
      return null;
    }
    try {
      return decodeURIComponent(raw);
    } catch {
      return raw;
    }
  }
  return null;
}

/** The header every `POST` and `DELETE` sends, or no header when there is no token yet. */
export function xsrfHeaders(): Record<string, string> {
  const token = readXsrfToken();
  return token === null ? {} : { [HEADER_NAME]: token };
}
