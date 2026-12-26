/**
 * What this device has read. Unread is the device's own state, kept in the browser: the inbox
 * records nothing about who has seen a message.
 *
 * A device starts from a baseline - the change sequence at its first visit - so that the record
 * it finds there does not all ask for attention. A message is unread when it changed after the
 * baseline and was not opened on this device.
 */
import type { Row } from './types';

export interface Seen {
  /** the change sequence up to which everything counts as read */
  upTo: number;
  /** the ids of the messages opened since, oldest first */
  ids: readonly string[];
}

const KEY = 'inbox.seen';

/** The most ids kept; the oldest are dropped first. */
export const IDS_KEPT = 1000;

/** The device's state; null on a device that has never opened the inbox. */
export function loadSeen(): Seen | null {
  try {
    const stored = window.localStorage.getItem(KEY);
    if (!stored) {
      return null;
    }
    const parsed = JSON.parse(stored) as { upTo?: unknown; ids?: unknown };
    return {
      upTo: typeof parsed.upTo === 'number' ? parsed.upTo : 0,
      ids: Array.isArray(parsed.ids) ? parsed.ids.filter((id): id is string => typeof id === 'string') : [],
    };
  } catch {
    return null;
  }
}

export function saveSeen(seen: Seen): void {
  try {
    window.localStorage.setItem(KEY, JSON.stringify(seen));
  } catch {
    // a browser without storage keeps the state for the page's life
  }
}

/** true for a message that asks for attention on this device. */
export function isUnread(row: Row, seen: Seen | null): boolean {
  return seen !== null && row.seq > seen.upTo && !seen.ids.includes(row.id);
}

/** The state after the messages were opened; the same state when they were all read before. */
export function markRead(seen: Seen, ids: readonly string[]): Seen {
  const added = ids.filter(id => !seen.ids.includes(id));
  if (added.length === 0) {
    return seen;
  }
  return { upTo: seen.upTo, ids: [...seen.ids, ...added].slice(-IDS_KEPT) };
}

/** The state after everything up to a change sequence was read. */
export function markAllRead(upTo: number): Seen {
  return { upTo, ids: [] };
}
