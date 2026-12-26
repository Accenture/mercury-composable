/**
 * The module's routes. `/inbox` is the route of the module's entry in `module.ts`; the shell
 * mounts the module there and below, and a test holds the two equal.
 */
export const INBOX_ROUTE = '/inbox';
export const HISTORY_ROUTE = `${INBOX_ROUTE}/history`;
export const TRANSCRIPTS_ROUTE = `${INBOX_ROUTE}/transcripts`;

export function messageRoute(id: string): string {
  return `${INBOX_ROUTE}/messages/${encodeURIComponent(id)}`;
}

export function transcriptRoute(conversation: string): string {
  return `${TRANSCRIPTS_ROUTE}/${encodeURIComponent(conversation)}`;
}

/** The transcripts of one case: the conversations of its correlation id. */
export function caseTranscriptsRoute(correlationId: string): string {
  return `${TRANSCRIPTS_ROUTE}?correlation_id=${encodeURIComponent(correlationId)}`;
}
