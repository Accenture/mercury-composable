/**
 * A stand-in for the Inbox dashboard, for the module's tests: the eight calls of the Inbox
 * Dashboard API (`docs/guides/inbox-dashboard-api.md`) over a record kept in memory, as a
 * request helper that a shell hands to the module.
 *
 * A test plays everything that is not the page: the engine that asks a question and says what
 * it makes of a reply, the notify topic that brings the answer message, another gateway that
 * writes a comment, a connection that breaks. It is no copy of the dashboard - it holds the
 * contract's replies, not its store - and the page's real partner is the dashboard of a
 * language pack, which the live drive runs it against.
 */
import type { Shell } from '../../../shell/api';
import type { AnswerEntry, By, Conversation, InboxComment, Item, Row, Turn } from '../types';

export interface Asked {
  id?: string;
  summary?: string;
  description?: string;
  details?: string;
  context?: Record<string, unknown>;
  graph_id?: string;
  correlation_id?: string;
  node?: string;
  turn?: number;
  items?: Item[];
  screening?: string;
  expires_at?: string;
  conversation?: string;
  /** the question's own time; the stand-in's clock when left out */
  sent_at?: string;
}

export interface Call {
  method: string;
  /** the path with its query */
  path: string;
  headers: Record<string, string>;
  body: unknown;
}

/** What the dashboard sent to a question's resume link. */
export interface Reply {
  question: string;
  answers: AnswerEntry[];
  answered_by: By;
}

const HOST = 'http://inbox.test';
const DEFAULT_PAGE = 100;
const MOST_PAGE = 1000;
const DEFAULT_ITEMS: Item[] = [{ id: 'go', kind: 'yes_no', prompt: 'Go ahead?' }];

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

function refusal(status: number, message: string): Response {
  return json(status, { type: 'error', status, message });
}

function headersOf(init?: RequestInit): Record<string, string> {
  const headers: Record<string, string> = {};
  // a header's name is read in lower case, whatever case the caller wrote
  new Headers(init?.headers).forEach((value, name) => { headers[name.toLowerCase()] = value; });
  return headers;
}

export class StandIn {
  /** what `GET /api/inbox/config` says */
  auth = 'none';
  title = 'Inbox';

  /** every call that reached the dashboard, in order */
  readonly calls: Call[] = [];
  /** every reply that the dashboard sent to an engine, in order */
  readonly replies: Reply[] = [];
  /** the transcript audit store */
  readonly conversations: Array<{ conversation: Conversation; turns: Turn[] }> = [];

  private readonly rows = new Map<string, Row>();
  private readonly comments: InboxComment[] = [];
  private readonly streams = new Set<ReadableStreamDefaultController<Uint8Array>>();
  private readonly outcomes: Array<{ status: number; body: unknown }> = [];
  private readonly failures: Array<{ method: string; path: RegExp; status: number; message: string }> = [];
  private seq = 0;
  private ids = 0;
  private clock = Date.parse('2026-12-22T07:00:00.000Z');
  private down = false;

  /** The request helper of a shell whose engine reaches this dashboard. */
  readonly request: Shell['request'] = async (path, init) => {
    const url = new URL(path, HOST);
    const method = (init?.method ?? 'GET').toUpperCase();
    const headers = headersOf(init);
    let body: unknown = null;
    if (typeof init?.body === 'string') {
      try {
        body = JSON.parse(init.body);
      } catch {
        body = init.body;
      }
    }
    this.calls.push({ method, path: `${url.pathname}${url.search}`, headers, body });
    if (this.down) {
      throw new TypeError('Failed to fetch');
    }
    const planned = this.failures.findIndex(one => one.method === method && one.path.test(url.pathname));
    if (planned >= 0) {
      const [failure] = this.failures.splice(planned, 1);
      return refusal(failure.status, failure.message);
    }
    return this.route(method, url, headers, body, init?.signal ?? undefined);
  };

  // ── What a test plays ──

