import { useState } from 'react';
import { Link } from 'react-router';
import { NAME_MAX } from '../identity';
import { useInbox } from '../InboxContext';
import { historyRows, isWaiting, shortTime, whoAnswered } from '../model';
import { messageRoute } from '../routes';
import { isUnread } from '../unread';
import { useListWindow, useSettled } from '../useListWindow';
import type { Row } from '../types';
import { SEARCH_PAUSE_MS } from './Waiting';
import styles from '../inbox.module.css';

/** What a row of the history says first. An answer has no summary of its own: it names its question's. */
function titleOf(row: Row, rows: ReadonlyMap<string, Row>): string {
  if (row.type !== 'answer') {
    return row.summary ?? (row.type === 'question' ? 'A question' : 'A notification');
  }
  const question = row.question_id ? rows.get(row.question_id) : undefined;
  const by = whoAnswered(row);
  return `An answer${by ? ` by ${by.id}` : ''}${question?.summary ? ` to: ${question.summary}` : ''}`;
}

/** Every question, answer and notification, newest first, with the inbox's text search. */
export default function History() {
  const inbox = useInbox();
  const [text, setText] = useState('');
  const search = useSettled(text, SEARCH_PAUSE_MS).trim();
  const reading = useListWindow(`history|${search}`, search ? { q: search } : {});
  const window = reading.window;
  const history = window ? historyRows(inbox.rows.values(), search, window) : [];

  return (
    <section aria-label="History">
      <div className={styles.filters}>
        <input
          type="search"
          className={styles.input}
          value={text}
          maxLength={NAME_MAX}
          placeholder="Search the summary, the description, the graph or the correlation id"
          aria-label="Search"
          onChange={event => setText(event.target.value)}
        />
        <button type="button" className={styles.button} onClick={inbox.readAll}>Mark everything as read</button>
      </div>

      {reading.problem && (
        <div className={styles.problem} role="alert">
          <p>The history could not be read: {reading.problem}.</p>
          <button type="button" className={styles.button} onClick={reading.again}>Try again</button>
        </div>
      )}

      {window === undefined && !reading.problem && (
        <p className={styles.quiet}>{inbox.ready ? 'Loading…' : 'Connecting to the inbox…'}</p>
      )}

      {window !== undefined && history.length === 0 && (
        <p className={styles.quiet}>{search ? 'Nothing matches.' : 'The inbox holds no message yet.'}</p>
      )}

      {history.length > 0 && (
        <ul className={styles.list}>
          {history.map(row => {
            const unread = (isWaiting(row) || row.type === 'notification') && isUnread(row, inbox.seen);
            // an answer and a notification open the question that they belong to
            const target = row.type === 'question' ? row.id : row.question_id ?? row.id;
            return (
              <li key={row.id}>
                <Link to={messageRoute(target)} className={styles.row} data-unread={unread || undefined}>
                  <span className={styles.rowTitle}>
                    {unread && <span className={styles.dot} aria-label="unread" />}
                    {titleOf(row, inbox.rows)}
                  </span>
                  <span className={styles.rowMeta}>
                    {row.type}{row.state ? ` · ${row.state}` : ''} · {row.graph_id ?? 'no graph'}
                    {' · '}{row.correlation_id ?? 'no correlation id'} · {shortTime(row.sent_at)}
                  </span>
                </Link>
              </li>
            );
          })}
        </ul>
      )}

      {window?.more && (
        <div className={styles.more}>
          <button type="button" className={styles.button} disabled={reading.loading} onClick={reading.older}>
            {reading.loading ? 'Loading…' : 'Show older messages'}
          </button>
        </div>
      )}
    </section>
  );
}
