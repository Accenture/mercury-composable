/**
 * What the Inbox Dashboard API carries (`docs/guides/inbox-dashboard-api.md`). A field without
 * a value is `null` in a reply and is not left out.
 */

export type MessageType = 'question' | 'answer' | 'notification';
export type QuestionState = 'open' | 'pending' | 'answered' | 'expired';

/** One option of a `choice` item. */
export interface ItemOption {
  value: string;
  label: string;
}

/** One thing to answer: `yes_no`, `choice` or `text`. */
export interface Item {
  id: string;
  kind: string;
  prompt: string;
  options?: ItemOption[];
  /** facts of the item itself */
  context?: Record<string, unknown>;
}

/** One answer of a reply. */
export interface AnswerEntry {
  id: string;
  value: unknown;
  note?: string;
}

/** Who answered or commented: a statement of the gateway that published it. */
export interface By {
  kind: string;
  id: string;
  via: string;
}

/** A message of the protocol as the inbox received it, without its resume link. */
export interface ProtocolMessage {
  description?: string;
  summary?: string;
  details?: string;
  items?: Item[];
  /** facts that the author wants shown with the question */
  context?: Record<string, unknown>;
  conversation?: string;
  answers?: AnswerEntry[];
  answered_by?: By;
  [field: string]: unknown;
}

/** A message as one row of the inbox. */
export interface Row {
  id: string;
  /** the change sequence, new at every change of the row */
  seq: number;
  type: MessageType;
  question_id: string | null;
  graph_id: string | null;
  correlation_id: string | null;
  node: string | null;
  turn: number | null;
  topic: string | null;
  summary: string | null;
  message: ProtocolMessage;
  sent_at: string;
  received_at: string;
  updated_at: string;
  state: QuestionState | null;
  screening: string | null;
  expires_at: string | null;
  assigned_to: string | null;
  pending_by: string | null;
  pending_at: string | null;
  answered_by: By | null;
  answered_at: string | null;
}

/** A note on a question, by a person or an agent, written in any gateway. */
export interface InboxComment {
  /** the comment's number in this inbox */
  id: number;
  seq: number;
  question_id: string;
  author: string;
  kind: string;
  via: string;
  text: string;
  refer_to: string | null;
  created_at: string;
  received_at: string;
  message_id: string | null;
}

/** `GET /api/inbox/config`: what a page needs before it signs a person in. */
export interface InboxConfig {
  auth: string;
  title: string;
}

/** A page of the list. */
export interface Page {
  messages: Row[];
  next: string | null;
  more: boolean;
}

/** A page of the replay: the rows that changed after a cursor, oldest change first. */
export interface Replay {
  messages: Row[];
  /** the cursor to continue from */
  next: number;
  more: boolean;
}

/** One message with what belongs to it. */
export interface Detail {
  message: Row;
  answer: Row | null;
  comments: InboxComment[];
  notifications: Row[];
}

/** The status and the body of the engine's answer to a reply. */
export interface Outcome {
  status: number;
  body: unknown;
}

export interface Answered {
  message: Row;
  outcome: Outcome;
}

export interface Commented {
  comment: InboxComment;
  message: Row;
}

/** A conversation of the transcript audit store. */
export interface Conversation {
  conversation: string;
  correlation_id: string | null;
  graph_id: string | null;
  node: string | null;
  model: string | null;
  status: string | null;
  turns: number | null;
  started_at: string | null;
  input_tokens: number | null;
  output_tokens: number | null;
  system?: string | null;
  tools?: unknown;
}

/** One turn of a conversation, as the model exchanged it. */
export interface Turn {
  turn: number;
  status: string | null;
  stop_reason: string | null;
  started_at: string | null;
  input_tokens: number | null;
  output_tokens: number | null;
  trace_id: string | null;
  request: unknown;
  response: unknown;
  calls: unknown;
}

export interface ConversationPage {
  conversations: Conversation[];
  next: string | null;
  more: boolean;
}

export interface Transcript {
  conversation: Conversation;
  turns: Turn[];
}