  /** A question arrives from the question topic. */
  ask(asked: Asked = {}): Row {
    const id = asked.id ?? this.nextId();
    const now = this.tick();
    const sent = asked.sent_at ?? now;
    const row: Row = {
      id,
      seq: this.nextSeq(),
      type: 'question',
      question_id: id,
      graph_id: asked.graph_id ?? 'contract-review',
      correlation_id: asked.correlation_id ?? `case-${id.slice(-4)}`,
      node: asked.node ?? 'ask',
      turn: asked.turn ?? null,
      topic: 'ask-person',
      summary: asked.summary ?? `Question ${id.slice(-4)}`,
      message: {
        spec: 'ask-person/1',
        type: 'question',
        id,
        time: sent,
        description: asked.description ?? 'A decision is needed',
        summary: asked.summary ?? `Question ${id.slice(-4)}`,
        ...(asked.details === undefined ? {} : { details: asked.details }),
        ...(asked.context === undefined ? {} : { context: asked.context }),
        items: asked.items ?? DEFAULT_ITEMS,
        screening: asked.screening ?? 'human',
        ...(asked.conversation === undefined ? {} : { conversation: asked.conversation }),
      },
      sent_at: sent,
      received_at: now,
      updated_at: now,
      state: 'open',
      screening: asked.screening ?? 'human',
      expires_at: asked.expires_at ?? null,
      assigned_to: null,
      pending_by: null,
      pending_at: null,
      answered_by: null,
      answered_at: null,
    };
    this.keep(row);
    return row;
  }

  /** The engine's answer message arrives from the notify topic: the question is answered. */
  answerArrives(questionId: string, by: By, answers: AnswerEntry[]): Row {
    const question = this.held(questionId);
    const now = this.tick();
    const id = this.nextId();
    const answer: Row = {
      ...this.blank(id, 'answer', now, question),
      question_id: questionId,
      topic: 'notify-person',
      message: { spec: 'ask-person/1', type: 'answer', id, time: now, question_id: questionId, answers, answered_by: by },
    };
    this.keep(answer);
    this.keep({
      ...question, seq: this.nextSeq(), state: 'answered', pending_by: null, pending_at: null,
      answered_by: by, answered_at: now, updated_at: now,
    });
    return answer;
  }

  /** A notification arrives from the notify topic. */
  notify(summary: string, details?: string, questionId?: string): Row {
    const question = questionId ? this.held(questionId) : undefined;
    const now = this.tick();
    const id = this.nextId();
    const row: Row = {
      ...this.blank(id, 'notification', now, question),
      question_id: questionId ?? null,
      topic: 'notify-person',
      summary,
      message: {
        spec: 'ask-person/1', type: 'notification', id, time: now, summary,
        ...(details === undefined ? {} : { details }),
        ...(questionId === undefined ? {} : { question_id: questionId }),
      },
    };
    this.keep(row);
    return row;
  }

  /** A comment that another gateway published arrives from the notify topic. */
  commentArrives(questionId: string, by: By, text: string, referTo?: string): InboxComment {
    return this.keepComment(questionId, by, text, referTo ?? null);
  }

  /** A question's time has passed while it was open. */
  expire(questionId: string): void {
    const question = this.held(questionId);
    this.keep({ ...question, seq: this.nextSeq(), state: 'expired', updated_at: this.tick() });
  }

  /** What the engine makes of the next reply; without a word, it accepts with 200. */
  engineSays(status: number, body: unknown = {}): void {
    this.outcomes.push({ status, body });
  }

  /** The next call of that method to a matching path is refused. */
  failNext(method: string, path: RegExp, status: number, message: string): void {
    this.failures.push({ method, path, status, message });
  }

  /** Every open stream ends, as when the application stops or a connection breaks. */
  dropStreams(): void {
    for (const stream of this.streams) {
      try {
        stream.close();
      } catch {
        // the page has left the stream already
      }
    }
    this.streams.clear();
  }

  /** The dashboard cannot be reached, or can again. */
  reachable(up: boolean): void {
    this.down = !up;
    if (!up) {
      this.dropStreams();
    }
  }

