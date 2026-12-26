import { describe, expect, it } from 'vitest';
import {
  accepted, answersOf, factsOf, graphsOf, historyRows, isWaiting, matchesSearch, mergeComments, mergeRows,
  NO_FILTERS, reasonOf, screeningOf, shortTime, unanswered, valueText, waitingRows, whoAnswered, windowAfter,
  withinWindow, type ListWindow,
} from '../model';
import type { InboxComment, Item, Row } from '../types';

function row(overrides: Partial<Row> & { id: string }): Row {
  return {
    seq: 1,
    type: 'question',
    question_id: overrides.id,
    graph_id: 'contract-review',
    correlation_id: 'contract101',
    node: 'ask',
    turn: null,
    topic: 'ask-person',
    summary: 'Clause 14 differs from the template',
    message: { description: 'Contract review: a clause needs the owner\'s decision' },
    sent_at: '2026-12-22T07:30:20.001Z',
    received_at: '2026-12-22T07:31:00.000Z',
    updated_at: '2026-12-22T07:31:00.000Z',
    state: 'open',
    screening: 'human',
    expires_at: null,
    assigned_to: null,
    pending_by: null,
    pending_at: null,
    answered_by: null,
    answered_at: null,
    ...overrides,
  };
}

function comment(overrides: Partial<InboxComment> & { id: number }): InboxComment {
  return {
    seq: 1, question_id: 'q1', author: 'sam.lee', kind: 'human', via: 'inbox-dashboard', text: 'a note',
    refer_to: null, created_at: '2026-12-22T07:40:00.000Z', received_at: '2026-12-22T07:40:00.000Z',
    message_id: null, ...overrides,
  };
}

const EVERYTHING: ListWindow = { next: null, end: null, more: false };

describe('the rows that the page holds', () => {
  it('keeps the later change of a row and the earlier one never replaces it', () => {
    const first = mergeRows(new Map(), [row({ id: 'a', seq: 5, state: 'pending' })]);
    const later = mergeRows(first, [row({ id: 'a', seq: 6, state: 'answered' })]);
    const stale = mergeRows(later, [row({ id: 'a', seq: 5, state: 'pending' })]);
    expect(later.get('a')?.state).toBe('answered');
    expect(stale).toBe(later);
  });

  it('gives the same map back when nothing was added', () => {
    const held = mergeRows(new Map(), [row({ id: 'a' })]);
    expect(mergeRows(held, [])).toBe(held);
  });

  it('holds a comment once, by its question, oldest first', () => {
    const held = mergeComments(new Map(), [
      comment({ id: 2, created_at: '2026-12-22T07:41:00.000Z' }),
      comment({ id: 1, created_at: '2026-12-22T07:40:00.000Z' }),
      comment({ id: 3, question_id: 'q2' }),
    ]);
    const again = mergeComments(held, [comment({ id: 2, created_at: '2026-12-22T07:41:00.000Z', text: 'told twice' })]);
    expect(again.get('q1')?.map(one => one.id)).toEqual([1, 2]);
    expect(again.get('q1')?.[1].text).toBe('told twice');
    expect(again.get('q2')).toHaveLength(1);
  });
});

describe('how far a list has been read', () => {
  const pageEnd = { sent_at: '2026-12-22T07:30:00.000Z', id: '05' };

  it('shows every row once the list has no older page', () => {
    expect(withinWindow(row({ id: 'a', sent_at: '2020-01-01T00:00:00.000Z' }), EVERYTHING)).toBe(true);
  });

  it('shows the rows down to the last row of the last page while the list has more', () => {
    const window: ListWindow = { next: 'x', end: pageEnd, more: true };
    expect(withinWindow(row({ id: '01', sent_at: '2026-12-22T07:30:00.001Z' }), window)).toBe(true);
    expect(withinWindow(row({ id: '05', sent_at: '2026-12-22T07:30:00.000Z' }), window)).toBe(true);
    expect(withinWindow(row({ id: '04', sent_at: '2026-12-22T07:30:00.000Z' }), window)).toBe(false);
    expect(withinWindow(row({ id: '99', sent_at: '2026-12-22T07:29:59.999Z' }), window)).toBe(false);
  });

  it('moves the window to the last row of each page, and keeps it over an empty page', () => {
    const first = windowAfter({ messages: [row({ id: 'b' }), row({ id: 'a', sent_at: '2026-12-22T07:00:00.000Z' })], next: 'n1', more: true }, null);
    expect(first).toEqual({ next: 'n1', end: { sent_at: '2026-12-22T07:00:00.000Z', id: 'a' }, more: true });
    expect(windowAfter({ messages: [], next: null, more: false }, first))
      .toEqual({ next: 'n1', end: first.end, more: false });
  });
});

