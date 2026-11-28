import { afterEach, describe, expect, it } from 'vitest';
import { readXsrfToken, xsrfHeaders } from '../../src/api/csrf';

function clearCookie() {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
}

describe('csrf (research A-5)', () => {
  afterEach(clearCookie);

  it('reads and decodes the XSRF-TOKEN cookie', () => {
    document.cookie = 'XSRF-TOKEN=abc%3D';
    expect(readXsrfToken()).toBe('abc=');
    expect(xsrfHeaders()).toEqual({ 'X-XSRF-TOKEN': 'abc=' });
  });

  it('sends no header when there is no cookie', () => {
    clearCookie();
    expect(readXsrfToken()).toBeNull();
    expect(xsrfHeaders()).toEqual({});
  });

  it('reads the cookie again on every call, so a rotated token is used', () => {
    document.cookie = 'XSRF-TOKEN=first';
    expect(xsrfHeaders()).toEqual({ 'X-XSRF-TOKEN': 'first' });
    document.cookie = 'XSRF-TOKEN=second';
    expect(xsrfHeaders()).toEqual({ 'X-XSRF-TOKEN': 'second' });
  });

  it('ignores other cookies with a similar name', () => {
    document.cookie = 'NOT-XSRF-TOKEN=wrong';
    document.cookie = 'XSRF-TOKEN=right';
    expect(readXsrfToken()).toBe('right');
    document.cookie = 'NOT-XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/';
  });
});
