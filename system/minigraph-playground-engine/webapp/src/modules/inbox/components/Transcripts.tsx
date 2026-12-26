import { useEffect, useState, type FormEvent } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { InboxError } from '../client';
import { useInbox } from '../InboxContext';
import { shortTime } from '../model';
import { TRANSCRIPTS_ROUTE, transcriptRoute } from '../routes';
import type { Conversation, Transcript } from '../types';
import styles from '../inbox.module.css';

function said(error: unknown): string {
  return error instanceof InboxError ? error.message : 'the inbox could not be reached';
}

function tokens(conversation: { input_tokens: number | null; output_tokens: number | null }): string {
  return `${(conversation.input_tokens ?? 0) + (conversation.output_tokens ?? 0)} tokens`;
}

function Json({ value }: { value: unknown }) {
  return <pre className={styles.code}>{JSON.stringify(value, null, 2)}</pre>;
}

interface Listing {
  /** the filters that were asked */
  key: string;
  conversations: Conversation[];
  next: string | null;
  more: boolean;
}

/**
 * The conversations of the transcript audit store, newest first: those of one case when the
 * address names a correlation id, as the link of a question does.
 */
export function Transcripts() {
  const { client } = useInbox();
  const [parameters, setParameters] = useSearchParams();
  const correlationId = parameters.get('correlation_id') ?? '';
  const graphId = parameters.get('graph_id') ?? '';
  const key = `${correlationId}|${graphId}`;
  const [fields, setFields] = useState({ key, correlationId, graphId });
  const [listing, setListing] = useState<Listing | null>(null);
  const [loading, setLoading] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  // an address that changed under the form - the link of a question, or the browser's Back
  if (fields.key !== key) {
    setFields({ key, correlationId, graphId });
  }

  useEffect(() => {
    let left = false;
    setLoading(true);
    setProblem(null);
    client.transcripts({ correlationId, graphId }).then(
      page => {
        if (!left) {
          setListing({ key, ...page });
        }
      },
      (error: unknown) => {
        if (!left) {
          setProblem(said(error));
        }
      },
    ).finally(() => {
      if (!left) {
        setLoading(false);
      }
    });
    return () => { left = true; };
  }, [client, key, correlationId, graphId]);

  const shown = listing?.key === key ? listing : null;

  const older = () => {
    if (!shown?.next) {
      return;
    }
    setLoading(true);
    client.transcripts({ correlationId, graphId, before: shown.next }).then(
      page => setListing(held => (held?.key === key
        ? { key, conversations: [...held.conversations, ...page.conversations], next: page.next, more: page.more }
        : held)),
      (error: unknown) => setProblem(said(error)),
    ).finally(() => setLoading(false));
  };

  const ask = (event: FormEvent) => {
    event.preventDefault();
    const asked = new URLSearchParams();
    if (fields.correlationId.trim()) {
      asked.set('correlation_id', fields.correlationId.trim());
    }
    if (fields.graphId.trim()) {
      asked.set('graph_id', fields.graphId.trim());
    }
    setParameters(asked);
  };

  return (
    <section aria-label="Transcripts">
      <form className={styles.filters} onSubmit={ask}>
        <input
          type="text"
          className={styles.input}
          value={fields.correlationId}
          placeholder="Correlation id"
          aria-label="Correlation id"
          onChange={event => setFields(held => ({ ...held, correlationId: event.target.value }))}
        />
        <input
          type="text"
          className={styles.input}
          value={fields.graphId}
          placeholder="Graph"
          aria-label="Graph"
          onChange={event => setFields(held => ({ ...held, graphId: event.target.value }))}
        />
        <button type="submit" className={styles.button}>Show</button>
      </form>

      {problem && <p className={styles.problem} role="alert">The transcripts could not be read: {problem}.</p>}
      {shown === null && !problem && <p className={styles.quiet}>Loading…</p>}
      {shown !== null && shown.conversations.length === 0 && (
        <p className={styles.quiet}>No conversation matches.</p>
      )}

      {shown !== null && shown.conversations.length > 0 && (
        <ul className={styles.list}>
          {shown.conversations.map(one => (
            <li key={one.conversation}>
              <Link to={transcriptRoute(one.conversation)} className={styles.row}>
                <span className={styles.rowTitle}>
                  {one.graph_id ?? 'a direct call'}{one.node ? ` · ${one.node}` : ''}
                </span>
                <span className={styles.rowMeta}>
                  {one.correlation_id ?? 'no correlation id'} · {one.model ?? 'no model'} · {one.status ?? ''}
                  {' · '}{one.turns ?? 0} turn(s) · {tokens(one)} · started {shortTime(one.started_at)}
                </span>
              </Link>
            </li>
          ))}
        </ul>
      )}

      {shown?.more && (
        <div className={styles.more}>
          <button type="button" className={styles.button} disabled={loading} onClick={older}>
            {loading ? 'Loading…' : 'Show older conversations'}
          </button>
        </div>
      )}
    </section>
  );
}

