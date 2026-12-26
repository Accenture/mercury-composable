import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { InboxError } from '../client';
import { useInbox } from '../InboxContext';
import { plain, shortTime, whoAnswered } from '../model';
import { INBOX_ROUTE, messageRoute } from '../routes';
import type { Row } from '../types';
import Question from './Question';
import styles from '../inbox.module.css';

type Reading =
  | { id: string; kind: 'loading' }
  | { id: string; kind: 'loaded' }
  | { id: string; kind: 'failed'; status: number; message: string };

/** Of several answer messages for one question the earlier one stands, by its time and then its id. */
function standingAnswer(rows: Iterable<Row>, questionId: string): Row | null {
  let standing: Row | null = null;
  for (const row of rows) {
    if (row.type === 'answer' && row.question_id === questionId
      && (standing === null || row.sent_at < standing.sent_at
        || (row.sent_at === standing.sent_at && row.id < standing.id))) {
      standing = row;
    }
  }
  return standing;
}

/**
 * One message with what belongs to it. The call reads it once; from then on the stream keeps
 * it current - the row as it changes, the answer, a comment of any gateway, a notification.
 */
export default function MessageView() {
  const { id = '' } = useParams();
  const inbox = useInbox();
  const { client, ready, takeRows, takeComments, read } = inbox;
  const [reading, setReading] = useState<Reading>({ id, kind: 'loading' });
  const [round, setRound] = useState(0);

  useEffect(() => {
    if (!ready) {
      return undefined;
    }
    let left = false;
    client.message(id).then(
      detail => {
        if (left) {
          return;
        }
        takeRows([detail.message, ...(detail.answer ? [detail.answer] : []), ...detail.notifications]);
        takeComments(detail.comments);
        read([detail.message.id, ...detail.notifications.map(one => one.id)]);
        setReading({ id, kind: 'loaded' });
      },
      (error: unknown) => {
        if (!left) {
          setReading({
            id,
            kind: 'failed',
            status: error instanceof InboxError ? error.status : 0,
            message: error instanceof InboxError ? error.message : 'the inbox could not be reached',
          });
        }
      },
    );
    return () => { left = true; };
    // the calls of the inbox keep their identity for the module's life
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id, ready, round, client]);

  const row = inbox.rows.get(id);
  const state = reading.id === id ? reading : { id, kind: 'loading' as const };

  // what follows a question while it is open on the page is read as it is shown
  const followed = [...inbox.rows.values()]
    .filter(one => one.type === 'notification' && one.question_id === id)
    .sort((a, b) => a.sent_at.localeCompare(b.sent_at) || a.id.localeCompare(b.id));
  const followedIds = followed.map(one => one.id).join(',');
  const shown = state.kind === 'loaded';
  useEffect(() => {
    if (shown && followedIds !== '') {
      read(followedIds.split(','));
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [shown, followedIds]);
  const back = <p><Link className={styles.link} to={INBOX_ROUTE}>← The inbox</Link></p>;

  if (state.kind === 'failed' && !row) {
    return (
      <div>
        {back}
        <div className={styles.problem} role="alert">
          <p>{state.status === 404 ? 'The inbox holds no such message.' : `The message could not be read: ${state.message}.`}</p>
          {state.status !== 404 && (
            <button type="button" className={styles.button} onClick={() => setRound(count => count + 1)}>Try again</button>
          )}
        </div>
      </div>
    );
  }
  if (!row) {
    // a row that a list has read is shown at once, and what belongs to it follows
    return <div>{back}<p className={styles.quiet}>{ready ? 'Loading…' : 'Connecting to the inbox…'}</p></div>;
  }

  if (row.type === 'question') {
    return (
      <div>
        {back}
        <Question
          key={row.id}
          row={row}
          answer={standingAnswer(inbox.rows.values(), id)}
          comments={inbox.comments.get(id) ?? []}
          notifications={followed}
          onReadAgain={() => setRound(count => count + 1)}
        />
      </div>
    );
  }

  // an answer or a notification on its own page: what it says, and the way to its question
  const answers = Array.isArray(row.message.answers) ? row.message.answers : [];
  const by = whoAnswered(row);
  return (
    <div>
      {back}
      <article className={styles.card}>
        <h2 className={styles.cardTitle}>
          {row.type === 'answer' ? 'An answer' : row.summary ?? 'A notification'}
        </h2>
        <p className={styles.rowMeta}>
          {row.graph_id ?? 'no graph'} · {row.correlation_id ?? 'no correlation id'} · {shortTime(row.sent_at)}
          {by && ` · by ${by.id} (${by.kind}) through ${by.via}`}
        </p>
        {typeof row.message.details === 'string' && <p className={styles.text}>{row.message.details}</p>}
        {answers.length > 0 && (
          <dl className={styles.answers}>
            {answers.map(entry => (
              <div key={entry.id} className={styles.fact}>
                <dt>{entry.id}</dt>
                <dd>{plain(entry.value)}{entry.note && <span className={styles.rowMeta}> · {entry.note}</span>}</dd>
              </div>
            ))}
          </dl>
        )}
        {row.question_id && (
          <p className={styles.section}>
            <Link className={styles.link} to={messageRoute(row.question_id)}>The question it belongs to</Link>
          </p>
        )}
      </article>
    </div>
  );
}
