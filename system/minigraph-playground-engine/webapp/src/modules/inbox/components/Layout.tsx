import { useEffect, type ReactNode } from 'react';
import { Link, NavLink } from 'react-router';
import { NAME_MAX } from '../identity';
import { useInbox } from '../InboxContext';
import { isWaiting } from '../model';
import { HISTORY_ROUTE, INBOX_ROUTE, TRANSCRIPTS_ROUTE } from '../routes';
import { isUnread } from '../unread';
import styles from '../inbox.module.css';

/** The module's id, as `module.ts` gives it to the registry. */
export const INBOX_MODULE_ID = 'inbox';

const STREAM_WORDS = {
  idle: 'not connected',
  connecting: 'connecting',
  open: 'live',
  waiting: 'reconnecting',
} as const;

function tab({ isActive }: { isActive: boolean }): string {
  return isActive ? `${styles.tab} ${styles.tabActive}` : styles.tab;
}

/**
 * The frame of every view of the module: the title, the module's own views, who is at the
 * page, the state of the stream, and the way to the page's other views.
 */
export default function Layout({ children }: { children: ReactNode }) {
  const inbox = useInbox();
  const { phase, rows, seen, shell } = inbox;
  const title = phase.kind === 'ready' ? phase.config.title : 'Inbox';
  const auth = phase.kind === 'ready' ? phase.config.auth : '';

  let unread = 0;
  for (const row of rows.values()) {
    if ((isWaiting(row) || row.type === 'notification') && isUnread(row, seen)) {
      unread += 1;
    }
  }

  useEffect(() => {
    document.title = `${unread > 0 ? `(${unread}) ` : ''}${title}`;
  }, [unread, title]);

  const otherViews = shell.entries.filter(entry => entry.module !== INBOX_MODULE_ID);

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <h1 className={styles.title}>{title}</h1>
        <nav className={styles.tabs} aria-label="Inbox views">
          <NavLink to={INBOX_ROUTE} end className={tab}>
            Inbox{unread > 0 && <span className={styles.count} aria-label={`${unread} unread`}>{unread}</span>}
          </NavLink>
          <NavLink to={HISTORY_ROUTE} className={tab}>History</NavLink>
          <NavLink to={TRANSCRIPTS_ROUTE} className={tab}>Transcripts</NavLink>
        </nav>
        <span className={styles.spacer} />
        {auth === 'none' && (
          <label className={styles.who}>
            Your name
            <input
              type="text"
              className={styles.input}
              value={inbox.name}
              maxLength={NAME_MAX}
              placeholder="as an answer will state it"
              autoComplete="username"
              onChange={event => inbox.setName(event.target.value)}
            />
          </label>
        )}
        {auth === 'none' && (
          <span className={styles.stream} data-state={inbox.stream} role="status" aria-label="Connection">
            {STREAM_WORDS[inbox.stream]}
          </span>
        )}
        {otherViews.length > 0 && (
          <nav className={styles.others} aria-label="Other views">
            {otherViews.map(view => (
              <Link key={view.route} to={view.route} className={styles.other}>{view.title}</Link>
            ))}
          </nav>
        )}
      </header>

      <main className={styles.main}>
        {phase.kind === 'loading' && <p className={styles.quiet}>Loading…</p>}
        {phase.kind === 'failed' && (
          <div className={styles.problem} role="alert">
            <p>The inbox did not answer: {phase.message}.</p>
            <button type="button" className={styles.button} onClick={inbox.retry}>Try again</button>
          </div>
        )}
        {phase.kind === 'ready' && auth !== 'none' && (
          <div className={styles.notice} role="alert">
            <p>
              This inbox asks its users to sign in (<code>{auth}</code>). The page's sign-in is not built yet, so
              it shows nothing here.
            </p>
          </div>
        )}
        {phase.kind === 'ready' && auth === 'none' && children}
      </main>
    </div>
  );
}
