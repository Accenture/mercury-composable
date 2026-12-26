/**
 * The pure half of the Inbox module: the rows and comments that the page holds, what a view
 * shows of them, and how a value is written for a person.
 */
import type { AnswerEntry, By, InboxComment, Item, Outcome, Row } from './types';

/** The rows held, with the given ones merged in: of two versions of a row, the later change stands. */
export function mergeRows(held: ReadonlyMap<string, Row>, rows: readonly Row[]): ReadonlyMap<string, Row> {
  let merged: Map<string, Row> | null = null;
  for (const row of rows) {
    const current = (merged ?? held).get(row.id);
    if (!current || row.seq >= current.seq) {
      merged ??= new Map(held);
      merged.set(row.id, row);
    }
  }
  return merged ?? held;
}

function byTimeWritten(a: InboxComment, b: InboxComment): number {
  return a.created_at.localeCompare(b.created_at) || a.id - b.id;
}

/** The comments held, by their question, with the given ones merged in: a comment is held once, oldest first. */
export function mergeComments(
  held: ReadonlyMap<string, readonly InboxComment[]>,
  comments: readonly InboxComment[],
): ReadonlyMap<string, readonly InboxComment[]> {
  if (comments.length === 0) {
    return held;
  }
  const merged = new Map(held);
  for (const comment of comments) {
    const others = (merged.get(comment.question_id) ?? []).filter(one => one.id !== comment.id);
    merged.set(comment.question_id, [...others, comment].sort(byTimeWritten));
  }
  return merged;
}

/** The API's order: the message's own time, newest first, and then its id. */
export function newestFirst(a: Row, b: Row): number {
  return b.sent_at.localeCompare(a.sent_at) || b.id.localeCompare(a.id);
}

/**
 * How far a view has read the list. The list is read a page at a time from the newest, so the
 * page holds every matching row down to the last row of the last page, and none that it can
 * vouch for below it while the list has more.
 */
export interface ListWindow {
  /** the `next` of the last page: what the older page is asked with */
  next: string | null;
  /** the last row of the last page */
  end: { sent_at: string; id: string } | null;
  /** true while the list has an older page */
  more: boolean;
}

/** true when the row lies in the part of the list that the view has read. */
export function withinWindow(row: Row, window: ListWindow): boolean {
  if (!window.more) {
    return true;
  }
  if (window.end === null) {
    return false;
  }
  return row.sent_at > window.end.sent_at || (row.sent_at === window.end.sent_at && row.id >= window.end.id);
}

/** The window after a page of the list was read. */
export function windowAfter(page: { messages: readonly Row[]; next: string | null; more: boolean },
  before: ListWindow | null): ListWindow {
  const last = page.messages[page.messages.length - 1];
  return {
    next: page.next ?? before?.next ?? null,
    end: last ? { sent_at: last.sent_at, id: last.id } : before?.end ?? null,
    more: page.more,
  };
}

/** The API's text search: in any letter case, over the summary, the description, the graph and the correlation id. */
export function matchesSearch(row: Row, search: string): boolean {
  const wanted = search.trim().toLowerCase();
  if (wanted === '') {
    return true;
  }
  const description = typeof row.message.description === 'string' ? row.message.description : '';
  return [row.summary ?? '', description, row.graph_id ?? '', row.correlation_id ?? '']
    .some(text => text.toLowerCase().includes(wanted));
}

/** A question waits while it is open, or while an answer to it is pending. */
export function isWaiting(row: Row): boolean {
  return row.type === 'question' && (row.state === 'open' || row.state === 'pending');
}

/** What narrows the inbox. An empty text, graph or screening narrows nothing. */
export interface InboxFilters {
  search: string;
  graph: string;
  screening: string;
  /** the name whose assigned questions are shown; empty for everybody's */
  assignedTo: string;
}

export const NO_FILTERS: InboxFilters = { search: '', graph: '', screening: '', assignedTo: '' };

/** The questions that wait, newest first, as far as the view has read the list. */
export function waitingRows(rows: Iterable<Row>, filters: InboxFilters, window: ListWindow): Row[] {
  return [...rows]
    .filter(row => isWaiting(row)
      && withinWindow(row, window)
      && matchesSearch(row, filters.search)
      && (filters.graph === '' || row.graph_id === filters.graph)
      && (filters.screening === '' || row.screening === filters.screening)
      && (filters.assignedTo === '' || row.assigned_to === filters.assignedTo))
    .sort(newestFirst);
}

