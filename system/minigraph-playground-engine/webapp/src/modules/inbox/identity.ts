/**
 * Who is at the page while the dashboard asks nobody to sign in (`inbox.auth: none`, for
 * development): a name that the person types, sent in the `X-Inbox-User` header and kept in
 * the browser. The sign-in of an installation comes with the shell's session.
 */

export const USER_HEADER = 'X-Inbox-User';

/** The dashboard's name for a call that names nobody. */
export const ANONYMOUS = 'anonymous';

/** The most characters of a name and of a search text, as the API reads them. */
export const NAME_MAX = 200;

const KEY = 'inbox.name';

/**
 * A name as a header carries it: a header takes the characters of Latin-1 and no control
 * character, so any other character is left out.
 */
export function headerName(text: string): string {
  // eslint-disable-next-line no-control-regex
  return text.replace(/[^\x20-\x7e\xa0-\xff]/g, '').trim().slice(0, NAME_MAX);
}

export function loadName(): string {
  try {
    return headerName(window.localStorage.getItem(KEY) ?? '');
  } catch {
    return '';
  }
}

export function saveName(name: string): void {
  try {
    window.localStorage.setItem(KEY, name);
  } catch {
    // a browser without storage keeps the name for the page's life
  }
}

/** The headers of a call under `none`: the name, when the person gave one. */
export function identityHeaders(name: string): Record<string, string> {
  const who = headerName(name);
  return who ? { [USER_HEADER]: who } : {};
}
