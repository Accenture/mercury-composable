import type { Shell } from '../../shell/api';
import type {
  AnswerEntry, Answered, Commented, ConversationPage, Detail, InboxComment, InboxConfig, Page, Replay, Row,
  Transcript,
} from './types';

/** The API's folder on the server that serves the page. */
export const INBOX_API = '/api/inbox';

/** A call that the dashboard refused, or that did not reach it (status 0). */
export class InboxError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = 'InboxError';
    this.status = status;
  }
}

/** The parameters of the list. The page size is the API's own unless given. */
export interface ListQuery {
  state?: string;
  type?: string;
  assignedTo?: string;
  q?: string;
  limit?: number;
  before?: string;
}

export interface TranscriptQuery {
  correlationId?: string;
  graphId?: string;
  before?: string;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function textOrNull(value: unknown): string | null {
  return typeof value === 'string' ? value : null;
}

/**
 * Reads a row. A row without an id, a sequence or a type is no row; any other field of the
 * wrong type is read as absent, so that a reply of another version never breaks the page.
 */
export function readRow(value: unknown): Row | null {
  if (!isRecord(value) || typeof value.id !== 'string' || typeof value.seq !== 'number'
    || (value.type !== 'question' && value.type !== 'answer' && value.type !== 'notification')) {
    return null;
  }
  const by = isRecord(value.answered_by) ? value.answered_by : null;
  const state = value.state;
  return {
    id: value.id,
    seq: value.seq,
    type: value.type,
    question_id: textOrNull(value.question_id),
    graph_id: textOrNull(value.graph_id),
    correlation_id: textOrNull(value.correlation_id),
    node: textOrNull(value.node),
    turn: typeof value.turn === 'number' ? value.turn : null,
    topic: textOrNull(value.topic),
    summary: textOrNull(value.summary),
    message: isRecord(value.message) ? value.message : {},
    sent_at: textOrNull(value.sent_at) ?? '',
    received_at: textOrNull(value.received_at) ?? '',
    updated_at: textOrNull(value.updated_at) ?? '',
    state: state === 'open' || state === 'pending' || state === 'answered' || state === 'expired' ? state : null,
    screening: textOrNull(value.screening),
    expires_at: textOrNull(value.expires_at),
    assigned_to: textOrNull(value.assigned_to),
    pending_by: textOrNull(value.pending_by),
    pending_at: textOrNull(value.pending_at),
    answered_by: by === null ? null : {
      kind: textOrNull(by.kind) ?? 'unknown', id: textOrNull(by.id) ?? 'unknown', via: textOrNull(by.via) ?? 'unknown',
    },
    answered_at: textOrNull(value.answered_at),
  };
}

/** Reads a comment; one without its number, its sequence or its question is no comment. */
export function readComment(value: unknown): InboxComment | null {
  if (!isRecord(value) || typeof value.id !== 'number' || typeof value.seq !== 'number'
    || typeof value.question_id !== 'string') {
    return null;
  }
  return {
    id: value.id,
    seq: value.seq,
    question_id: value.question_id,
    author: textOrNull(value.author) ?? 'unknown',
    kind: textOrNull(value.kind) ?? 'unknown',
    via: textOrNull(value.via) ?? 'unknown',
    text: textOrNull(value.text) ?? '',
    refer_to: textOrNull(value.refer_to),
    created_at: textOrNull(value.created_at) ?? '',
    received_at: textOrNull(value.received_at) ?? '',
    message_id: textOrNull(value.message_id),
  };
}

function rows(value: unknown): Row[] {
  return Array.isArray(value) ? value.map(readRow).filter((row): row is Row => row !== null) : [];
}

function comments(value: unknown): InboxComment[] {
  return Array.isArray(value)
    ? value.map(readComment).filter((comment): comment is InboxComment => comment !== null)
    : [];
}

function query(parameters: Record<string, string | number | undefined>): string {
  const search = new URLSearchParams();
  for (const [name, value] of Object.entries(parameters)) {
    if (value !== undefined && value !== '') {
      search.set(name, String(value));
    }
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

/** The calls of the Inbox Dashboard API, as the module makes them. */
export interface InboxClient {
  config(): Promise<InboxConfig>;
  list(parameters?: ListQuery): Promise<Page>;
  /**
   * The rows that changed after a cursor, oldest change first, a page at a time. The reply's
   * comments are left out: a question's comments are read with the question.
   */
  replay(since: number): Promise<Replay>;
  message(id: string): Promise<Detail>;
  answer(id: string, answers: AnswerEntry[]): Promise<Answered>;
  comment(id: string, text: string, referTo?: string): Promise<Commented>;
  transcripts(parameters?: TranscriptQuery): Promise<ConversationPage>;
  transcript(conversation: string): Promise<Transcript>;
}

/**
 * The client over the shell's request helper. `headers` is read for every call: it names who
 * is at the page while the dashboard asks nobody to sign in.
 */
export function makeClient(request: Shell['request'], headers: () => Record<string, string>): InboxClient {
  async function call(path: string, body?: unknown): Promise<Record<string, unknown>> {
    let response: Response;
    try {
      response = await request(`${INBOX_API}${path}`, {
        method: body === undefined ? 'GET' : 'POST',
        headers: {
          Accept: 'application/json',
          ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
          ...headers(),
        },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      });
    } catch {
      throw new InboxError(0, 'the inbox could not be reached');
    }
    let reply: unknown = null;
    try {
      reply = await response.json();
    } catch {
      // a reply that is no JSON is told by its status alone
    }
    if (!response.ok) {
      const said = isRecord(reply) && typeof reply.message === 'string' ? reply.message : '';
      throw new InboxError(response.status, said || `the inbox answered ${response.status}`);
    }
    if (!isRecord(reply)) {
      throw new InboxError(response.status, 'the inbox gave an answer that cannot be read');
    }
    return reply;
  }

  function detail(reply: Record<string, unknown>): Detail {
    const message = readRow(reply.message);
    if (message === null) {
      throw new InboxError(200, 'the inbox gave an answer that cannot be read');
    }
    return {
      message,
      answer: readRow(reply.answer),
      comments: comments(reply.comments),
      notifications: rows(reply.notifications),
    };
  }

  return {
    async config() {
      const reply = await call('/config');
      return {
        auth: typeof reply.auth === 'string' ? reply.auth : 'none',
        title: typeof reply.title === 'string' && reply.title.trim() ? reply.title.trim() : 'Inbox',
      };
    },

    async list(parameters = {}) {
      const reply = await call(`/messages${query({
        state: parameters.state,
        type: parameters.type,
        assigned_to: parameters.assignedTo,
        q: parameters.q,
        limit: parameters.limit,
        before: parameters.before,
      })}`);
      return { messages: rows(reply.messages), next: textOrNull(reply.next), more: reply.more === true };
    },

    async replay(since) {
      const reply = await call(`/messages${query({ since })}`);
      return {
        messages: rows(reply.messages),
        // a reply without a cursor continues nowhere
        next: typeof reply.next === 'number' ? reply.next : since,
        more: reply.more === true,
      };
    },

    async message(id) {
      return detail(await call(`/messages/${encodeURIComponent(id)}`));
    },

    async answer(id, answers) {
      const reply = await call(`/messages/${encodeURIComponent(id)}/answer`, { answers });
      const message = readRow(reply.message);
      const outcome = isRecord(reply.outcome) ? reply.outcome : {};
      if (message === null || typeof outcome.status !== 'number') {
        throw new InboxError(200, 'the inbox gave an answer that cannot be read');
      }
      return { message, outcome: { status: outcome.status, body: outcome.body ?? null } };
    },

    async comment(id, text, referTo) {
      const reply = await call(`/messages/${encodeURIComponent(id)}/comments`, {
        text, ...(referTo ? { refer_to: referTo } : {}),
      });
      const comment = readComment(reply.comment);
      const message = readRow(reply.message);
      if (comment === null || message === null) {
        throw new InboxError(201, 'the inbox gave an answer that cannot be read');
      }
      return { comment, message };
    },

    async transcripts(parameters = {}) {
      const reply = await call(`/transcripts${query({
        correlation_id: parameters.correlationId,
        graph_id: parameters.graphId,
        before: parameters.before,
      })}`);
      const conversations = Array.isArray(reply.conversations)
        ? reply.conversations.filter((one): one is Transcript['conversation'] =>
          isRecord(one) && typeof one.conversation === 'string')
        : [];
      return { conversations, next: textOrNull(reply.next), more: reply.more === true };
    },

    async transcript(conversation) {
      const reply = await call(`/transcripts/${encodeURIComponent(conversation)}`);
      if (!isRecord(reply.conversation) || typeof reply.conversation.conversation !== 'string') {
        throw new InboxError(200, 'the inbox gave an answer that cannot be read');
      }
      return {
        conversation: reply.conversation as unknown as Transcript['conversation'],
        turns: Array.isArray(reply.turns)
          ? reply.turns.filter((turn): turn is Transcript['turns'][number] => isRecord(turn) && typeof turn.turn === 'number')
          : [],
      };
    },
  };
}