/** Every question, answer and notification, newest first, as far as the view has read the list. */
export function historyRows(rows: Iterable<Row>, search: string, window: ListWindow): Row[] {
  return [...rows].filter(row => withinWindow(row, window) && matchesSearch(row, search)).sort(newestFirst);
}

/** The graphs of the questions that wait, for the graph filter. */
export function graphsOf(rows: Iterable<Row>): string[] {
  const graphs = new Set<string>();
  for (const row of rows) {
    if (isWaiting(row) && row.graph_id) {
      graphs.add(row.graph_id);
    }
  }
  return [...graphs].sort();
}

/**
 * Who screens a question first. A question that an AI agent screens is shown as such until a
 * comment hands it over: `ai-first` while nobody else was asked, `handed-over` once it is
 * assigned to a person, or to `human`.
 */
export function screeningOf(row: Row): 'ai-first' | 'handed-over' | null {
  if (row.type !== 'question' || row.screening !== 'ai') {
    return null;
  }
  return row.assigned_to === null || row.assigned_to === 'ai' ? 'ai-first' : 'handed-over';
}

function pad(value: number): string {
  return String(value).padStart(2, '0');
}

/** An instant in the device's own time, `2026-12-22 08:02`; the text as given when it is no instant. */
export function shortTime(stamp: string | null | undefined): string {
  if (!stamp) {
    return '';
  }
  const date = new Date(stamp);
  if (Number.isNaN(date.getTime())) {
    return stamp;
  }
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} `
    + `${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

/** A value as a person reads it: text as it is, anything else as JSON. */
export function plain(value: unknown): string {
  if (typeof value === 'string') {
    return value;
  }
  if (value === undefined) {
    return '';
  }
  return JSON.stringify(value);
}

/** The facts of a question or an item, a name and its value in the order they were given. */
export function factsOf(context: unknown): Array<[string, string]> {
  if (context === null || typeof context !== 'object' || Array.isArray(context)) {
    return [];
  }
  return Object.entries(context as Record<string, unknown>).map(([name, value]) => [name, plain(value)]);
}

/** What a person filled in for one item. */
export interface Draft {
  value: string;
  note: string;
}

export type Drafts = Readonly<Record<string, Draft>>;

export const EMPTY_DRAFT: Draft = { value: '', note: '' };

/** The items of a question that the draft has not answered yet. */
export function unanswered(items: readonly Item[], drafts: Drafts): Item[] {
  return items.filter(item => (drafts[item.id]?.value ?? '').trim() === '');
}

/**
 * The reply's answers, one for each item: `true` or `false` for a yes and a no, the chosen
 * option's value, or the text as it was written. A note travels only when it says something.
 */
export function answersOf(items: readonly Item[], drafts: Drafts): AnswerEntry[] {
  return items.map(item => {
    const draft = drafts[item.id] ?? EMPTY_DRAFT;
    const note = draft.note.trim();
    const value = item.kind === 'yes_no' ? draft.value === 'true' : draft.value;
    return { id: item.id, value, ...(note ? { note } : {}) };
  });
}

/** An answer's value as a person reads it: Yes or No, the option's label, or the text. */
export function valueText(item: Item | undefined, value: unknown): string {
  if (item?.kind === 'yes_no' || typeof value === 'boolean') {
    return value === true ? 'Yes' : value === false ? 'No' : plain(value);
  }
  if (item?.kind === 'choice') {
    return item.options?.find(option => option.value === value)?.label ?? plain(value);
  }
  return plain(value);
}

/** true when the engine accepted the reply. */
export function accepted(outcome: Outcome): boolean {
  return outcome.status >= 200 && outcome.status < 300;
}

/** The engine's reason for an outcome, in its own words where it gave any. */
export function reasonOf(outcome: Outcome): string {
  const body = outcome.body;
  if (body !== null && typeof body === 'object') {
    const said = (body as Record<string, unknown>).message;
    if (typeof said === 'string' && said.trim()) {
      return said;
    }
  }
  return `the engine answered ${outcome.status}`;
}

/** Who answered: a question's row says it, and an answer's row carries it in its message. */
export function whoAnswered(row: Row): By | null {
  if (row.answered_by) {
    return row.answered_by;
  }
  const by = row.message.answered_by;
  if (by !== null && typeof by === 'object' && typeof by.id === 'string') {
    return { kind: plain(by.kind) || 'unknown', id: by.id, via: plain(by.via) || 'unknown' };
  }
  return null;
}
