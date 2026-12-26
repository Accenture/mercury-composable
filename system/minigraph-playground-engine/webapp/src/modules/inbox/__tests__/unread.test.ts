// @vitest-environment happy-dom

import { beforeEach, describe, expect, it } from 'vitest';
import { headerName, identityHeaders, loadName, saveName } from '../identity';
import { IDS_KEPT, isUnread, loadSeen, markAllRead, markRead, saveSeen } from '../unread';
import type { Row } from '../types';

function row(id: string, seq: number): Row {
  return { id, seq } as Row;
}

beforeEach(() => {
  window.localStorage.clear();
});

describe('what this device has read', () => {
  it('knows nothing on a device that has never opened the inbox, so nothing asks for attention', () => {
    expect(loadSeen()).toBeNull();
    expect(isUnread(row('a', 9), null)).toBe(false);
  });

  it('counts a message as unread when it changed after the baseline and was not opened', () => {
    const seen = markAllRead(4);
    expect(isUnread(row('a', 4), seen)).toBe(false);
    expect(isUnread(row('a', 5), seen)).toBe(true);
    expect(isUnread(row('a', 5), markRead(seen, ['a']))).toBe(false);
  });

  it('gives the same state back when the messages were read before', () => {
    const seen = markRead(markAllRead(4), ['a', 'b']);
    expect(markRead(seen, ['b', 'a'])).toBe(seen);
    expect(markRead(seen, ['c']).ids).toEqual(['a', 'b', 'c']);
  });

  it('keeps the newest ids and drops the oldest', () => {
    const many = Array.from({ length: IDS_KEPT + 5 }, (_, index) => `m${index}`);
    const seen = markRead(markAllRead(0), many);
    expect(seen.ids).toHaveLength(IDS_KEPT);
    expect(seen.ids[0]).toBe('m5');
  });

  it('is kept in the browser, and a value that cannot be read is no state', () => {
    saveSeen(markRead(markAllRead(7), ['a']));
    expect(loadSeen()).toEqual({ upTo: 7, ids: ['a'] });
    window.localStorage.setItem('inbox.seen', '{not json');
    expect(loadSeen()).toBeNull();
    window.localStorage.setItem('inbox.seen', '{"upTo": "7", "ids": [1, "a"]}');
    expect(loadSeen()).toEqual({ upTo: 0, ids: ['a'] });
  });
});

describe('who is at the page while nobody signs in', () => {
  it('sends the name in the X-Inbox-User header, and no header without a name', () => {
    expect(identityHeaders(' jane.doe ')).toEqual({ 'X-Inbox-User': 'jane.doe' });
    expect(identityHeaders('   ')).toEqual({});
  });

  it('leaves out what a header cannot carry, and cuts a name to the API\'s length', () => {
    expect(headerName('Zoë\tMüller\n')).toBe('ZoëMüller');
    expect(headerName('李 jane')).toBe('jane');
    expect(headerName('x'.repeat(250))).toHaveLength(200);
  });

  it('keeps the name in the browser', () => {
    expect(loadName()).toBe('');
    saveName('jane.doe');
    expect(loadName()).toBe('jane.doe');
  });
});
