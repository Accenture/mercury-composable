import {
  createContext, useContext, useEffect, useMemo, useReducer, useRef, useState, type ReactNode,
} from 'react';
import type { Shell, StreamState } from '../../shell/api';
import { INBOX_API, InboxError, makeClient, readComment, readRow, type InboxClient } from './client';
import { headerName, identityHeaders, loadName, saveName } from './identity';
import { mergeComments, mergeRows, type ListWindow } from './model';
import { loadSeen, markAllRead, markRead, saveSeen, type Seen } from './unread';
import type { InboxComment, InboxConfig, Row } from './types';

/** What the page holds of the inbox. */
export interface InboxState {
  rows: ReadonlyMap<string, Row>;
  /** the comments, by their question, oldest first */
  comments: ReadonlyMap<string, readonly InboxComment[]>;
  /** how far each list has been read, by the list's key */
  windows: Readonly<Record<string, ListWindow>>;
}

export type InboxAction =
  | { type: 'rows'; rows: readonly Row[] }
  | { type: 'comments'; comments: readonly InboxComment[] }
  | { type: 'window'; key: string; window: ListWindow };

export const EMPTY_STATE: InboxState = { rows: new Map(), comments: new Map(), windows: {} };

export function reduce(state: InboxState, action: InboxAction): InboxState {
  switch (action.type) {
    case 'rows': {
      const rows = mergeRows(state.rows, action.rows);
      return rows === state.rows ? state : { ...state, rows };
    }
    case 'comments': {
      const comments = mergeComments(state.comments, action.comments);
      return comments === state.comments ? state : { ...state, comments };
    }
    case 'window':
      return { ...state, windows: { ...state.windows, [action.key]: action.window } };
  }
}

/** Where the page stands with the dashboard. */
export type InboxPhase =
  | { kind: 'loading' }
  | { kind: 'failed'; message: string }
  | { kind: 'ready'; config: InboxConfig };

/** What every view of the module works with. */
export interface Inbox extends InboxState {
  shell: Shell;
  phase: InboxPhase;
  /** asks the dashboard for its configuration once more */
  retry: () => void;
  client: InboxClient;
  /** the name the person typed, while the dashboard asks nobody to sign in */
  name: string;
  setName: (name: string) => void;
  /** whom the dashboard takes the person for; empty while they gave no name */
  me: string;
  takeRows: (rows: readonly Row[]) => void;
  takeComments: (comments: readonly InboxComment[]) => void;
  setWindow: (key: string, window: ListWindow) => void;
  /** the stream of changes: `idle` before it is opened */
  stream: StreamState | 'idle';
  /** true once the stream has said where it starts: a list read from then on misses no change */
  ready: boolean;
  seen: Seen | null;
  /** marks messages as read on this device */
  read: (ids: readonly string[]) => void;
  /** marks everything that the page has been told as read */
  readAll: () => void;
}

const InboxContext = createContext<Inbox | null>(null);

export function useInbox(): Inbox {
  const inbox = useContext(InboxContext);
  if (inbox === null) {
    throw new Error('useInbox is used outside the Inbox module');
  }
  return inbox;
}

/** What the handlers of a stream read and write between renders. */
interface Held {
  /** the name sent with a call */
  name: string;
  /** the highest change sequence that the stream has told; null before its first `ready` */
  cursor: number | null;
  seen: Seen | null;
  /** true once the page holds what changed since the device's baseline */
  caughtUp: boolean;
}

