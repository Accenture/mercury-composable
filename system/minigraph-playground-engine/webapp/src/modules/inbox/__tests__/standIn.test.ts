import { describe, expect, it } from 'vitest';
import { StandIn } from './standIn';

/**
 * The stand-in against the contract's own statements (`docs/guides/inbox-dashboard-api.md`):
 * a test of the page is worth what its backend's replies are worth.
 */

async function get(dashboard: StandIn, path: string, headers: Record<string, string> = {}) {
  const response = await dashboard.request(path, { headers });
  return { status: response.status, body: await response.json() as Record<string, any> };
}

async function post(dashboard: StandIn, path: string, body: unknown, who = 'jane.doe') {
  const response = await dashboard.request(path, {
    method: 'POST', headers: { 'X-Inbox-User': who, 'Content-Type': 'application/json' }, body: JSON.stringify(body),
  });
  return { status: response.status, body: await response.json() as Record<string, any> };
}

/** Reads what a stream has told so far, then leaves it. */
async function told(dashboard: StandIn, path: string, headers: Record<string, string> = {}): Promise<string> {
  const controller = new AbortController();
  const response = await dashboard.request(path, { headers, signal: controller.signal });
  const reader = response.body!.getReader();
  const { value } = await reader.read();
  let text = new TextDecoder().decode(value);
  for (;;) {
    const next = await Promise.race([reader.read(), new Promise<null>(resolve => setTimeout(() => resolve(null), 5))]);
    if (next === null || next.done) {
      break;
    }
    text += new TextDecoder().decode(next.value);
  }
  controller.abort();
  return text;
}

