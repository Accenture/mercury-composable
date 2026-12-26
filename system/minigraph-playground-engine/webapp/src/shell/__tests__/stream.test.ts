import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Shell, StreamEvent, StreamState } from '../api';
import { makeRequest } from '../request';
import { makeEvents, parseEvents, pauseBefore, readEvents } from '../stream';

function bodyOf(...chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  return new ReadableStream({
    start(controller) {
      chunks.forEach(chunk => controller.enqueue(encoder.encode(chunk)));
      controller.close();
    },
  });
}

function streamOf(...chunks: string[]): Response {
  return new Response(bodyOf(...chunks), { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

/** A stream that stays open until the test ends it. */
function heldStream() {
  const encoder = new TextEncoder();
  let controller!: ReadableStreamDefaultController<Uint8Array>;
  const body = new ReadableStream<Uint8Array>({ start(given) { controller = given; } });
  return {
    response: new Response(body, { status: 200 }),
    send: (text: string) => controller.enqueue(encoder.encode(text)),
    end: () => controller.close(),
  };
}

describe('parseEvents', () => {
  it('reads an event with its name and its data', () => {
    expect(parseEvents('event: ready\ndata: {"seq": 4}\n\n')).toEqual({
      events: [{ event: 'ready', data: '{"seq": 4}' }],
      rest: '',
    });
  });

  it('names an event without a name message, and joins the lines of its data', () => {
    expect(parseEvents('data: one\ndata: two\n\n').events).toEqual([{ event: 'message', data: 'one\ntwo' }]);
  });

  it('keeps an event that is still arriving for the next read', () => {
    const { events, rest } = parseEvents('event: message\ndata: {"id": 1}\n\nevent: message\ndata: {"id"');
    expect(events).toEqual([{ event: 'message', data: '{"id": 1}' }]);
    expect(rest).toBe('event: message\ndata: {"id"');
  });

  it('drops a keep-alive comment and an event without data', () => {
    expect(parseEvents(': keep-alive\n\nevent: ping\n\ndata: x\n\n').events).toEqual([{ event: 'message', data: 'x' }]);
  });

  it('reads an id, and a field without a space after its colon', () => {
    expect(parseEvents('id:7\nevent:message\ndata:{"seq":7}\n\n').events)
      .toEqual([{ event: 'message', data: '{"seq":7}', id: '7' }]);
  });
});

describe('readEvents', () => {
  it('reads the events of a body whatever the chunks are', async () => {
    const events: StreamEvent[] = [];
    await readEvents(bodyOf('event: rea', 'dy\ndata: {"seq"', ': 4}\n', '\nevent: message\ndata: 1\n\n'), e => events.push(e));
    expect(events).toEqual([{ event: 'ready', data: '{"seq": 4}' }, { event: 'message', data: '1' }]);
  });

  it('reads lines that end in CR LF, also when a chunk ends between the two', async () => {
    const events: StreamEvent[] = [];
    await readEvents(bodyOf('event: ready\r', '\ndata: 1\r\n\r', '\nevent: message\rdata: 2\r\r'), e => events.push(e));
    expect(events).toEqual([{ event: 'ready', data: '1' }, { event: 'message', data: '2' }]);
  });
});

describe('pauseBefore', () => {
  it('waits a second, then twice as long each time, and never more than half a minute', () => {
    expect([0, 1, 2, 3, 4, 5, 6, 40].map(pauseBefore)).toEqual([1000, 2000, 4000, 8000, 16000, 30000, 30000, 30000]);
  });
});

describe('the stream helper', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  /** Lets the promises that are ready settle. */
  async function settle(): Promise<void> {
    await vi.advanceTimersByTimeAsync(0);
  }

  it('tells the events of a stream and its states, and asks for an event stream', async () => {
    const held = heldStream();
    const request = vi.fn<Shell['request']>(async () => held.response);
    const events: StreamEvent[] = [];
    const states: StreamState[] = [];
    const stop = makeEvents(request)('/api/inbox/events', e => events.push(e), {
      headers: () => ({ 'X-Inbox-User': 'jane.doe' }),
      onState: s => states.push(s),
    });
    await settle();
    held.send('event: ready\ndata: {"seq": 4}\n\n');
    await settle();

    expect(events).toEqual([{ event: 'ready', data: '{"seq": 4}' }]);
    expect(states).toEqual(['connecting', 'open']);
    const [path, init] = request.mock.calls[0];
    expect(path).toBe('/api/inbox/events');
    expect(init?.headers).toEqual({ Accept: 'text/event-stream', 'X-Inbox-User': 'jane.doe' });
    stop();
  });

  it('opens a stream that ended again after a pause, and reads the path for every connection', async () => {
    let cursor = 0;
    const request = vi.fn<Shell['request']>(async () => streamOf(`event: message\ndata: ${cursor + 1}\n\n`));
    const states: StreamState[] = [];
    const stop = makeEvents(request)(
      () => `/api/inbox/events?since=${cursor}`,
      event => { cursor = Number(event.data); },
      { onState: s => states.push(s) },
    );
    await settle();
    expect(request).toHaveBeenCalledTimes(1);
    expect(states).toEqual(['connecting', 'open', 'waiting']);

    await vi.advanceTimersByTimeAsync(999);
    expect(request).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(1);
    await settle();
    expect(request).toHaveBeenCalledTimes(2);
    expect(request.mock.calls.map(call => call[0])).toEqual(['/api/inbox/events?since=0', '/api/inbox/events?since=1']);
    stop();
  });

  it('waits longer each time while a stream cannot be opened, and starts over once one is', async () => {
    const answers: Array<() => Promise<Response>> = [
      async () => { throw new TypeError('Failed to fetch'); },
      async () => new Response('no', { status: 503 }),
      async () => streamOf('event: ready\ndata: 1\n\n'),
    ];
    const request = vi.fn<Shell['request']>(async () => (answers.shift() ?? (async () => heldStream().response))());
    const stop = makeEvents(request)('/events', () => {});
    await settle();
    expect(request).toHaveBeenCalledTimes(1);
    await vi.advanceTimersByTimeAsync(1000);
    expect(request).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(1999);
    expect(request).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(1);
    expect(request).toHaveBeenCalledTimes(3);
    // the third connection was open, so the next pause is a second again
    await vi.advanceTimersByTimeAsync(1000);
    expect(request).toHaveBeenCalledTimes(4);
    stop();
  });

  it('asks a stream whose events carry an id to continue after the last one', async () => {
    const request = vi.fn<Shell['request']>(async () => streamOf('id: 41\ndata: a\n\nid: 42\ndata: b\n\n'));
    const stop = makeEvents(request)('/events', () => {});
    await settle();
    await vi.advanceTimersByTimeAsync(1000);
    expect(request).toHaveBeenCalledTimes(2);
    expect((request.mock.calls[0][1]?.headers as Record<string, string>)['Last-Event-ID']).toBeUndefined();
    expect((request.mock.calls[1][1]?.headers as Record<string, string>)['Last-Event-ID']).toBe('42');
    stop();
  });

  it('stops for good when it is told to: no further event and no further connection', async () => {
    const held = heldStream();
    const request = vi.fn<Shell['request']>(async (_path, init) => {
      init?.signal?.addEventListener('abort', () => held.end());
      return held.response;
    });
    const events: StreamEvent[] = [];
    const stop = makeEvents(request)('/events', e => events.push(e));
    await settle();
    held.send('data: 1\n\n');
    await settle();
    stop();
    await vi.advanceTimersByTimeAsync(60_000);

    expect(events).toEqual([{ event: 'message', data: '1' }]);
    expect(request).toHaveBeenCalledTimes(1);
    expect(request.mock.calls[0][1]?.signal?.aborted).toBe(true);
  });

  it('connects at once when the device is online again', async () => {
    const request = vi.fn<Shell['request']>(async () => { throw new TypeError('Failed to fetch'); });
    const listeners = new Map<string, () => void>();
    vi.stubGlobal('addEventListener', (name: string, listener: () => void) => { listeners.set(name, listener); });
    vi.stubGlobal('removeEventListener', (name: string) => { listeners.delete(name); });
    try {
      const stop = makeEvents(request)('/events', () => {});
      await settle();
      expect(request).toHaveBeenCalledTimes(1);
      listeners.get('online')?.();
      await settle();
      expect(request).toHaveBeenCalledTimes(2);
      stop();
    } finally {
      vi.unstubAllGlobals();
    }
  });
});

describe('the request helper', () => {
  it('calls the page\'s fetch of that moment with the page\'s own credentials', async () => {
    const first = vi.fn(async () => new Response('1'));
    const second = vi.fn(async () => new Response('2'));
    const request = makeRequest();
    vi.stubGlobal('fetch', first);
    try {
      await request('/api/ui/config', { headers: { Accept: 'application/json' } });
      vi.stubGlobal('fetch', second);
      await request('/api/inbox/config');
    } finally {
      vi.unstubAllGlobals();
    }
    expect(first).toHaveBeenCalledWith('/api/ui/config', { credentials: 'same-origin', headers: { Accept: 'application/json' } });
    expect(second).toHaveBeenCalledWith('/api/inbox/config', { credentials: 'same-origin' });
  });
});