  /** The number of streams that pages hold open. */
  get openStreams(): number {
    return this.streams.size;
  }

  /** The row as the dashboard holds it. */
  row(id: string): Row {
    return this.held(id);
  }

  /** The highest change sequence so far. */
  get cursor(): number {
    return this.seq;
  }

  /** The calls of one method whose path, without its query, matches. */
  callsTo(method: string, path: RegExp): Call[] {
    return this.calls.filter(call => call.method === method && path.test(call.path.split('?')[0]));
  }

  // ── The record ──

  private nextId(): string {
    this.ids += 1;
    return this.ids.toString(16).padStart(32, '0');
  }

  private nextSeq(): number {
    this.seq += 1;
    return this.seq;
  }

  /** The stand-in's clock: a second later at every call. */
  private tick(): string {
    this.clock += 1000;
    return new Date(this.clock).toISOString();
  }

  private held(id: string): Row {
    const row = this.rows.get(id);
    if (!row) {
      throw new Error(`the stand-in holds no message ${id}`);
    }
    return row;
  }

  private blank(id: string, type: Row['type'], now: string, question?: Row): Row {
    return {
      id,
      seq: this.nextSeq(),
      type,
      question_id: null,
      graph_id: question?.graph_id ?? 'contract-review',
      correlation_id: question?.correlation_id ?? null,
      node: null,
      turn: null,
      topic: null,
      summary: null,
      message: {},
      sent_at: now,
      received_at: now,
      updated_at: now,
      state: null,
      screening: null,
      expires_at: null,
      assigned_to: null,
      pending_by: null,
      pending_at: null,
      answered_by: null,
      answered_at: null,
    };
  }

  private keep(row: Row): void {
    this.rows.set(row.id, row);
    this.tell('message', row);
  }

  private keepComment(questionId: string, by: By, text: string, referTo: string | null): InboxComment {
    const now = this.tick();
    const comment: InboxComment = {
      id: this.comments.length + 1,
      seq: this.nextSeq(),
      question_id: questionId,
      author: by.id,
      kind: by.kind,
      via: by.via,
      text,
      refer_to: referTo,
      created_at: now,
      received_at: now,
      message_id: this.nextId(),
    };
    this.comments.push(comment);
    this.tell('comment', comment);
    const question = this.rows.get(questionId);
    if (referTo && question) {
      this.keep({ ...question, seq: this.nextSeq(), assigned_to: referTo, updated_at: now });
    }
    return comment;
  }

  private tell(event: string, data: unknown): void {
    const bytes = new TextEncoder().encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
    for (const stream of this.streams) {
      stream.enqueue(bytes);
    }
  }

  // ── The calls ──

  private route(method: string, url: URL, headers: Record<string, string>, body: unknown, signal?: AbortSignal): Response {
    const path = url.pathname;
    const who = (headers['x-inbox-user'] ?? '').trim() || 'anonymous';
    const one = /^\/api\/inbox\/messages\/([^/]+)$/.exec(path);
    const answer = /^\/api\/inbox\/messages\/([^/]+)\/answer$/.exec(path);
    const comment = /^\/api\/inbox\/messages\/([^/]+)\/comments$/.exec(path);
    const transcript = /^\/api\/inbox\/transcripts\/([^/]+)$/.exec(path);

    if (method === 'GET' && path === '/api/inbox/config') {
      return json(200, { auth: this.auth, title: this.title });
    }
    if (method === 'GET' && path === '/api/inbox/messages') {
      return this.list(url.searchParams);
    }
    if (method === 'GET' && one) {
      return this.detail(one[1]);
    }
    if (method === 'GET' && path === '/api/inbox/events') {
      return this.stream(url.searchParams, headers, signal);
    }
    if (method === 'POST' && answer) {
      return this.answer(answer[1], who, body);
    }
    if (method === 'POST' && comment) {
      return this.comment(comment[1], who, body);
    }
    if (method === 'GET' && path === '/api/inbox/transcripts') {
      return this.transcripts(url.searchParams);
    }
    if (method === 'GET' && transcript) {
      const found = this.conversations.find(held => held.conversation.conversation === transcript[1]);
      return found
        ? json(200, found)
        : refusal(404, `conversation ${transcript[1]} is not in the audit store`);
    }
    return refusal(404, 'Resource not found');
  }