describe('what a view shows', () => {
  it('searches the summary, the description, the graph and the correlation id in any letter case', () => {
    const one = row({ id: 'a' });
    expect(matchesSearch(one, '  CLAUSE 14 ')).toBe(true);
    expect(matchesSearch(one, 'owner\'s decision')).toBe(true);
    expect(matchesSearch(one, 'Contract-Review')).toBe(true);
    expect(matchesSearch(one, 'contract101')).toBe(true);
    expect(matchesSearch(one, 'ask')).toBe(false);
    expect(matchesSearch(row({ id: 'b', type: 'answer', summary: null, message: {} }), 'contract101')).toBe(true);
  });

  it('counts an open and a pending question as waiting, and nothing else', () => {
    expect(isWaiting(row({ id: 'a', state: 'open' }))).toBe(true);
    expect(isWaiting(row({ id: 'a', state: 'pending' }))).toBe(true);
    expect(isWaiting(row({ id: 'a', state: 'answered' }))).toBe(false);
    expect(isWaiting(row({ id: 'a', state: 'expired' }))).toBe(false);
    expect(isWaiting(row({ id: 'a', type: 'notification', state: null }))).toBe(false);
  });

  it('lists the waiting questions newest first, narrowed by graph, screening and whom they are assigned to', () => {
    const rows = [
      row({ id: '1', sent_at: '2026-12-22T07:00:00.000Z', graph_id: 'order-assistant', screening: 'ai' }),
      row({ id: '2', sent_at: '2026-12-22T08:00:00.000Z', assigned_to: 'jane.doe' }),
      row({ id: '3', sent_at: '2026-12-22T09:00:00.000Z', state: 'answered' }),
      row({ id: '4', sent_at: '2026-12-22T08:00:00.000Z', state: 'pending' }),
    ];
    expect(waitingRows(rows, NO_FILTERS, EVERYTHING).map(one => one.id)).toEqual(['4', '2', '1']);
    expect(waitingRows(rows, { ...NO_FILTERS, graph: 'order-assistant' }, EVERYTHING).map(one => one.id)).toEqual(['1']);
    expect(waitingRows(rows, { ...NO_FILTERS, screening: 'human' }, EVERYTHING).map(one => one.id)).toEqual(['4', '2']);
    expect(waitingRows(rows, { ...NO_FILTERS, assignedTo: 'jane.doe' }, EVERYTHING).map(one => one.id)).toEqual(['2']);
    expect(graphsOf(rows)).toEqual(['contract-review', 'order-assistant']);
  });

  it('lists every message in the history, newest first', () => {
    const rows = [
      row({ id: '1', sent_at: '2026-12-22T07:00:00.000Z' }),
      row({ id: '2', type: 'answer', summary: null, state: null, sent_at: '2026-12-22T08:00:00.000Z' }),
      row({ id: '3', type: 'notification', state: null, summary: 'Sent back', sent_at: '2026-12-22T09:00:00.000Z' }),
    ];
    expect(historyRows(rows, '', EVERYTHING).map(one => one.id)).toEqual(['3', '2', '1']);
    expect(historyRows(rows, 'sent back', EVERYTHING).map(one => one.id)).toEqual(['3']);
  });

  it('shows a question that an AI agent screens as such until it is handed over', () => {
    expect(screeningOf(row({ id: 'a', screening: 'ai' }))).toBe('ai-first');
    expect(screeningOf(row({ id: 'a', screening: 'ai', assigned_to: 'ai' }))).toBe('ai-first');
    expect(screeningOf(row({ id: 'a', screening: 'ai', assigned_to: 'human' }))).toBe('handed-over');
    expect(screeningOf(row({ id: 'a', screening: 'ai', assigned_to: 'jane.doe' }))).toBe('handed-over');
    expect(screeningOf(row({ id: 'a', screening: 'both' }))).toBeNull();
    expect(screeningOf(row({ id: 'a', screening: 'human', assigned_to: 'jane.doe' }))).toBeNull();
  });
});