describe('the stand-in for the Inbox dashboard', () => {
  it('lists the rows newest first, a page at a time, each page continuing below the one before', async () => {
    const dashboard = new StandIn();
    const ids = Array.from({ length: 5 }, () => dashboard.ask().id);

    const first = await get(dashboard, '/api/inbox/messages?limit=2');
    expect(first.body.messages.map((row: { id: string }) => row.id)).toEqual([ids[4], ids[3]]);
    expect(first.body.more).toBe(true);
    expect(first.body.next).toBe(`${first.body.messages[1].sent_at},${ids[3]}`);

    const second = await get(dashboard, `/api/inbox/messages?limit=2&before=${encodeURIComponent(first.body.next)}`);
    expect(second.body.messages.map((row: { id: string }) => row.id)).toEqual([ids[2], ids[1]]);
    const third = await get(dashboard, `/api/inbox/messages?limit=2&before=${encodeURIComponent(second.body.next)}`);
    expect(third.body.messages.map((row: { id: string }) => row.id)).toEqual([ids[0]]);
    expect(third.body.more).toBe(false);
    const empty = await get(dashboard, `/api/inbox/messages?limit=2&before=${encodeURIComponent(third.body.next)}`);
    expect(empty.body).toEqual({ messages: [], next: null, more: false });
  });

  it('filters by state, type, assignment and a text in any letter case', async () => {
    const dashboard = new StandIn();
    const clause = dashboard.ask({ summary: 'Clause 14 differs from the template' });
    const order = dashboard.ask({ summary: 'Order 77 exceeds the limit', graph_id: 'order-assistant' });
    dashboard.commentArrives(order.id, { kind: 'ai', id: 'autopilot', via: 'simple-inbox' }, '@human no rule covers this', 'human');
    dashboard.answerArrives(clause.id, { kind: 'human', id: 'jane.doe', via: 'simple-inbox' }, [{ id: 'go', value: true }]);

    const ids = async (query: string) => (await get(dashboard, `/api/inbox/messages?${query}`)).body.messages.map((row: { id: string }) => row.id);
    expect(await ids('state=open')).toEqual([order.id]);
    expect(await ids('state=answered')).toEqual([clause.id]);
    expect(await ids('type=answer')).toHaveLength(1);
    expect(await ids('assigned_to=human')).toEqual([order.id]);
    expect(await ids('q=ORDER-ASSISTANT')).toEqual([order.id]);
    expect(await ids('q=clause+14&type=question')).toEqual([clause.id]);
  });

  it('replays every row and comment that changed after a cursor, oldest change first, each once', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    dashboard.commentArrives(question.id, { kind: 'human', id: 'sam.lee', via: 'inbox-dashboard' }, 'a note');
    dashboard.answerArrives(question.id, { kind: 'human', id: 'jane.doe', via: 'inbox-dashboard' }, [{ id: 'go', value: true }]);

    const whole = await get(dashboard, '/api/inbox/messages?since=0');
    expect(whole.body.messages.map((row: { type: string; state: string | null }) => `${row.type}:${row.state}`))
      .toEqual(['answer:null', 'question:answered']);
    expect(whole.body.comments).toHaveLength(1);
    expect(whole.body.next).toBe(dashboard.cursor);
    expect(await get(dashboard, `/api/inbox/messages?since=${dashboard.cursor}`))
      .toMatchObject({ body: { messages: [], comments: [], next: dashboard.cursor, more: false } });
    expect((await get(dashboard, '/api/inbox/messages?since=0&before=x')).status).toBe(400);
  });

  it('starts a stream at the present, or after a cursor with what changed since; the header wins', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    const before = dashboard.cursor;
    dashboard.commentArrives(question.id, { kind: 'ai', id: 'autopilot', via: 'simple-inbox' }, 'a note');

    expect(await told(dashboard, '/api/inbox/events')).toBe(`event: ready\ndata: {"seq":${dashboard.cursor}}\n\n`);
    const replayed = await told(dashboard, `/api/inbox/events?since=${before}`);
    expect(replayed.startsWith(`event: ready\ndata: {"seq":${before}}\n\nevent: comment\ndata: {`)).toBe(true);
    const whole = await told(dashboard, `/api/inbox/events?since=${dashboard.cursor}`, { 'Last-Event-ID': '0' });
    expect(whole.split('\n\n').filter(Boolean).map(frame => frame.split('\n')[0]))
      .toEqual(['event: ready', 'event: message', 'event: comment']);
    expect(dashboard.openStreams).toBe(0);
  });

  it('makes a question pending, sends the reply as the person, and leaves it pending on a 2xx outcome', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    const answered = await post(dashboard, `/api/inbox/messages/${question.id}/answer`, { answers: [{ id: 'go', value: true }] });

    expect(answered.status).toBe(200);
    expect(answered.body.message).toMatchObject({ state: 'pending', pending_by: 'jane.doe' });
    expect(answered.body.outcome).toEqual({ status: 200, body: {} });
    expect(dashboard.replies[0].answered_by).toEqual({ kind: 'human', id: 'jane.doe', via: 'inbox-dashboard' });
    const second = await post(dashboard, `/api/inbox/messages/${question.id}/answer`, { answers: [{ id: 'go', value: false }] }, 'sam.lee');
    expect(second).toMatchObject({ status: 409, body: { type: 'error', message: 'an answer to the question is pending' } });
  });

  it('returns a question to open on any other outcome, with the engine\'s reason', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    dashboard.engineSays(400, { type: 'error', status: 400, message: 'answer go does not fit its item' });
    const refused = await post(dashboard, `/api/inbox/messages/${question.id}/answer`, { answers: [{ id: 'go', value: 'maybe' }] });

    expect(refused.status).toBe(200);
    expect(refused.body.message).toMatchObject({ state: 'open', pending_by: null });
    expect(refused.body.outcome.body.message).toBe('answer go does not fit its item');
  });

  it('refuses an answer to what cannot be answered', async () => {
    const dashboard = new StandIn();
    const answered = dashboard.ask();
    const expired = dashboard.ask();
    const answer = dashboard.answerArrives(answered.id, { kind: 'ai', id: 'autopilot', via: 'simple-inbox' }, [{ id: 'go', value: true }]);
    dashboard.expire(expired.id);
    const body = { answers: [{ id: 'go', value: true }] };

    expect((await post(dashboard, `/api/inbox/messages/${'0'.repeat(32)}/answer`, body)).status).toBe(404);
    expect((await post(dashboard, `/api/inbox/messages/${answer.id}/answer`, body)).status).toBe(409);
    expect((await post(dashboard, `/api/inbox/messages/${answered.id}/answer`, body)).body.message).toBe('the question is answered');
    expect((await post(dashboard, `/api/inbox/messages/${expired.id}/answer`, body)).status).toBe(410);
    expect((await post(dashboard, `/api/inbox/messages/${expired.id}/answer`, { answers: [] })).status).toBe(400);
    expect(dashboard.replies).toEqual([]);
  });

  it('keeps a comment by the person, assigns the question to whoever it names, and shows it with the question', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    const written = await post(dashboard, `/api/inbox/messages/${question.id}/comments`, { text: 'Jane, can you take this?', refer_to: 'jane.doe' }, 'sam.lee');

    expect(written.status).toBe(201);
    expect(written.body.comment).toMatchObject({ author: 'sam.lee', kind: 'human', via: 'inbox-dashboard', refer_to: 'jane.doe' });
    expect(written.body.message.assigned_to).toBe('jane.doe');
    const detail = await get(dashboard, `/api/inbox/messages/${question.id}`);
    expect(detail.body.comments).toHaveLength(1);
    expect(detail.body.answer).toBeNull();
    expect((await post(dashboard, `/api/inbox/messages/${'0'.repeat(32)}/comments`, { text: 'x' })).status).toBe(404);
    expect((await get(dashboard, '/api/inbox/messages/nothing')).status).toBe(404);
  });

  it('takes a call without a name as made by anonymous', async () => {
    const dashboard = new StandIn();
    const question = dashboard.ask();
    const response = await dashboard.request(`/api/inbox/messages/${question.id}/answer`, {
      method: 'POST', body: JSON.stringify({ answers: [{ id: 'go', value: true }] }),
    });
    expect((await response.json()).message.pending_by).toBe('anonymous');
  });
});
