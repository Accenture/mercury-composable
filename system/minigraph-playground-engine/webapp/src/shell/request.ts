import type { Shell } from './api';

/**
 * The shell's request helper: a call to the server that serves the page, with the page's own
 * credentials. It is the one place where a session's authorization is added, which comes with
 * the sign-in; until then it adds nothing.
 *
 * `fetch` is looked up at each call, and not when the helper is made, so that the page's
 * `fetch` of that moment is the one that is called.
 */
export function makeRequest(fetchImpl?: typeof fetch): Shell['request'] {
  return (path, init) => (fetchImpl ?? fetch)(path, { credentials: 'same-origin', ...init });
}