/** One conversation with its turns, as the model exchanged them. */
export function TranscriptView() {
  const { conversation = '' } = useParams();
  const { client } = useInbox();
  const [held, setHeld] = useState<{ conversation: string; transcript: Transcript } | null>(null);
  const [problem, setProblem] = useState<{ conversation: string; status: number; message: string } | null>(null);

  useEffect(() => {
    let left = false;
    client.transcript(conversation).then(
      transcript => {
        if (!left) {
          setHeld({ conversation, transcript });
        }
      },
      (error: unknown) => {
        if (!left) {
          setProblem({ conversation, status: error instanceof InboxError ? error.status : 0, message: said(error) });
        }
      },
    );
    return () => { left = true; };
  }, [client, conversation]);

  const back = <p><Link className={styles.link} to={TRANSCRIPTS_ROUTE}>← The transcripts</Link></p>;
  const failed = problem?.conversation === conversation ? problem : null;
  const transcript = held?.conversation === conversation ? held.transcript : null;

  if (failed) {
    return (
      <div>
        {back}
        <p className={styles.problem} role="alert">
          {failed.status === 404
            ? 'The audit store holds no such conversation.'
            : `The conversation could not be read: ${failed.message}.`}
        </p>
      </div>
    );
  }
  if (transcript === null) {
    return <div>{back}<p className={styles.quiet}>Loading…</p></div>;
  }

  const one = transcript.conversation;
  return (
    <div>
      {back}
      <article className={styles.card}>
        <h2 className={styles.cardTitle}>{one.graph_id ?? 'a direct call'}{one.node ? ` · ${one.node}` : ''}</h2>
        <p className={styles.rowMeta}>
          <code>{one.conversation}</code> · {one.correlation_id ?? 'no correlation id'} · {one.model ?? 'no model'}
          {' · '}{one.status ?? ''} · {one.turns ?? 0} turn(s) · {tokens(one)} · started {shortTime(one.started_at)}
        </p>
        {typeof one.system === 'string' && one.system !== '' && (
          <details className={styles.details}>
            <summary>The system prompt</summary>
            <pre className={styles.code}>{one.system}</pre>
          </details>
        )}
        {one.tools !== undefined && one.tools !== null && (
          <details className={styles.details}>
            <summary>The tools</summary>
            <Json value={one.tools} />
          </details>
        )}
      </article>

      {transcript.turns.map(turn => (
        <article key={turn.turn} className={styles.card} aria-label={`Turn ${turn.turn}`}>
          <h3 className={styles.heading}>Turn {turn.turn}</h3>
          <p className={styles.rowMeta}>
            {turn.status ?? ''}{turn.stop_reason ? ` · ${turn.stop_reason}` : ''}
            {' · '}{turn.input_tokens ?? 0}+{turn.output_tokens ?? 0} tokens · {shortTime(turn.started_at)}
            {turn.trace_id ? ` · trace ${turn.trace_id}` : ''}
          </p>
          <details className={styles.details} open>
            <summary>What the model was told</summary>
            <Json value={turn.request} />
          </details>
          <details className={styles.details} open>
            <summary>What the model said</summary>
            <Json value={turn.response} />
          </details>
          {turn.calls !== null && turn.calls !== undefined && (
            <details className={styles.details}>
              <summary>The tool calls</summary>
              <Json value={turn.calls} />
            </details>
          )}
        </article>
      ))}
    </div>
  );
}