  private pageSize(parameters: URLSearchParams): number {
    const asked = parameters.get('limit');
    if (asked === null) {
      return DEFAULT_PAGE;
    }
    return Math.min(MOST_PAGE, Math.max(1, Number.parseInt(asked, 10) || 0));
  }

  private list(parameters: URLSearchParams): Response {
    const limit = this.pageSize(parameters);
    const since = parameters.get('since');
    if (since !== null) {
      if (parameters.has('before')) {
        return refusal(400, 'since and before cannot be given together');
      }
      return this.replay(Number(since), limit);
    }
    const state = parameters.get('state');
    const type = parameters.get('type');
    const assignedTo = parameters.get('assigned_to');
    const search = (parameters.get('q') ?? '').trim().toLowerCase();
    const [beforeTime, beforeId] = (parameters.get('before') ?? '').split(',');
    const matching = [...this.rows.values()]
      .filter(row => (state === null || row.state === state)
        && (type === null || row.type === type)
        && (assignedTo === null || row.assigned_to === assignedTo)
        && (search === '' || [row.summary, row.message.description, row.graph_id, row.correlation_id]
          .some(text => typeof text === 'string' && text.toLowerCase().includes(search)))
        && (!beforeTime || row.sent_at < beforeTime
          || (beforeId !== undefined && row.sent_at === beforeTime && row.id < beforeId)))
      .sort((a, b) => b.sent_at.localeCompare(a.sent_at) || b.id.localeCompare(a.id));
    const messages = matching.slice(0, limit);
    const last = messages[messages.length - 1];
    return json(200, {
      messages,
      next: last ? `${last.sent_at},${last.id}` : null,
      more: messages.length === limit,
    });
  }

  private replay(since: number, limit: number): Response {
    const changes = [
      ...[...this.rows.values()].map(row => ({ seq: row.seq, row, comment: null as InboxComment | null })),
      ...this.comments.map(comment => ({ seq: comment.seq, row: null as Row | null, comment })),
    ].filter(change => change.seq > since).sort((a, b) => a.seq - b.seq).slice(0, limit);
    return json(200, {
      messages: changes.flatMap(change => (change.row ? [change.row] : [])),
      comments: changes.flatMap(change => (change.comment ? [change.comment] : [])),
      next: changes.length > 0 ? changes[changes.length - 1].seq : since,
      more: changes.length === limit,
    });
  }

  private detail(id: string): Response {
    const message = this.rows.get(id);
    if (!message) {
      return refusal(404, `message ${id} is not in the inbox`);
    }
    if (message.type !== 'question') {
      return json(200, { message, answer: null, comments: [], notifications: [] });
    }
    const oldestFirst = (a: Row, b: Row) => a.sent_at.localeCompare(b.sent_at) || a.id.localeCompare(b.id);
    const related = [...this.rows.values()].filter(row => row.question_id === id).sort(oldestFirst);
    return json(200, {
      message,
      answer: related.find(row => row.type === 'answer') ?? null,
      comments: this.comments.filter(held => held.question_id === id),
      notifications: related.filter(row => row.type === 'notification'),
    });
  }