function parse(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

/**
 * The module's state and its one stream. The order is the API's own (*Building a page on it*):
 * the configuration, then the stream, and a list only once the stream has said `ready` - so a
 * change between the list and the stream is told and never missed. After a break the stream
 * comes back with the cursor, and the dashboard first tells what changed meanwhile.
 *
 * A device that was here before also reads the replay from its baseline, once: a view reads the
 * list it shows and no more, so without the replay what is unread would depend on the view that
 * a reload opens.
 */
export function InboxProvider({ shell, children }: { shell: Shell; children: ReactNode }) {
  const held = useRef<Held | null>(null);
  if (held.current === null) {
    held.current = { name: loadName(), cursor: null, seen: loadSeen(), caughtUp: false };
  }

  const [state, dispatch] = useReducer(reduce, EMPTY_STATE);
  const [phase, setPhase] = useState<InboxPhase>({ kind: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [name, setNameState] = useState(loadName);
  const [stream, setStream] = useState<StreamState | 'idle'>('idle');
  const [ready, setReady] = useState(false);
  const [seen, setSeen] = useState<Seen | null>(loadSeen);

  const client = useMemo(
    () => makeClient(shell.request, () => identityHeaders(held.current?.name ?? '')),
    [shell.request],
  );

  useEffect(() => {
    let left = false;
    client.config().then(
      config => {
        if (!left) {
          setPhase({ kind: 'ready', config });
        }
      },
      (error: unknown) => {
        if (!left) {
          setPhase({ kind: 'failed', message: error instanceof InboxError ? error.message : 'the inbox could not be reached' });
        }
      },
    );
    return () => { left = true; };
  }, [client, attempt]);

  // the stream is opened once the dashboard is known to ask nobody to sign in
  const follows = phase.kind === 'ready' && phase.config.auth === 'none';
  const events = shell.events;

  useEffect(() => {
    if (!follows) {
      return undefined;
    }
    const box = held.current!;
    let left = false;
    let catching = false;
    const told = (seq: unknown) => {
      if (typeof seq === 'number') {
        box.cursor = box.cursor === null ? seq : Math.max(box.cursor, seq);
      }
    };
    // the rows that changed after the device's baseline, a page at a time; a replay that fails
    // is read again when the stream is ready the next time
    const catchUp = async (baseline: number) => {
      catching = true;
      try {
        let since = baseline;
        for (;;) {
          const page = await client.replay(since);
          if (left) {
            return;
          }
          dispatch({ type: 'rows', rows: page.messages });
          if (!page.more || page.next <= since) {
            break;
          }
          since = page.next;
        }
        box.caughtUp = true;
      } catch {
        // the count stays what the page holds until the next `ready`
      } finally {
        catching = false;
      }
    };
    const stop = events(
      () => `${INBOX_API}/events${box.cursor === null ? '' : `?since=${box.cursor}`}`,
      event => {
        const data = parse(event.data);
        if (event.event === 'ready') {
          const seq = (data as { seq?: unknown } | null)?.seq;
          told(seq);
          if (box.seen === null && typeof seq === 'number') {
            // a device's first visit: what the inbox holds by now does not ask for attention
            box.seen = markAllRead(seq);
            saveSeen(box.seen);
            setSeen(box.seen);
            box.caughtUp = true;
          } else if (box.seen !== null && !box.caughtUp && !catching) {
            if (typeof seq === 'number' && seq <= box.seen.upTo) {
              // nothing changed after the baseline
              box.caughtUp = true;
            } else {
              void catchUp(box.seen.upTo);
            }
          }
          setReady(true);
        } else if (event.event === 'message') {
          const row = readRow(data);
          if (row !== null) {
            told(row.seq);
            dispatch({ type: 'rows', rows: [row] });
          }
        } else if (event.event === 'comment') {
          const comment = readComment(data);
          if (comment !== null) {
            told(comment.seq);
            dispatch({ type: 'comments', comments: [comment] });
          }
        }
      },
      { headers: () => identityHeaders(box.name), onState: setStream },
    );
    return () => {
      left = true;
      stop();
      setStream('idle');
    };
  }, [follows, events, client]);

  const inbox = useMemo<Inbox>(() => ({
    ...state,
    shell,
    phase,
    retry: () => {
      setPhase({ kind: 'loading' });
      setAttempt(count => count + 1);
    },
    client,
    name,
    setName: (value: string) => {
      const next = headerName(value);
      held.current!.name = next;
      saveName(next);
      setNameState(next);
    },
    me: name,
    takeRows: (rows: readonly Row[]) => dispatch({ type: 'rows', rows }),
    takeComments: (comments: readonly InboxComment[]) => dispatch({ type: 'comments', comments }),
    setWindow: (key: string, window: ListWindow) => dispatch({ type: 'window', key, window }),
    stream,
    ready,
    seen,
    read: (ids: readonly string[]) => {
      const box = held.current!;
      if (box.seen === null) {
        return;
      }
      const next = markRead(box.seen, ids);
      if (next !== box.seen) {
        box.seen = next;
        saveSeen(next);
        setSeen(next);
      }
    },
    readAll: () => {
      const box = held.current!;
      if (box.cursor === null) {
        return;
      }
      box.seen = markAllRead(box.cursor);
      saveSeen(box.seen);
      setSeen(box.seen);
    },
  }), [state, shell, phase, client, name, stream, ready, seen]);

  return <InboxContext.Provider value={inbox}>{children}</InboxContext.Provider>;
}
