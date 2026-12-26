import { describe, expect, it } from 'vitest';
import { inbox } from '../module';
import { HISTORY_ROUTE, INBOX_ROUTE, caseTranscriptsRoute, messageRoute, transcriptRoute, TRANSCRIPTS_ROUTE } from '../routes';

describe('the Inbox module', () => {
  it('exists in every environment where the engine offers it', () => {
    expect(inbox.id).toBe('inbox');
    expect(inbox.availability).toBe('always');
    expect(inbox.offered).toBeUndefined();
  });

  it('has one entry, at the route below which all of its views lie', () => {
    expect(inbox.entries).toEqual([{ title: 'Inbox', route: INBOX_ROUTE }]);
    for (const route of [HISTORY_ROUTE, TRANSCRIPTS_ROUTE, messageRoute('7f3a'), transcriptRoute('0f8e'), caseTranscriptsRoute('c1')]) {
      expect(route.startsWith(`${INBOX_ROUTE}/`)).toBe(true);
    }
  });

  it('writes an id and a correlation id into a route as an address takes them', () => {
    expect(messageRoute('a/b')).toBe('/inbox/messages/a%2Fb');
    expect(caseTranscriptsRoute('contract 101&x')).toBe('/inbox/transcripts?correlation_id=contract%20101%26x');
  });
});
