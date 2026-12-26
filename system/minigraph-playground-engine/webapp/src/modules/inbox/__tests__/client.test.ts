import { describe, expect, it, vi } from 'vitest';
import type { Shell } from '../../../shell/api';
import { InboxError, makeClient, readComment, readRow } from '../client';
import { StandIn } from './standIn';

function answering(status: number, body: unknown) {
  return vi.fn<Shell['request']>(async () => new Response(
    typeof body === 'string' ? body : JSON.stringify(body), { status },
  ));
}

describe('reading a reply', () => {
  it('reads a row, and a field that is missing or of the wrong type as absent', () => {
    const row = readRow({ id: 'a', seq: 3, type: 'question', state: 'open', turn: '2', answered_by: { id: 'jane.doe' }, message: [] });
    expect(row).toMatchObject({
      id: 'a', seq: 3, type: 'question', state: 'open', turn: null, summary: null, message: {},
      answered_by: { kind: 'unknown', id: 'jane.doe', via: 'unknown' },
    });
  });

  it('takes a value without an id, a sequence or a known type for no row', () => {
    expect(readRow({ seq: 3, type: 'question' })).toBeNull();
    expect(readRow({ id: 'a', type: 'question' })).toBeNull();
    expect(readRow({ id: 'a', seq: 3, type: 'comment' })).toBeNull();
    expect(readRow(null)).toBeNull();
  });

  it('reads a comment, and a part that the message left out as unknown', () => {
    expect(readComment({ id: 2, seq: 5, question_id: 'q', text: 'a note' })).toMatchObject({
      id: 2, seq: 5, question_id: 'q', author: 'unknown', kind: 'unknown', via: 'unknown', text: 'a note', refer_to: null,
    });
    expect(readComment({ id: '2', seq: 5, question_id: 'q' })).toBeNull();
  });
});

describe('the calls', () => {
  it('asks for JSON, names who is at the page at every call, and writes the parameters into the address', async () => {
    const request = answering(200, { messages: [], next: null, more: false });
    let name = 'jane.doe';
    const client = makeClient(request, () => ({ 'X-Inbox-User': name }));

    await client.list({ state: 'open', q: 'clause 14', assignedTo: 'jane.doe', before: '2026-12-22T07:30:00.000Z,05' });
    name = 'sam.lee';
    await client.list();

    expect(request.mock.calls[0][0]).toBe(
      '/api/inbox/messages?state=open&assigned_to=jane.doe&q=clause+14&before=2026-12-22T07%3A30%3A00.000Z%2C05',
    );
    expect(request.mock.calls[0][1]).toMatchObject({ method: 'GET', headers: { Accept: 'application/json', 'X-Inbox-User': 'jane.doe' } });
    expect(request.mock.calls[1][0]).toBe('/api/inbox/messages');
    expect((request.mock.calls[1][1]?.headers as Record<string, string>)['X-Inbox-User']).toBe('sam.lee');
  });

  it('posts an answer and a comment as JSON', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    const client = makeClient(dashboard.request, () => ({ 'X-Inbox-User': 'jane.doe' }));

    const answered = await client.answer(question.id, [{ id: 'go', value: true, note: 'Agreed' }]);
    const commented = await client.comment(question.id, 'Sam, can you take this?', 'sam.lee');

    expect(answered.message.state).toBe('pending');
    expect(answered.outcome).toEqual({ status: 200, body: {} });
    expect(commented.comment).toMatchObject({ author: 'jane.doe', text: 'Sam, can you take this?', refer_to: 'sam.lee' });
    expect(commented.message.assigned_to).toBe('sam.lee');
    const [answer, comment] = dashboard.calls.slice(-2);
    expect(answer).toMatchObject({ method: 'POST', body: { answers: [{ id: 'go', value: true, note: 'Agreed' }] } });
    expect(answer.headers['content-type']).toBe('application/json');
    expect(comment.body).toEqual({ text: 'Sam, can you take this?', refer_to: 'sam.lee' });
    expect(dashboard.replies).toEqual([{
      question: question.id,
      answers: [{ id: 'go', value: true, note: 'Agreed' }],
      answered_by: { kind: 'human', id: 'jane.doe', via: 'inbox-dashboard' },
    }]);
  });

  it('tells a refusal by its status and the dashboard\'s own words', async () => {
    const client = makeClient(answering(409, { type: 'error', status: 409, message: 'the question is answered' }), () => ({}));
    const refused = await client.answer('a', [{ id: 'go', value: true }]).catch((error: unknown) => error);
    expect(refused).toBeInstanceOf(InboxError);
    expect(refused).toMatchObject({ status: 409, message: 'the question is answered' });
  });

  it('tells a refusal without a readable body by its status', async () => {
    const client = makeClient(answering(503, '<html>Service Unavailable</html>'), () => ({}));
    await expect(client.config()).rejects.toMatchObject({ status: 503, message: 'the inbox answered 503' });
  });

  it('tells a call that reached nothing with status 0', async () => {
    const client = makeClient(vi.fn<Shell['request']>(async () => { throw new TypeError('Failed to fetch'); }), () => ({}));
    await expect(client.list()).rejects.toMatchObject({ status: 0, message: 'the inbox could not be reached' });
  });

  it('refuses an answer that is no row, in place of showing half a message', async () => {
    const client = makeClient(answering(200, { message: { id: 'a' }, answer: null }), () => ({}));
    await expect(client.message('a')).rejects.toMatchObject({ message: 'the inbox gave an answer that cannot be read' });
  });

  it('reads the replay after a cursor: the rows and the cursor to continue from', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask({ summary: 'Clause 14 differs from the template' });
    dashboard.commentArrives(question.id, { kind: 'ai', id: 'autopilot', via: 'simple-inbox' }, 'Legal agreed last year');
    const client = makeClient(dashboard.request, () => ({}));

    const whole = await client.replay(0);
    expect(whole.messages.map(row => row.id)).toEqual([question.id]);
    // the cursor is past the comment too, which the reply holds and the page does not read here
    expect(whole).toEqual({ messages: whole.messages, next: dashboard.cursor, more: false });
    expect(dashboard.calls.slice(-1)[0].path).toBe('/api/inbox/messages?since=0');

    // nothing changed after the cursor: the same cursor comes back
    expect(await client.replay(dashboard.cursor)).toEqual({ messages: [], next: dashboard.cursor, more: false });
    // a reply without a cursor continues nowhere
    expect(await makeClient(answering(200, { messages: [], more: true }), () => ({})).replay(7))
      .toMatchObject({ next: 7, more: true });
  });

  it('reads the configuration, with the title Inbox where the dashboard names none', async () => {
    expect(await makeClient(answering(200, { auth: 'oauth2', title: ' Decisions ' }), () => ({})).config())
      .toEqual({ auth: 'oauth2', title: 'Decisions' });
    expect(await makeClient(answering(200, {}), () => ({})).config()).toEqual({ auth: 'none', title: 'Inbox' });
  });
});
