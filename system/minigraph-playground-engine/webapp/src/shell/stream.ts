import type { Shell, StreamEvent, StreamOptions } from './api';

/**
 * Server-sent events read with `fetch`. An `EventSource` cannot send a header, and a stream
 * behind a sign-in needs one; it also reconnects by itself without the caller's cursor.
 */

/** The complete events at the start of the text, and the text that is left: an event still arriving. */
export function parseEvents(text: string): { events: StreamEvent[]; rest: string } {
  const events: StreamEvent[] = [];
  let rest = text;
  for (;;) {
    const end = rest.indexOf('\n\n');
    if (end < 0) {
      break;
    }
    const block = rest.slice(0, end);
    rest = rest.slice(end + 2);
    let name = '';
    let id: string | undefined;
    const data: string[] = [];
    for (const line of block.split('\n')) {
      if (line === '' || line.startsWith(':')) {
        continue; // a comment line is the host's keep-alive
      }
      const colon = line.indexOf(':');
      const field = colon < 0 ? line : line.slice(0, colon);
      const value = colon < 0 ? '' : line.slice(colon + 1).replace(/^ /, '');
      if (field === 'event') {
        name = value;
      } else if (field === 'data') {
        data.push(value);
      } else if (field === 'id') {
        id = value;
      }
    }
    // an event without data is not told, as a browser's own reader does not tell it
    if (data.length > 0) {
      events.push({ event: name || 'message', data: data.join('\n'), ...(id === undefined ? {} : { id }) });
    }
  }
  return { events, rest };
}

/** Reads a response's body as events until it ends. A line may end in CR LF, LF or CR. */
export async function readEvents(
  body: ReadableStream<Uint8Array>,
  onEvent: (event: StreamEvent) => void,
): Promise<void> {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = '';
  let heldBack = '';
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) {
        break;
      }
      let chunk = heldBack + decoder.decode(value, { stream: true });
      // a CR at the end of a chunk may be the first half of a CR LF
      heldBack = chunk.endsWith('\r') ? '\r' : '';
      chunk = chunk.slice(0, chunk.length - heldBack.length);
      buffer += chunk.replace(/\r\n?/g, '\n');
      const { events, rest } = parseEvents(buffer);
      buffer = rest;
      events.forEach(onEvent);
    }
    if (heldBack) {
      // the body ended on a CR: it was a line's end
      parseEvents(`${buffer}\n`).events.forEach(onEvent);
    }
  } finally {
    reader.cancel().catch(() => {});
  }
}

/** How long a stream waits before it connects again: a second, then twice as long each time, up to half a minute. */
export function pauseBefore(attempt: number): number {
  return Math.min(30_000, 1_000 * 2 ** Math.min(attempt, 5));
}

/** Waits, and ends the wait early when the page is told to stop or the device is online again. */
function pause(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise(resolve => {
    const done = () => {
      clearTimeout(timer);
      signal.removeEventListener('abort', done);
      globalThis.removeEventListener?.('online', done);
      resolve();
    };
    const timer = setTimeout(done, ms);
    signal.addEventListener('abort', done, { once: true });
    globalThis.addEventListener?.('online', done, { once: true });
  });
}

/** The shell's stream helper, over the shell's request helper. */
export function makeEvents(request: Shell['request']): Shell['events'] {
  return (path, onEvent, options: StreamOptions = {}) => {
    const controller = new AbortController();
    const { signal } = controller;
    let lastId: string | undefined;

    const follow = async () => {
      let attempt = 0;
      while (!signal.aborted) {
        options.onState?.('connecting');
        try {
          const headers: Record<string, string> = { Accept: 'text/event-stream', ...options.headers?.() };
          if (lastId !== undefined) {
            headers['Last-Event-ID'] = lastId;
          }
          const response = await request(typeof path === 'function' ? path() : path, {
            headers, signal, cache: 'no-store',
          });
          if (response.ok && response.body) {
            attempt = 0;
            options.onState?.('open');
            await readEvents(response.body, event => {
              if (signal.aborted) {
                return;
              }
              if (event.id !== undefined) {
                lastId = event.id;
              }
              onEvent(event);
            });
          } else {
            response.body?.cancel().catch(() => {});
          }
        } catch {
          // no network, a connection that broke, or the page is leaving
        }
        if (signal.aborted) {
          break;
        }
        options.onState?.('waiting');
        await pause(pauseBefore(attempt), signal);
        attempt += 1;
      }
    };
    void follow();

    return () => controller.abort();
  };
}