  private stream(parameters: URLSearchParams, headers: Record<string, string>, signal?: AbortSignal): Response {
    // the header wins when a request carries both
    const named = headers['last-event-id'] ?? parameters.get('since');
    const cursor = named === undefined || named === null ? null : Number(named);
    const encoder = new TextEncoder();
    const frame = (event: string, data: unknown) =>
      encoder.encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
    let held: ReadableStreamDefaultController<Uint8Array> | null = null;
    const body = new ReadableStream<Uint8Array>({
      start: controller => {
        held = controller;
        controller.enqueue(frame('ready', { seq: cursor ?? this.seq }));
        if (cursor !== null) {
          // first every change after the cursor, oldest change first
          const changes = [
            ...[...this.rows.values()].map(row => ({ seq: row.seq, event: 'message', data: row as unknown })),
            ...this.comments.map(comment => ({ seq: comment.seq, event: 'comment', data: comment as unknown })),
          ].filter(change => change.seq > cursor).sort((a, b) => a.seq - b.seq);
          changes.forEach(change => controller.enqueue(frame(change.event, change.data)));
        }
        this.streams.add(controller);
      },
      cancel: () => {
        if (held) {
          this.streams.delete(held);
        }
      },
    });
    signal?.addEventListener('abort', () => {
      if (held && this.streams.delete(held)) {
        try {
          held.error(new DOMException('The page left the stream', 'AbortError'));
        } catch {
          // the stream ended before the page left it
        }
      }
    }, { once: true });
    return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
  }

  private answer(id: string, who: string, body: unknown): Response {
    const answers = (body as { answers?: unknown } | null)?.answers;
    if (!Array.isArray(answers) || answers.length === 0
      || answers.some(entry => entry === null || typeof entry !== 'object' || Array.isArray(entry))) {
      return refusal(400, 'answers must be a list of answers that is not empty');
    }
    const row = this.rows.get(id);
    if (!row) {
      return refusal(404, `message ${id} is not in the inbox`);
    }
    if (row.type !== 'question') {
      return refusal(409, `message ${id} is no question - nothing to answer`);
    }
    if (row.state === 'answered') {
      return refusal(409, 'the question is answered');
    }
    if (row.state === 'pending') {
      return refusal(409, 'an answer to the question is pending');
    }
    if (row.state === 'expired') {
      return refusal(410, 'the question has expired');
    }
    const now = this.tick();
    let shown: Row = { ...row, seq: this.nextSeq(), state: 'pending', pending_by: who, pending_at: now, updated_at: now };
    this.keep(shown);
    this.replies.push({
      question: id,
      answers: answers as AnswerEntry[],
      answered_by: { kind: 'human', id: who, via: 'inbox-dashboard' },
    });
    const outcome = this.outcomes.shift() ?? { status: 200, body: {} };
    if (outcome.status < 200 || outcome.status >= 300) {
      shown = { ...shown, seq: this.nextSeq(), state: 'open', pending_by: null, pending_at: null, updated_at: this.tick() };
      this.keep(shown);
    }
    return json(200, { message: shown, outcome });
  }

  private comment(id: string, who: string, body: unknown): Response {
    const { text, refer_to: referTo } = (body ?? {}) as { text?: unknown; refer_to?: unknown };
    if (typeof text !== 'string' || text.trim() === '') {
      return refusal(400, 'text must be a comment that says something');
    }
    const question = this.rows.get(id);
    if (!question || question.type !== 'question') {
      return refusal(404, `question ${id} is not in the inbox`);
    }
    const kept = this.keepComment(
      id, { kind: 'human', id: who, via: 'inbox-dashboard' }, text,
      typeof referTo === 'string' && referTo.trim() ? referTo.trim() : null,
    );
    return json(201, { comment: kept, message: this.held(id) });
  }

  private transcripts(parameters: URLSearchParams): Response {
    const correlationId = parameters.get('correlation_id');
    const graphId = parameters.get('graph_id');
    const before = parameters.get('before');
    const limit = Math.min(200, Math.max(1, Number.parseInt(parameters.get('limit') ?? '50', 10) || 0));
    const matching = this.conversations
      .map(held => held.conversation)
      .filter(one => (correlationId === null || one.correlation_id === correlationId)
        && (graphId === null || one.graph_id === graphId)
        && (before === null || (one.started_at ?? '') < before))
      .sort((a, b) => (b.started_at ?? '').localeCompare(a.started_at ?? ''));
    const conversations = matching.slice(0, limit).map(({ system: _system, tools: _tools, ...listed }) => listed);
    const last = conversations[conversations.length - 1];
    return json(200, { conversations, next: last?.started_at ?? null, more: conversations.length === limit });
  }
}
