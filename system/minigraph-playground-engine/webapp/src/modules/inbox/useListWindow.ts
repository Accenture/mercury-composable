import { useEffect, useRef, useState } from 'react';
import { InboxError, type ListQuery } from './client';
import { useInbox } from './InboxContext';
import { windowAfter, type ListWindow } from './model';

export interface ListReading {
  /** how far the list has been read; undefined before its first page */
  window: ListWindow | undefined;
  loading: boolean;
  /** why the last page could not be read */
  problem: string | null;
  /** reads the older page */
  older: () => void;
  /** reads the page that failed once more */
  again: () => void;
}

/**
 * Reads one list of the inbox a page at a time, from the newest. The key names the list - the
 * view and what it searches for - and the page keeps how far each list was read, so a view that
 * is opened again shows what it showed. The first page is read once the stream is ready.
 */
export function useListWindow(key: string, query: ListQuery): ListReading {
  const inbox = useInbox();
  const window = inbox.windows[key];
  const [loading, setLoading] = useState(false);
  const [failure, setFailure] = useState<{ key: string; message: string } | null>(null);
  const reading = useRef<string | null>(null);
  const latest = useRef({ inbox, query });
  useEffect(() => {
    latest.current = { inbox, query };
  });

  const read = (before: ListWindow | null) => {
    if (reading.current === key) {
      return;
    }
    reading.current = key;
    setLoading(true);
    setFailure(null);
    const { inbox: now, query: asked } = latest.current;
    now.client.list({ ...asked, ...(before?.next ? { before: before.next } : {}) }).then(
      page => {
        now.takeRows(page.messages);
        now.setWindow(key, windowAfter(page, before));
      },
      (error: unknown) => {
        setFailure({ key, message: error instanceof InboxError ? error.message : 'the inbox could not be reached' });
      },
    ).finally(() => {
      // a list that was asked for meanwhile is still being read
      if (reading.current === key) {
        reading.current = null;
        setLoading(false);
      }
    });
  };

  const first = inbox.ready && window === undefined && failure?.key !== key;
  useEffect(() => {
    if (first) {
      read(null);
    }
    // `read` is made anew at every render and reads what the render had; the list's key and
    // whether its first page is still missing are what decide.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [first, key]);

  return {
    window,
    loading,
    problem: failure?.key === key ? failure.message : null,
    older: () => {
      if (window?.more) {
        read(window);
      }
    },
    again: () => read(window ?? null),
  };
}

/** A value that follows another after it has stood still for a while: a search is asked once the typing pauses. */
export function useSettled<T>(value: T, ms: number): T {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => setSettled(value), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return settled;
}
