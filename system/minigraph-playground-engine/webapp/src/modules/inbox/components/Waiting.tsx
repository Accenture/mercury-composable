import { useState } from 'react';
import { Link } from 'react-router';
import { NAME_MAX } from '../identity';
import { useInbox } from '../InboxContext';
import { graphsOf, screeningOf, shortTime, waitingRows, type InboxFilters } from '../model';
import { messageRoute } from '../routes';
import { isUnread } from '../unread';
import { useListWindow, useSettled } from '../useListWindow';
import type { Row } from '../types';
import styles from '../inbox.module.css';

/** How long the typing pauses before a search is asked. */
export const SEARCH_PAUSE_MS = 300;

/** What a row of the list says about who is to answer. */
export function assignmentNote(row: Row): string | null {
  const screening = screeningOf(row);
  if (screening === 'ai-first') {
    return 'an AI agent screens it first';
  }
  if (screening === 'handed-over') {
    return `handed over to ${row.assigned_to}`;
  }
  return row.assigned_to ? `assigned to ${row.assigned_to}` : null;
}

/**
 * The inbox: the questions that wait, newest first by when they were asked, a page at a time.
 * The text search and "assigned to me" are asked of the dashboard; the graph and the screening
 * narrow what the page has read, since the API has no parameter for them.
 */
export default function Waiting() {
  const inbox = useInbox();
  const [text, setText] = useState('');
  const [graph, setGraph] = useState('');
  const [screening, setScreening] = useState('');
  const [mine, setMine] = useState(false);
  const search = useSettled(text, SEARCH_PAUSE_MS).trim();
  const assignedTo = mine ? inbox.me : '';

  const asked = { ...(search ? { q: search } : {}), ...(assignedTo ? { assignedTo } : {}) };
  const key = `waiting|${search}|${assignedTo}`;
  const reading = useListWindow(`open|${key}`, { state: 'open', ...asked });
  // an answer that is with the engine: few, and soon answered, so their newest page is enough
  useListWindow(`pending|${key}`, { state: 'pending', ...asked });

  const filters: InboxFilters = { search, graph, screening, assignedTo };
  const window = reading.window;
  const waiting = window ? waitingRows(inbox.rows.values(), filters, window) : [];
  const graphs = graphsOf(inbox.rows.values());
  const narrowed = search !== '' || graph !== '' || screening !== '' || mine;

  return (
    <section aria-label="Questions that wait">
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
        <select className={styles.input} value={graph} aria-label="Graph" onChange={event => setGraph(event.target.value)}>
          <option value="">Every graph</option>
          {graphs.map(id => <option key={id} value={id}>{id}</option>)}
        </select>
        <select
          className={styles.input}
          value={screening}
          aria-label="Screening"
          onChange={event => setScreening(event.target.value)}
        >
          <option value="">Any screening</option>
          <option value="human">A person answers</option>
          <option value="ai">An AI agent screens first</option>
          <option value="both">An agent or a person</option>
        </select>
        <label className={styles.check} title={inbox.me ? undefined : 'Give your name first'}>
          <input type="checkbox" checked={mine} disabled={inbox.me === ''} onChange={event => setMine(event.target.checked)} />
          Assigned to me
        </label>
      </div>

      {reading.problem && (
        <div className={styles.problem} role="alert">
          <p>The questions could not be read: {reading.problem}.</p>
          <button type="button" className={styles.button} onClick={reading.again}>Try again</button>
        </div>
      )}

      {window === undefined && !reading.problem && (
        <p className={styles.quiet}>{inbox.ready ? 'Loading…' : 'Connecting to the inbox…'}</p>
      )}

      {window !== undefined && waiting.length === 0 && (
        <p className={styles.quiet}>{narrowed ? 'No waiting question matches.' : 'No question is waiting.'}</p>
      )}

      {waiting.length > 0 && (
        <ul className={styles.list}>
          {waiting.map(row => {
            const note = assignmentNote(row);
            const unread = isUnread(row, inbox.seen);
            return (
              <li key={row.id}>
                <Link to={messageRoute(row.id)} className={styles.row} data-unread={unread || undefined}>
                  <span className={styles.rowTitle}>
                    {unread && <span className={styles.dot} aria-label="unread" />}
                    {row.summary ?? 'A question'}
                  </span>
                  {typeof row.message.description === 'string' && (
                    <span className={styles.rowText}>{row.message.description}</span>
                  )}
                  <span className={styles.rowMeta}>
                    {row.graph_id ?? 'no graph'} · {row.correlation_id ?? 'no correlation id'} · asked {shortTime(row.sent_at)}
                    {row.expires_at && ` · expires ${shortTime(row.expires_at)}`}
                  </span>
                  {(row.state === 'pending' || note) && (
                    <span className={styles.badges}>
                      {row.state === 'pending' && (
                        <span className={styles.badge} data-kind="pending">
                          an answer by {row.pending_by ?? 'somebody'} is with the engine
                        </span>
                      )}
                      {note && <span className={styles.badge}>{note}</span>}
                    </span>
                  )}
                </Link>
              </li>
            );
          })}
        </ul>
      )}

      {window?.more && (
        <div className={styles.more}>
          <button type="button" className={styles.button} disabled={reading.loading} onClick={reading.older}>
            {reading.loading ? 'Loading…' : 'Show older questions'}
          </button>
          {(graph !== '' || screening !== '') && (
            <span className={styles.quiet}>The graph and the screening narrow what is shown so far.</span>
          )}
        </div>
      )}
    </section>
  );
}