describe('an answer', () => {
  const items: Item[] = [
    { id: 'go', kind: 'yes_no', prompt: 'Go ahead?' },
    { id: 'wording', kind: 'choice', prompt: 'Which wording applies?', options: [{ value: '1', label: 'Keep the template' }, { value: '2', label: 'Accept the supplier\'s wording' }] },
    { id: 'note', kind: 'text', prompt: 'What should the supplier be told?' },
  ];

  it('names the items that are not answered yet', () => {
    expect(unanswered(items, {}).map(item => item.id)).toEqual(['go', 'wording', 'note']);
    expect(unanswered(items, { go: { value: 'false', note: '' }, wording: { value: '2', note: '' }, note: { value: '  ', note: 'x' } })
      .map(item => item.id)).toEqual(['note']);
  });

  it('writes true or false for a yes and a no, the option\'s value and the text, with a note that says something', () => {
    expect(answersOf(items, {
      go: { value: 'false', note: '' },
      wording: { value: '2', note: ' Agreed with legal ' },
      note: { value: 'Accepted as drafted', note: '   ' },
    })).toEqual([
      { id: 'go', value: false },
      { id: 'wording', value: '2', note: 'Agreed with legal' },
      { id: 'note', value: 'Accepted as drafted' },
    ]);
    expect(answersOf([items[0]], { go: { value: 'true', note: '' } })).toEqual([{ id: 'go', value: true }]);
  });

  it('shows a value as a person reads it', () => {
    expect(valueText(items[0], true)).toBe('Yes');
    expect(valueText(items[0], false)).toBe('No');
    expect(valueText(items[1], '2')).toBe('Accept the supplier\'s wording');
    expect(valueText(items[1], '9')).toBe('9');
    expect(valueText(items[2], 'Accepted as drafted')).toBe('Accepted as drafted');
    expect(valueText(undefined, { a: 1 })).toBe('{"a":1}');
  });

  it('reads the engine\'s outcome: accepted for a 2xx, and its reason in its own words', () => {
    expect(accepted({ status: 200, body: {} })).toBe(true);
    expect(accepted({ status: 409, body: {} })).toBe(false);
    expect(reasonOf({ status: 400, body: { type: 'error', status: 400, message: 'answer a1 does not fit its item' } }))
      .toBe('answer a1 does not fit its item');
    expect(reasonOf({ status: 502, body: null })).toBe('the engine answered 502');
  });

  it('says who answered from a question\'s row and from an answer\'s message', () => {
    const by = { kind: 'human', id: 'jane.doe', via: 'inbox-dashboard' };
    expect(whoAnswered(row({ id: 'a', answered_by: by }))).toEqual(by);
    expect(whoAnswered(row({ id: 'b', type: 'answer', message: { answered_by: by } }))).toEqual(by);
    expect(whoAnswered(row({ id: 'c' }))).toBeNull();
  });
});

describe('what a person reads', () => {
  it('writes the facts as a name and a value, text as it is and anything else as JSON', () => {
    expect(factsOf({ contract: 'C-2041', value: 120000, parties: ['a', 'b'] }))
      .toEqual([['contract', 'C-2041'], ['value', '120000'], ['parties', '["a","b"]']]);
    expect(factsOf(undefined)).toEqual([]);
    expect(factsOf(['a'])).toEqual([]);
  });

  it('writes an instant in the device\'s own time, and a text that is no instant as it is', () => {
    const local = new Date('2026-12-22T08:02:11.482Z');
    const pad = (value: number) => String(value).padStart(2, '0');
    expect(shortTime('2026-12-22T08:02:11.482Z')).toBe(
      `${local.getFullYear()}-${pad(local.getMonth() + 1)}-${pad(local.getDate())} ${pad(local.getHours())}:${pad(local.getMinutes())}`,
    );
    expect(shortTime('soon')).toBe('soon');
    expect(shortTime(null)).toBe('');
  });
});
